package app.duo.couple.push

import app.duo.couple.data.MessageStatus
import app.duo.couple.duo
import app.duo.couple.overlay.AppVisibility
import app.duo.couple.overlay.OverlayService
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives the wake-up push sent by the Cloud Function. The push carries no message text: it only says
 * "a message exists". The text is then read from Firestore, so conversations never travel through FCM.
 */
class DuoMessagingService : FirebaseMessagingService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        val app = duo
        if (!app.repo.firebaseReady) return
        val uid = app.repo.currentUid ?: return
        scope.launch { runCatching { app.repo.storeToken(uid, token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "message") return
        val app = duo
        if (!app.repo.firebaseReady) return
        val me = app.repo.currentUid ?: return

        if (app.settings.current.overlayEnabled && OverlayService.eligible(this)) {
            // The service's Firestore listener picks the message up and shows the overlay.
            OverlayService.start(this)
            return
        }

        // Overlay off or not permitted: show an ordinary notification instead.
        val pairId = message.data["pairId"] ?: return
        val messageId = message.data["messageId"] ?: return
        runBlocking {
            withTimeoutOrNull(8_000) {
                val msg = app.repo.fetchMessage(pairId, messageId) ?: return@withTimeoutOrNull
                if (msg.senderId == me || msg.deleted) return@withTimeoutOrNull
                runCatching { app.repo.markStatus(pairId, listOf(messageId), MessageStatus.DELIVERED) }
                if (!AppVisibility.visible.value) {
                    Notifications.showMessage(this@DuoMessagingService, app.cache.partnerName, msg.text, quiet = false)
                }
            }
        }
    }
}
