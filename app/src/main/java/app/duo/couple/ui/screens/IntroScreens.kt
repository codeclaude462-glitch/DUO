package app.duo.couple.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.couple.avatar.AvatarCanvas
import app.duo.couple.avatar.AvatarCue
import app.duo.couple.avatar.AvatarState
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.Gender
import app.duo.couple.ui.AppViewModel
import app.duo.couple.ui.components.DuoBackground
import app.duo.couple.ui.components.DuoCard
import app.duo.couple.ui.components.DuoField
import app.duo.couple.ui.components.GradientButton
import app.duo.couple.ui.components.ScreenTopBar
import app.duo.couple.ui.theme.Duo
import app.duo.couple.ui.theme.WordmarkFont
import kotlinx.coroutines.delay
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.runtime.saveable.rememberSaveable

private fun DrawScope.heart(cx: Float, cy: Float, s: Float, color: Color) {
    val p = Path().apply {
        moveTo(cx, cy + 0.95f * s)
        cubicTo(cx - 1.9f * s, cy - 0.2f * s, cx - 1.25f * s, cy - 1.7f * s, cx, cy - 0.7f * s)
        cubicTo(cx + 1.25f * s, cy - 1.7f * s, cx + 1.9f * s, cy - 0.2f * s, cx, cy + 0.95f * s)
        close()
    }
    drawPath(p, color)
}

@Composable
fun SplashScreen() {
    val c = Duo.colors
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 170f)) }
    DuoBackground {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(140.dp).scale(0.55f + 0.45f * pop.value).alpha(pop.value.coerceIn(0f, 1f))) {
                val w = size.width
                heart(w * 0.40f, w * 0.46f, w * 0.20f, Color(0xFFE0457B))
                heart(w * 0.62f, w * 0.60f, w * 0.17f, Color(0xFFFF9A6B).copy(alpha = 0.95f))
            }
            Text(
                "duo",
                fontFamily = WordmarkFont,
                fontSize = 64.sp,
                color = c.ink,
                modifier = Modifier.alpha(pop.value.coerceIn(0f, 1f)),
            )
            Text(
                "a little closer",
                style = MaterialTheme.typography.labelMedium,
                color = c.inkSoft,
                modifier = Modifier.alpha(pop.value.coerceIn(0f, 1f)),
            )
        }
    }
}

