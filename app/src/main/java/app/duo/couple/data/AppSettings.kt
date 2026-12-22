package app.duo.couple.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DuoSettings(
    val themeMode: Int = 0, // 0 system, 1 light, 2 dark
    val overlayEnabled: Boolean = false,
    val overlaySeconds: Int = 6,
    val overlaySize: Int = 1, // 0 small, 1 medium, 2 large
    val overlayTyping: Boolean = true,
    val overlayShowText: Boolean = true,
    val overlayHideInApp: Boolean = true,
    val startOnBoot: Boolean = true,
    val shareReadReceipts: Boolean = true,
    val shareTyping: Boolean = true,
    val shareOnline: Boolean = true,
    val overlayHintDismissed: Boolean = false,
)

class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("duo_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<DuoSettings> = _state.asStateFlow()
    val current: DuoSettings get() = _state.value

    @Synchronized
    fun update(block: (DuoSettings) -> DuoSettings) {
        val next = block(_state.value)
        _state.value = next
        save(next)
    }

    var overlayX: Int
        get() = prefs.getInt("overlayX", -1)
        set(v) { prefs.edit().putInt("overlayX", v).apply() }

    var overlayY: Int
        get() = prefs.getInt("overlayY", -1)
        set(v) { prefs.edit().putInt("overlayY", v).apply() }

    var lastSeenMessageMs: Long
        get() = prefs.getLong("lastSeenMs", 0L)
        set(v) { prefs.edit().putLong("lastSeenMs", v).apply() }

    fun bumpLastSeen(ms: Long) {
        if (ms > lastSeenMessageMs) lastSeenMessageMs = ms
    }

    private fun load() = DuoSettings(
        themeMode = prefs.getInt("themeMode", 0),
        overlayEnabled = prefs.getBoolean("overlayEnabled", false),
        overlaySeconds = prefs.getInt("overlaySeconds", 6),
        overlaySize = prefs.getInt("overlaySize", 1),
        overlayTyping = prefs.getBoolean("overlayTyping", true),
        overlayShowText = prefs.getBoolean("overlayShowText", true),
        overlayHideInApp = prefs.getBoolean("overlayHideInApp", true),
        startOnBoot = prefs.getBoolean("startOnBoot", true),
        shareReadReceipts = prefs.getBoolean("shareReadReceipts", true),
        shareTyping = prefs.getBoolean("shareTyping", true),
        shareOnline = prefs.getBoolean("shareOnline", true),
        overlayHintDismissed = prefs.getBoolean("overlayHintDismissed", false),
    )

    private fun save(s: DuoSettings) {
        prefs.edit()
            .putInt("themeMode", s.themeMode)
            .putBoolean("overlayEnabled", s.overlayEnabled)
            .putInt("overlaySeconds", s.overlaySeconds)
            .putInt("overlaySize", s.overlaySize)
            .putBoolean("overlayTyping", s.overlayTyping)
            .putBoolean("overlayShowText", s.overlayShowText)
            .putBoolean("overlayHideInApp", s.overlayHideInApp)
            .putBoolean("startOnBoot", s.startOnBoot)
            .putBoolean("shareReadReceipts", s.shareReadReceipts)
            .putBoolean("shareTyping", s.shareTyping)
            .putBoolean("shareOnline", s.shareOnline)
            .putBoolean("overlayHintDismissed", s.overlayHintDismissed)
            .apply()
    }
}
