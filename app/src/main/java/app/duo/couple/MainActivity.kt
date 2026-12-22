package app.duo.couple

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.duo.couple.overlay.OverlayService
import app.duo.couple.push.Notifications
import app.duo.couple.ui.AppViewModel
import app.duo.couple.ui.DuoRoot

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DuoRoot(vm) }
    }

    override fun onStart() {
        super.onStart()
        Notifications.clearMessages(this)
        // Keep the overlay service in step with the user's settings and with the overlay permission.
        if (vm.firebaseReady) OverlayService.syncWithSettings(this)
    }
}