@Composable
fun WelcomeScreen(onStart: () -> Unit, onSignIn: () -> Unit) {
    val c = Duo.colors
    val she = remember { AvatarConfig.defaultFor(Gender.FEMALE).copy(hairStyle = 4, hairColor = 3, outfit = 1, outfitColor = 0) }
    val he = remember { AvatarConfig.defaultFor(Gender.MALE).copy(hairStyle = 1, outfit = 4, outfitColor = 2, glasses = 1) }
    var stateHe by remember { mutableStateOf(AvatarState.IDLE) }
    var cueHe by remember { mutableStateOf<AvatarCue?>(null) }
    var cueShe by remember { mutableStateOf<AvatarCue?>(null) }
    var bubble by remember { mutableStateOf(false) }
    // a tiny story that shows what the product does: he types, sends, she lights up
    LaunchedEffect(Unit) {
        while (true) {
            delay(1400)
            stateHe = AvatarState.TYPING
            delay(1700)
            stateHe = AvatarState.IDLE
            cueHe = AvatarCue(AvatarState.SENDING)
            delay(800)
            bubble = true
            cueShe = AvatarCue(AvatarState.LOVE)
            delay(3300)
            bubble = false
            delay(600)
        }
    }
    DuoBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Text("duo", fontFamily = WordmarkFont, fontSize = 36.sp, color = c.rose)
            Spacer(Modifier.height(12.dp))
            val shape = RoundedCornerShape(36.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(c.surfaceAlt, c.surface)))
                    .border(1.dp, c.line, shape),
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 16.dp), verticalAlignment = Alignment.Bottom) {
                    AvatarCanvas(he, Modifier.weight(1f).fillMaxHeight(), state = stateHe, cue = cueHe)
                    AvatarCanvas(she, Modifier.weight(1f).fillMaxHeight(), cue = cueShe)
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = bubble,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 20.dp),
                    enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp))
                            .background(c.brand)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text("I miss you ❤️", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "A tiny you, on their screen.",
                style = MaterialTheme.typography.headlineLarge,
                color = c.ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "DUO is a private space for two. When you send a message, your cartoon self pops up over whatever they're doing.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkSoft,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            GradientButton("Create my account", onStart, Modifier.fillMaxWidth())
            TextButton(onClick = onSignIn, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                Text("I already have an account", color = c.ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Shown when the app was built without google-services.json. Explains the one step that is missing. */
@Composable
fun FirebaseSetupScreen() {
    val c = Duo.colors
    DuoBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("duo", fontFamily = WordmarkFont, fontSize = 36.sp, color = c.rose)
            Text("One step left", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Text(
                "This build isn't connected to a Firebase project yet, so there's nowhere for your messages to live.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkSoft,
            )
            DuoCard {
                val steps = listOf(
                    "Create a project at console.firebase.google.com",
                    "Add an Android app with the package name app.duo.couple",
                    "Download google-services.json into the app/ folder",
                    "Turn on Authentication (Email/Password) and create a Firestore database",
                    "Publish firestore.rules, then rebuild this app",
                )
                steps.forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${i + 1}", color = c.rose, style = MaterialTheme.typography.titleMedium)
                        Text(s, color = c.ink, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(
                "The README walks through each step.",
                style = MaterialTheme.typography.bodySmall,
                color = c.inkSoft,
            )
        }
    }
}

@Composable
fun SessionErrorScreen(message: String, onRetry: () -> Unit) {
    val c = Duo.colors
    DuoBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Almost there", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Text(message, style = MaterialTheme.typography.bodyLarge, color = c.inkSoft)
            GradientButton("Try again", onRetry, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun AuthScreen(vm: AppViewModel, startInSignIn: Boolean, onBack: () -> Unit) {
    val c = Duo.colors
    var signIn by rememberSaveable { mutableStateOf(startInSignIn) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // deliberately not saved across process death

    val nameOk = signIn || name.trim().length in 1..40
    val emailOk = email.contains("@") && email.trim().length >= 5
    val passwordOk = if (signIn) password.isNotEmpty() else password.length >= 8
    val ready = nameOk && emailOk && passwordOk && !vm.busy
    val submit = {
        if (ready) {
            if (signIn) vm.signIn(email, password) else vm.signUp(name, email, password)
        }
    }

    DuoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            ScreenTopBar("", onBack = onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    if (signIn) "Welcome back" else "Let's get you set up",
                    style = MaterialTheme.typography.headlineLarge,
                    color = c.ink,
                )
                Text(
                    if (signIn) "Sign in to pick up where you left off."
                    else "Next you'll design your character, then pair with your person.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.inkSoft,
                )
                Spacer(Modifier.height(4.dp))
                if (!signIn) {
                    DuoField(name, { name = it.take(40) }, "Your first name", capitalization = KeyboardCapitalization.Words)
                }
                DuoField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                DuoField(
                    password, { password = it },
                    if (signIn) "Password" else "Password (8+ characters)",
                    password = true, imeAction = ImeAction.Done, onDone = { submit() },
                )
                vm.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                vm.notice?.let {
                    Text(it, color = c.success, style = MaterialTheme.typography.bodyMedium)
                }
                GradientButton(
                    if (signIn) "Sign in" else "Create account",
                    { submit() },
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    enabled = ready || vm.busy,
                    loading = vm.busy,
                )
                if (signIn) {
                    TextButton(onClick = { if (emailOk) vm.resetPassword(email) }, enabled = emailOk && !vm.busy) {
                        Text("Forgot password?", color = c.inkSoft, style = MaterialTheme.typography.labelLarge)
                    }
                }
                TextButton(onClick = { signIn = !signIn; vm.clearMessages() }) {
                    Text(
                        if (signIn) "New here? Create an account" else "Already have an account? Sign in",
                        color = c.rose,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
