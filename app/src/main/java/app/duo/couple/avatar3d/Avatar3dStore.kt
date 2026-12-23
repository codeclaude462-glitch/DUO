package app.duo.couple.avatar3d

import android.content.Context

class Avatar3dStore(context: Context) {
    private val preferences = context.getSharedPreferences("avatar3d", Context.MODE_PRIVATE)

    fun load(uid: String): Avatar3dConfig = loadOrNull(uid) ?: Avatar3dConfig()

    fun loadOrNull(uid: String): Avatar3dConfig? =
        Avatar3dConfig.fromJson(preferences.getString(key(uid), null))

    fun save(uid: String, config: Avatar3dConfig) {
        check(preferences.edit().putString(key(uid), config.toJson()).commit()) {
            "Unable to save the local 3D avatar"
        }
    }

    private fun key(uid: String) = "config:$uid"
}
