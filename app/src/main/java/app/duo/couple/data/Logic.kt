package app.duo.couple.data

import java.security.SecureRandom

/** Picks which character animation a message should trigger on the recipient's screen. */
object MoodDetector {
    private val love = listOf("❤", "💕", "💖", "💗", "💓", "💞", "😘", "😍", "🥰", "💋", "love you", "miss you", "xoxo")
    private val sad = listOf("😢", "😭", "🥺", "😞", "☹", "💔", "so sad", "sorry")
    private val excited = listOf("🎉", "🥳", "🎊", "🔥", "yay", "omg")

    fun detect(text: String): Mood {
        val t = text.lowercase()
        return when {
            love.any { t.contains(it) } -> Mood.LOVE
            sad.any { t.contains(it) } -> Mood.SAD
            excited.any { t.contains(it) } || t.count { it == '!' } >= 3 -> Mood.EXCITED
            else -> Mood.NONE
        }
    }
}

/** 8 characters from a 31-symbol alphabet (no I, L, O, 0, 1): about 8.5 x 10^11 combinations. */
object PairingCodes {
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 8

    fun generate(random: SecureRandom = SecureRandom()): String =
        buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    fun normalize(raw: String): String = raw.uppercase().filter { it in ALPHABET }

    fun isValid(code: String): Boolean = code.length == LENGTH && code.all { it in ALPHABET }

    fun pretty(code: String): String = code.chunked(4).joinToString("-")
}

/**
 * Decides which partner messages are new enough to show on the overlay.
 * A message qualifies when it is newer than what the user has already seen and not yet read.
 */
class IncomingTracker(private val me: String, private var lastSeenMs: Long) {
    private val seen = HashSet<String>()
    private var first = true

    fun onSnapshot(list: List<ChatMessage>): List<ChatMessage> {
        val fresh = list
            .filter { it.senderId != me && !it.deleted && it.id !in seen }
            .filter { it.createdAtMs > lastSeenMs && it.status != MessageStatus.READ }
            .sortedBy { it.createdAtMs }
        list.forEach { seen.add(it.id) }
        val out = if (first) fresh.takeLast(3) else fresh
        first = false
        if (out.isNotEmpty()) lastSeenMs = maxOf(lastSeenMs, out.maxOf { it.createdAtMs })
        return out
    }
}
