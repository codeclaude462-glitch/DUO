package app.duo.couple

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.duo.couple.data.AppSettings
import app.duo.couple.data.DuoRepository
import app.duo.couple.data.SessionCache
import app.duo.couple.overlay.AppVisibility
import app.duo.couple.push.Notifications

class DuoApp : Application() {
    lateinit var settings: AppSettings
        private set
    lateinit var cache: SessionCache
        private set
    lateinit var repo: DuoRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        cache = SessionCache(this)
        repo = DuoRepository(this, cache)
        Notifications.createChannels(this)
        // The overlay steps aside while DUO itself is on screen.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { AppVisibility.visible.value = true }
            override fun onStop(owner: LifecycleOwner) { AppVisibility.visible.value = false }
        })
    }
}

val Context.duo: DuoApp get() = applicationContext as DuoApp
