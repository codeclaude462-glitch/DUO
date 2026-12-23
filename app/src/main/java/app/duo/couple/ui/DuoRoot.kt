package app.duo.couple.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.SessionState
import app.duo.couple.ui.screens.AuthScreen
import app.duo.couple.ui.screens.AvatarSettingsScreen
import app.duo.couple.ui.screens.ChatScreen
import app.duo.couple.ui.screens.CoupleStageScreen
import app.duo.couple.avatar3d.Avatar3dEditorScreen
import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.ui.screens.FirebaseSetupScreen
import app.duo.couple.ui.screens.OnboardingAvatarScreen
import app.duo.couple.ui.screens.OverlaySettingsScreen
import app.duo.couple.ui.screens.PairingScreen
import app.duo.couple.ui.screens.SessionErrorScreen
import app.duo.couple.ui.screens.PrivacyScreen
import app.duo.couple.ui.screens.SplashScreen
import app.duo.couple.ui.screens.WelcomeScreen
import app.duo.couple.ui.theme.DuoTheme
import kotlinx.coroutines.delay

private fun stageOf(splashDone: Boolean, s: SessionState): Int = when {
    !splashDone || s is SessionState.Loading -> 0
    s is SessionState.NeedsFirebase -> 1
    s is SessionState.SignedOut -> 2
    s is SessionState.NeedsAvatar -> 3
    s is SessionState.NeedsPairing -> 4
    s is SessionState.SessionError -> 6
    else -> 5
}

/**
 * The whole app is a function of one value: the [SessionState]. Signed out, needs an avatar, needs
 * a partner, or ready to chat. There is no manual navigation between those steps, so the UI can never
 * show a screen that doesn't match the account.
 */
@Composable
fun DuoRoot(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    var splashDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1100)
        splashDone = true
    }

    DuoTheme(settings.themeMode) {
        Box(Modifier.fillMaxSize()) {
            Crossfade(targetState = stageOf(splashDone, session), animationSpec = tween(350), label = "stage") { stage ->
                val cur = session
                when (stage) {
                    0 -> SplashScreen()
                    1 -> FirebaseSetupScreen()
                    2 -> SignedOutFlow(vm)
                    3 -> (cur as? SessionState.NeedsAvatar)?.let { OnboardingAvatarScreen(vm, it.uid, it.displayName) }
                    4 -> (cur as? SessionState.NeedsPairing)?.let { PairingScreen(vm, it) }
                    6 -> (cur as? SessionState.SessionError)?.let {
                        SessionErrorScreen(it.message, vm::retrySession)
                    }
                    else -> (cur as? SessionState.Ready)?.let { ReadyFlow(vm, it) }
                }
            }
        }
    }
}

@Composable
private fun SignedOutFlow(vm: AppViewModel) {
    var screen by rememberSaveable { mutableIntStateOf(0) } // 0 welcome, 1 create account, 2 sign in
    if (screen == 0) {
        WelcomeScreen(
            onStart = { vm.clearMessages(); screen = 1 },
            onSignIn = { vm.clearMessages(); screen = 2 },
        )
    } else {
        BackHandler { screen = 0 }
        AuthScreen(vm, startInSignIn = screen == 2, onBack = { screen = 0 })
    }
}

private enum class Route { HOME, AVATAR, AVATAR3D, COUPLE_STAGE, OVERLAY, PRIVACY }

@Composable
private fun ReadyFlow(vm: AppViewModel, ready: SessionState.Ready) {
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    val chat: ChatViewModel = viewModel(
        key = "chat-${ready.pair.id}",
        factory = ChatViewModel.factory(ready.me.uid, ready.pair.id, ready.partnerUid, ready.partnerName),
    )
    val partnerAvatar3d by chat.partnerAvatar3d.collectAsStateWithLifecycle()
    LaunchedEffect(ready.pair.id) { vm.onReady() }
    BackHandler(enabled = route != Route.HOME) {
        route = if (route == Route.AVATAR3D) Route.AVATAR else Route.HOME
    }

    when (route) {
        Route.HOME -> ChatScreen(
            vm = chat,
            ready = ready,
            settings = vm.settings,
            unpairing = vm.busy,
            onOpenAvatar = { route = Route.AVATAR },
            onOpenCoupleStage = { route = Route.COUPLE_STAGE },
            onOpenOverlay = { route = Route.OVERLAY },
            onOpenPrivacy = { route = Route.PRIVACY },
            onUnpair = { block -> vm.unpair(ready, block) },
        )
        Route.AVATAR -> AvatarSettingsScreen(
            vm, ready.me.uid, ready.me.displayName, ready.me.avatar ?: AvatarConfig(),
            onBack = { route = Route.HOME },
            onOpen3d = { route = Route.AVATAR3D },
        )
        Route.AVATAR3D -> Avatar3dEditorScreen(
            uid = ready.me.uid,
            initial = ready.me.avatar3d ?: Avatar3dConfig(),
            onBack = { route = Route.AVATAR },
            onSave = { avatar -> vm.saveAvatar3d(ready.me.uid, avatar) { route = Route.AVATAR } },
            saving = vm.busy,
            error = vm.error,
        )
        Route.COUPLE_STAGE -> CoupleStageScreen(
            myName = ready.me.displayName,
            partnerName = ready.partnerName,
            mine = ready.me.avatar3d,
            partner = partnerAvatar3d,
            onBack = { route = Route.HOME },
        )
        Route.OVERLAY -> OverlaySettingsScreen(vm, ready.partnerName) { route = Route.HOME }
        Route.PRIVACY -> PrivacyScreen(vm, ready) { route = Route.HOME }
    }
}
