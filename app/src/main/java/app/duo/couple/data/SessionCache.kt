package app.duo.couple.data

import android.content.Context
import org.json.JSONObject

/**
 * Small local copy of who the user is and who they are paired with. The overlay service reads it on a
 * cold start (reboot, process death) so the partner's avatar can be drawn before Firestore has answered.
 * It holds no messages and no credentials.
 */
class SessionCache(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("duo_session", Context.MODE_PRIVATE)

    var uid: String?
        get() = prefs.getString("uid", null)
        set(v) = prefs.edit().putString("uid", v).apply()

    var pairId: String?
        get() = prefs.getString("pairId", null)
        set(v) = prefs.edit().putString("pairId", v).apply()

    var partnerUid: String?
        get() = prefs.getString("partnerUid", null)
        set(v) = prefs.edit().putString("partnerUid", v).apply()

    var partnerName: String
        get() = prefs.getString("partnerName", "").orEmpty()
        set(v) = prefs.edit().putString("partnerName", v).apply()

    var partnerAvatar: AvatarConfig?
        get() = readAvatar("partnerAvatar")
        set(v) = writeAvatar("partnerAvatar", v)

    var myAvatar: AvatarConfig?
        get() = readAvatar("myAvatar")
        set(v) = writeAvatar("myAvatar", v)

    fun clear() = prefs.edit().clear().apply()

    private fun writeAvatar(key: String, v: AvatarConfig?) {
        if (v == null) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, JSONObject(v.toMap()).toString()).apply()
        }
    }

    private fun readAvatar(key: String): AvatarConfig? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val m = HashMap<String, Any?>()
            for (k in o.keys()) m[k] = o.get(k)
            AvatarConfig.fromMap(m)
        } catch (e: Exception) {
            null
        }
    }
}
