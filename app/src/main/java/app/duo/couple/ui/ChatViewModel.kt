package app.duo.couple.ui

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.duo.couple.avatar.AvatarCue
import app.duo.couple.avatar.AvatarState
import app.duo.couple.data.AvatarConfig
import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.data.ChatMessage
import app.duo.couple.data.MessageStatus
import app.duo.couple.data.Mood
import app.duo.couple.data.NetworkMonitor
import app.duo.couple.data.PartnerState
import app.duo.couple.duo
import app.duo.couple.push.Notifications
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One chat session with one partner: messages, typing, presence, receipts and avatar reactions. */
class ChatViewModel(
    application: Application,
    val me: String,
    val pairId: String,
    val partnerUid: String,
    val partnerName: String,
) : AndroidViewModel(application) {
    private val app = application.duo
    private val repo = app.repo
    private val settings = app.settings

    private val messageListenerRestart = MutableStateFlow(0)
    private val _messageError = MutableStateFlow<String?>(null)
    val messageError: StateFlow<String?> = _messageError
    private val source = messageListenerRestart.flatMapLatest {
        repo.messages(pairId, onListenerError = { error ->
            Log.e(TAG, "Unable to listen for messages pairId=$pairId uid=$me", error)
            _messageError.value = messageListenerError(error)
        })
    }.onEach { _messageError.value = null }
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    /** Newest first. */
    val messages: StateFlow<List<ChatMessage>> = source.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val partnerState: StateFlow<PartnerState> = repo.partnerState(pairId, partnerUid)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PartnerState(false, false, 0L))

    val partnerAvatar: StateFlow<AvatarConfig?> = repo.profile(partnerUid)
        .map { it?.avatar }
        .onEach { if (it != null) app.cache.partnerAvatar = it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, app.cache.partnerAvatar)

    val partnerAvatar3d: StateFlow<Avatar3dConfig?> = repo.profile(partnerUid)
        .map { it?.avatar3d }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val online: StateFlow<Boolean> = NetworkMonitor(application).online
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    var draft by mutableStateOf("")
    var replyTo by mutableStateOf<ChatMessage?>(null)
    var myCue by mutableStateOf<AvatarCue?>(null)
        private set
    var partnerCue by mutableStateOf<AvatarCue?>(null)
        private set
    var sendError by mutableStateOf<String?>(null)
    var sending by mutableStateOf(false)
        private set

    private val active = MutableStateFlow(false)
    private var heartbeat: Job? = null
    private var typingNow = false
    private var lastTypingWrite = 0L
    private var typingStop: Job? = null
    private var primed = false
    private var lastPartnerId: String? = null

    init {
        viewModelScope.launch {
            combine(source, active) { list, a -> if (a) list else null }.collect { list ->
                if (list != null) onVisibleSnapshot(list)
            }
        }
    }

    private suspend fun onVisibleSnapshot(list: List<ChatMessage>) {
        val theirs = list.filter { it.senderId != me && !it.deleted }
        val receipts = settings.current.shareReadReceipts
        val unread = theirs.filter { it.status != MessageStatus.READ }.map { it.id }
        val undelivered = theirs.filter { it.status == MessageStatus.SENT }.map { it.id }
        if (receipts && unread.isNotEmpty()) {
            runCatching { repo.markStatus(pairId, unread, MessageStatus.READ) }
        } else if (undelivered.isNotEmpty()) {
            runCatching { repo.markStatus(pairId, undelivered, MessageStatus.DELIVERED) }
        }
        theirs.maxOfOrNull { it.createdAtMs }?.let { settings.bumpLastSeen(it) }

        // Make the partner's character react to a message that arrives while the chat is open.
        val newest = theirs.firstOrNull()
        if (!primed) {
            primed = true
            lastPartnerId = newest?.id
        } else if (newest != null && newest.id != lastPartnerId) {
            lastPartnerId = newest.id
            partnerCue = AvatarCue(
                when (newest.mood) {
                    Mood.LOVE -> AvatarState.LOVE
                    Mood.SAD -> AvatarState.SAD
                    Mood.EXCITED -> AvatarState.EXCITED
                    Mood.NONE -> AvatarState.RECEIVED
                },
            )
        }
    }

    /** Called when the chat screen becomes visible or hidden. */
    fun setActive(value: Boolean) {
        if (active.value == value) return
        active.value = value
        heartbeat?.cancel()
        if (value) {
            Notifications.clearMessages(getApplication())
            heartbeat = viewModelScope.launch {
                while (true) {
                    writePresence(typingNow)
                    delay(HEARTBEAT_MS)
                }
            }
        } else {
            typingNow = false
            typingStop?.cancel()
            repo.setPresence(pairId, me, online = false, typing = false)
        }
    }

    private fun writePresence(typing: Boolean) {
        val s = settings.current
        repo.setPresence(pairId, me, online = active.value && s.shareOnline, typing = typing && s.shareTyping)
    }

    fun onDraftChanged(text: String) {
        if (!settings.current.shareTyping) return
        if (text.isBlank()) {
            stopTyping()
            return
        }
        typingNow = true
        val now = SystemClock.elapsedRealtime()
        if (now - lastTypingWrite > TYPING_THROTTLE_MS) {
            lastTypingWrite = now
            writePresence(true)
        }
        typingStop?.cancel()
        typingStop = viewModelScope.launch {
            delay(TYPING_IDLE_MS)
            stopTyping()
        }
    }

    private fun stopTyping() {
        typingStop?.cancel()
        if (!typingNow) return
        typingNow = false
        lastTypingWrite = 0L
        writePresence(false)
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || sending) return
        stopTyping()
        sendError = null
        myCue = AvatarCue(AvatarState.SENDING)
        val reply = replyTo
        sending = true
        viewModelScope.launch {
            try {
                repo.sendMessage(pairId, me, clean, reply)
                if (draft == text) draft = ""
                if (replyTo == reply) replyTo = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unable to send message pairId=$pairId uid=$me", e)
                sendError = "Message not sent: ${messageSendError(e)}"
            } finally {
                sending = false
            }
        }
    }

    fun retryMessages() {
        _messageError.value = null
        messageListenerRestart.value += 1
    }

    private fun messageListenerError(error: Exception): String = when ((error as? FirebaseFirestoreException)?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Firestore denied access to this conversation. Check that pairing is active and the published rules match firestore.rules."
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "Couldn't connect to the conversation. Check your connection and try again."
        else -> "Couldn't load the conversation: ${error.localizedMessage ?: "unknown Firebase error"}"
    }

    private fun messageSendError(error: Exception): String = when ((error as? FirebaseFirestoreException)?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Firestore denied the message. Check that pairing is active and the published rules match firestore.rules."
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "Couldn't connect to send the message. Check your connection and try again."
        else -> error.localizedMessage ?: "unknown Firebase error"
    }

    fun delete(m: ChatMessage) {
        viewModelScope.launch { runCatching { repo.deleteMessage(pairId, m.id) } }
    }

    override fun onCleared() {
        if (active.value) repo.setPresence(pairId, me, online = false, typing = false)
        super.onCleared()
    }

    companion object {
        private const val TAG = "ChatViewModel"
        private const val HEARTBEAT_MS = 25_000L
        private const val TYPING_THROTTLE_MS = 3_000L
        private const val TYPING_IDLE_MS = 4_000L

        fun factory(me: String, pairId: String, partnerUid: String, partnerName: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ChatViewModel(
                        this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application,
                        me, pairId, partnerUid, partnerName,
                    )
                }
            }
    }
}
