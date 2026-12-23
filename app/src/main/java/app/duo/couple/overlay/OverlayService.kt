package app.duo.couple.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.duo.couple.DuoApp
import app.duo.couple.MainActivity
import app.duo.couple.R
import app.duo.couple.data.ChatMessage
import app.duo.couple.data.IncomingTracker
import app.duo.couple.data.MessageStatus
import app.duo.couple.data.Mood
import app.duo.couple.data.SessionState
import app.duo.couple.duo
import app.duo.couple.push.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps DUO connected and owns the floating overlay.
 *
 * Why a foreground service: Android only lets an app keep a live connection and draw over other apps
 * reliably while it shows an ongoing notification. The notification has a Stop button, and so does the
 * Overlay settings screen. The service stops itself when the overlay is switched off, the overlay
 * permission is revoked, the user signs out or the pair ends.
 */
class OverlayService : Service(), OverlayActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: DuoApp
    private var controller: OverlayController? = null
    private var sessionJob: Job? = null
    private var currentList: List<ChatMessage> = emptyList()
    private var activePairId: String? = null
    private var activeMe: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as DuoApp
        if (!enterForeground()) return
        if (!app.repo.firebaseReady) {
            stopSelf()
            return
        }
        controller = OverlayController(this, app.settings, this)
        scope.launch {
            app.settings.state.collect { s ->
                if (!s.overlayEnabled) {
                    stopSelf()
                } else {
                    controller?.onSettingsChanged()
                    updateSuppression()
                }
            }
        }
        scope.launch { AppVisibility.visible.collect { updateSuppression() } }
        sessionJob = scope.launch {
            app.repo.session.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> serve(state)
                    SessionState.Loading -> Unit
                    else -> stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                app.settings.update { it.copy(overlayEnabled = false) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST -> scope.launch {
                delay(5_000) // time to switch to another app and watch it appear
                controller?.showMessage(testMessage(), force = true)
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onScreenChanged()
    }

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ foreground notification

    private fun enterForeground(): Boolean {
        val notification = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, Notifications.ID_SERVICE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifications.ID_SERVICE, notification)
            }
            true
        } catch (e: Exception) {
            // Android refused a foreground start (for example from the background on Android 12+).
            Log.w(TAG, "could not enter foreground: ${e.message}")
            stopSelf()
            false
        }
    }

    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Notifications.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_duo)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(getString(R.string.service_text))
            .setContentIntent(Notifications.openAppIntent(this, 2))
            .addAction(0, getString(R.string.service_stop), stop)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    // ------------------------------------------------------------------ listening

    private fun updateSuppression() {
        controller?.setSuppressed(AppVisibility.visible.value && app.settings.current.overlayHideInApp)
    }

    /** Runs for as long as the pair is active. Cancelled and restarted whenever the session changes. */
    private suspend fun serve(ready: SessionState.Ready) = coroutineScope {
        val me = ready.me.uid
        val pairId = ready.pair.id
        val partner = ready.partnerUid
        activeMe = me
        activePairId = pairId
        controller?.setPartnerName(ready.partnerName)
        app.cache.partnerAvatar?.let { controller?.setPartnerAvatar(it) }

        launch {
            app.repo.profile(partner).collect { p ->
                val a = p?.avatar
                if (a != null) {
                    app.cache.partnerAvatar = a
                    controller?.setPartnerAvatar(a)
                }
            }
        }
        launch {
            app.repo.partnerState(pairId, partner).collect { s -> controller?.setPartnerTyping(s.typing) }
        }
        val tracker = IncomingTracker(me, app.settings.lastSeenMessageMs)
        app.repo.messages(pairId, 40).collect { list -> handleMessages(ready, tracker, list) }
    }

    private fun handleMessages(ready: SessionState.Ready, tracker: IncomingTracker, list: List<ChatMessage>) {
        currentList = list
        val me = ready.me.uid
        val undelivered = list
            .filter { it.senderId != me && it.status == MessageStatus.SENT && !it.deleted }
            .map { it.id }
        if (undelivered.isNotEmpty()) {
            scope.launch { runCatching { app.repo.markStatus(ready.pair.id, undelivered, MessageStatus.DELIVERED) } }
        }
        for (m in tracker.onSnapshot(list)) deliver(ready, m)
    }

    private fun deliver(ready: SessionState.Ready, msg: ChatMessage) {
        app.settings.bumpLastSeen(msg.createdAtMs)
        val s = app.settings.current
        if (AppVisibility.visible.value && s.overlayHideInApp) return // the chat screen is already showing it
        val overlayOk = s.overlayEnabled && Permissions.canDrawOverlays(this)
        if (overlayOk) controller?.showMessage(msg)
        Notifications.showMessage(this, ready.partnerName, msg.text, quiet = overlayOk)
    }

    private fun testMessage() = ChatMessage(
        id = "test", senderId = "partner", text = getString(R.string.test_message),
        createdAtMs = System.currentTimeMillis(), status = MessageStatus.SENT,
        replyToId = null, replyToText = null, mood = Mood.LOVE, deleted = false,
    )

    // ------------------------------------------------------------------ OverlayActions

    override fun onQuickReply(text: String) {
        val pairId = activePairId ?: return
        val me = activeMe ?: return
        scope.launch {
            try {
                app.repo.sendMessage(pairId, me, text, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick reply failed for pairId=$pairId uid=$me", e)
            }
        }
        onMarkRead()
    }

    override fun onMarkRead() {
        Notifications.clearMessages(this)
        val pairId = activePairId ?: return
        val me = activeMe ?: return
        if (!app.settings.current.shareReadReceipts) return
        val ids = currentList.filter { it.senderId != me && it.status != MessageStatus.READ && !it.deleted }.map { it.id }
        if (ids.isEmpty()) return
        scope.launch { runCatching { app.repo.markStatus(pairId, ids, MessageStatus.READ) } }
    }

    override fun onOpenApp() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        } catch (e: Exception) {
            Log.w(TAG, "could not open DUO from the overlay: ${e.message}")
        }
    }

    override fun onOverlayFailed() {
        // Permission was revoked. Messages still arrive as normal notifications.
        Log.w(TAG, "overlay unavailable; falling back to notifications")
    }

    companion object {
        private const val TAG = "OverlayService"
        const val ACTION_STOP = "app.duo.couple.action.STOP_OVERLAY"
        const val ACTION_TEST = "app.duo.couple.action.TEST_OVERLAY"

        /** True when everything the overlay needs is in place. */
        fun eligible(context: Context): Boolean {
            val app = context.duo
            return app.repo.firebaseReady &&
                Permissions.canDrawOverlays(context) &&
                app.repo.currentUid != null &&
                app.cache.pairId != null
        }

        /** Call whenever settings, permissions or the pairing change. Starts or stops the service to match. */
        fun syncWithSettings(context: Context) {
            if (context.duo.settings.current.overlayEnabled && eligible(context)) start(context) else stop(context)
        }

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, OverlayService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "could not start overlay service: ${e.message}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }

        fun test(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context, Intent(context, OverlayService::class.java).setAction(ACTION_TEST),
                )
            } catch (e: Exception) {
                Log.w(TAG, "could not start overlay test: ${e.message}")
            }
        }
    }
}
