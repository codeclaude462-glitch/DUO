package app.duo.couple.data

enum class PairStatus {
    PENDING, ACTIVE, ENDED;

    val wire: String get() = name.lowercase()

    companion object {
        fun parse(s: String?): PairStatus = when (s) {
            "active" -> ACTIVE
            "ended" -> ENDED
            else -> PENDING
        }
    }
}

data class PairInfo(
    val id: String,
    val code: String,
    val ownerUid: String,
    val members: List<String>,
    val memberNames: Map<String, String>,
    val status: PairStatus,
    val joinerUid: String,
    val joinerName: String,
    val activatedAtMs: Long,
) {
    fun partnerOf(me: String): String? = members.firstOrNull { it != me }
    fun nameOf(uid: String): String = memberNames[uid].orEmpty()
    fun hasJoinRequest(): Boolean = status == PairStatus.PENDING && joinerUid.isNotEmpty()
    fun isIncomingRequest(me: String): Boolean = hasJoinRequest() && ownerUid == me
    fun isWaitingForApproval(me: String): Boolean = hasJoinRequest() && joinerUid == me
}

/** What a stranger can learn from a pairing code before sending a request: just the owner's first name. */
data class CodeInfo(val code: String, val pairId: String, val ownerUid: String, val ownerName: String)

enum class MessageStatus {
    SENDING, SENT, DELIVERED, READ;

    val wire: String
        get() = when (this) {
            DELIVERED -> "delivered"
            READ -> "read"
            else -> "sent"
        }
}

enum class Mood {
    NONE, LOVE, SAD, EXCITED;

    companion object {
        fun parse(s: String?): Mood = when (s) {
            "love" -> LOVE
            "sad" -> SAD
            "excited" -> EXCITED
            else -> NONE
        }
    }

    val wire: String get() = name.lowercase()
}

data class ChatMessage(
    val id: String,
    val senderId: String,
    val text: String,
    val createdAtMs: Long,
    val status: MessageStatus,
    val replyToId: String?,
    val replyToText: String?,
    val mood: Mood,
    val deleted: Boolean,
)

data class PartnerState(val online: Boolean, val typing: Boolean, val lastSeenMs: Long)

data class UserProfile(
    val uid: String,
    val displayName: String,
    val avatar: AvatarConfig?,
    val pairId: String?,
    val avatar3d: app.duo.couple.avatar3d.Avatar3dConfig? = null,
)

sealed interface SessionState {
    data object Loading : SessionState
    data object NeedsFirebase : SessionState
    data object SignedOut : SessionState
    data class SessionError(val message: String) : SessionState
    data class NeedsAvatar(val uid: String, val displayName: String) : SessionState
    data class NeedsPairing(val me: UserProfile, val pending: PairInfo?) : SessionState
    data class Ready(
        val me: UserProfile,
        val pair: PairInfo,
        val partnerUid: String,
        val partnerName: String,
    ) : SessionState
}
