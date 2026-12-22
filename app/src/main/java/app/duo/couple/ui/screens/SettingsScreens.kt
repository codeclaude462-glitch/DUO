package app.duo.couple.ui.screens

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.couple.data.SessionState
import app.duo.couple.overlay.OverlayService
import app.duo.couple.overlay.Permissions
import app.duo.couple.ui.AppViewModel
import app.duo.couple.ui.components.DuoBackground
import app.duo.couple.ui.components.DuoCard
import app.duo.couple.ui.components.DuoField
import app.duo.couple.ui.components.ScreenTopBar
import app.duo.couple.ui.components.SectionLabel
import app.duo.couple.ui.components.SoftButton
import app.duo.couple.ui.components.StatusPill
import app.duo.couple.ui.components.ToggleRow
import app.duo.couple.ui.theme.Duo
import kotlin.math.roundToInt

/** Bumps every time the screen comes back to the foreground, so permission status is re-read after Settings. */
@Composable
private fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return tick
}

@Composable
private fun SegmentedChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Duo.colors
    val shape = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.surfaceAlt).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (i == selected) c.surface else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (i == selected) c.ink else c.inkSoft, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    body: String,
    done: Boolean,
    doneLabel: String,
    todoLabel: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val c = Duo.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.weight(1f))
            StatusPill(if (done) doneLabel else todoLabel, done)
        }
        Text(body, style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.padding(top = 4.dp))
        if (!done && actionLabel != null) {
            Spacer(Modifier.height(10.dp))
            SoftButton(actionLabel, onAction, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun OverlaySettingsScreen(vm: AppViewModel, partnerName: String, onBack: () -> Unit) {
    val c = Duo.colors
    val ctx = LocalContext.current
    val s by vm.settings.state.collectAsStateWithLifecycle()
    val resume = rememberResumeTick()
    var notifTick by remember { mutableIntStateOf(0) }
    val canDraw = remember(resume) { Permissions.canDrawOverlays(ctx) }
    val notifOk = remember(resume, notifTick) { Permissions.notificationsAllowed(ctx) }
    val batteryOk = remember(resume) { Permissions.ignoringBatteryOptimizations(ctx) }
    var showWhy by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifTick++ }

    // Granting or revoking the permission in system settings must start or stop the service.
    LaunchedEffect(canDraw) { OverlayService.syncWithSettings(ctx) }

    DuoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            ScreenTopBar("Floating overlay", onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                DuoCard {
                    Text("How it works", style = MaterialTheme.typography.titleLarge, color = c.ink)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "When $partnerName messages you, their cartoon character appears over whatever you're using, types, and shows the message. You can read it, answer it, drag it away or swipe it to the ✕. DUO only draws what you two send each other.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.inkSoft,
                    )
                }

                SectionLabel("Switch")
                DuoCard {
                    ToggleRow(
                        "Show $partnerName over other apps",
                        if (canDraw) "Uses a small foreground service. Stop it any time from its notification." else "Needs the “Display over other apps” permission first.",
                        checked = s.overlayEnabled && canDraw,
                        onChange = { want ->
                            if (want && !canDraw) showWhy = true else vm.setOverlayEnabled(want)
                        },
                    )
                }

                SectionLabel("Permissions")
                DuoCard {
                    PermissionRow(
                        "Display over other apps",
                        "Lets DUO draw the character and bubbles above other apps. Nothing else: DUO cannot see or control those apps.",
                        canDraw, "Allowed", "Needed", "Review and allow…",
                    ) { showWhy = true }
                    Spacer(Modifier.height(8.dp))
                    PermissionRow(
                        "Notifications",
                        "Shows the “DUO is connected” status with a Stop button, and notifies you if the overlay is off.",
                        notifOk, "Allowed", "Recommended", "Allow notifications",
                    ) {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ctx.startActivity(Permissions.appDetailsIntent(ctx))
                        }
                    }
                    if (!notifOk) {
                        TextButton(onClick = { ctx.startActivity(Permissions.appDetailsIntent(ctx)) }) {
                            Text("Open app settings", color = c.inkSoft, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PermissionRow(
                        "Battery",
                        "Phones that aggressively sleep apps (many Xiaomi, Oppo, Huawei and Samsung models) may stop the overlay. Set DUO to “Unrestricted” in battery settings. DUO never bypasses this on its own.",
                        batteryOk, "Unrestricted", "Optimized", "Open battery settings",
                    ) { ctx.startActivity(Permissions.batterySettingsIntent()) }
                }

                SectionLabel("Look and behavior")
                DuoCard {
                    Text("Message stays for ${s.overlaySeconds} seconds", style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Slider(
                        value = s.overlaySeconds.toFloat(),
                        onValueChange = { v -> vm.settings.update { it.copy(overlaySeconds = v.roundToInt()) } },
                        valueRange = 3f..30f,
                        steps = 26,
                        colors = SliderDefaults.colors(thumbColor = c.rose, activeTrackColor = c.rose, inactiveTrackColor = c.line),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Character size", style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Spacer(Modifier.height(8.dp))
                    SegmentedChoice(listOf("Small", "Medium", "Large"), s.overlaySize) { n ->
                        vm.settings.update { it.copy(overlaySize = n) }
                    }
                    Spacer(Modifier.height(8.dp))
                    ToggleRow("Show typing", "Your partner's character types while they write to you.", s.overlayTyping,
                        { v -> vm.settings.update { it.copy(overlayTyping = v) } })
                    ToggleRow("Show message text", "Turn off to show “New message” instead, so nobody next to you can read it.", s.overlayShowText,
                        { v -> vm.settings.update { it.copy(overlayShowText = v) } })
                    ToggleRow("Hide while DUO is open", "The chat already shows everything.", s.overlayHideInApp,
                        { v -> vm.settings.update { it.copy(overlayHideInApp = v) } })
                    ToggleRow("Start after restart", "Brings the overlay back when the phone reboots.", s.startOnBoot,
                        { v -> vm.settings.update { it.copy(startOnBoot = v) } })
                }

                SectionLabel("Tools")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Test the overlay", {
                        if (!s.overlayEnabled || !canDraw) {
                            Toast.makeText(ctx, "Turn the overlay on first.", Toast.LENGTH_SHORT).show()
                        } else {
                            OverlayService.test(ctx)
                            Toast.makeText(ctx, "Switch to another app. $partnerName's character appears in 5 seconds.", Toast.LENGTH_LONG).show()
                        }
                    }, Modifier.fillMaxWidth())
                    SoftButton("Reset position", {
                        vm.resetOverlayPosition()
                        Toast.makeText(ctx, "Position reset.", Toast.LENGTH_SHORT).show()
                    }, Modifier.fillMaxWidth())
                    SoftButton("Stop the overlay service now", { vm.setOverlayEnabled(false) }, Modifier.fillMaxWidth(), danger = true)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showWhy) {
        AlertDialog(
            onDismissRequest = { showWhy = false },
            title = { Text("Allow DUO to appear over other apps?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("DUO needs Android's “Display over other apps” permission to show $partnerName's character and message bubbles on top of the app you're using.")
                    Text(
                        "DUO only draws what you two send each other. It never reads what's on your screen, never watches which apps you use, and never taps or types in other apps. You can switch it off any time.",
                    )
                    Text("Next, Android will open its settings page. Find DUO and turn the permission on.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showWhy = false
                    vm.settings.update { it.copy(overlayEnabled = true) }
                    ctx.startActivity(Permissions.overlaySettingsIntent(ctx))
                }) { Text("Continue to Settings") }
            },
            dismissButton = { TextButton(onClick = { showWhy = false }) { Text("Not now") } },
        )
    }
}

@Composable
fun PrivacyScreen(vm: AppViewModel, ready: SessionState.Ready, onBack: () -> Unit) {
    val c = Duo.colors
    val s by vm.settings.state.collectAsStateWithLifecycle()
    val blockedFlow = remember(ready.me.uid) { vm.blocked(ready.me.uid) }
    val blocked by blockedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var showDelete by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }

    DuoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            ScreenTopBar("Privacy and appearance", onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                SectionLabel("Appearance")
                DuoCard {
                    SegmentedChoice(listOf("System", "Light", "Dark"), s.themeMode) { n ->
                        vm.settings.update { it.copy(themeMode = n) }
                    }
                }

                SectionLabel("What ${ready.partnerName} can see")
                DuoCard {
                    ToggleRow("Read receipts", "Show when you've read their messages. If off, you won't see theirs either.", s.shareReadReceipts,
                        { v -> vm.settings.update { it.copy(shareReadReceipts = v) } })
                    ToggleRow("Typing indicator", "Let their character type while you write.", s.shareTyping,
                        { v -> vm.settings.update { it.copy(shareTyping = v) } })
                    ToggleRow("Online status", "Show when you're in the app.", s.shareOnline,
                        { v -> vm.settings.update { it.copy(shareOnline = v) } })
                }

                SectionLabel("What DUO never does")
                DuoCard {
                    val promises = listOf(
                        "Never reads other apps' screens or content.",
                        "Never watches which apps you open or use.",
                        "Never taps, swipes or types inside other apps.",
                        "Only shows messages and animations sent through DUO.",
                        "The overlay stops whenever you switch it off or press Stop in its notification.",
                    )
                    promises.forEach {
                        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("✓", color = c.success, style = MaterialTheme.typography.titleMedium)
                            Text(it, color = c.ink, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                SectionLabel("Where your chat lives")
                DuoCard {
                    Text(
                        "Messages are stored in your own Firebase project and locked to the two of you by its security rules. They're encrypted on the way there, but not end-to-end encrypted: whoever administers that Firebase project could read them. Unpairing deletes the conversation once the optional Cloud Function is deployed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.inkSoft,
                    )
                }

                if (blocked.isNotEmpty()) {
                    SectionLabel("Blocked")
                    DuoCard {
                        blocked.forEach { (uid, name) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(name.ifBlank { "Someone" }, color = c.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { vm.unblock(ready.me.uid, uid) }) {
                                    Text("Unblock", color = c.rose, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                SectionLabel("Account")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Sign out", { vm.signOut() }, Modifier.fillMaxWidth())
                    SoftButton("Delete my account and data", { showDelete = true }, Modifier.fillMaxWidth(), danger = true)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false; vm.clearMessages() },
            title = { Text("Delete your account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This ends your pairing, deletes your profile and removes your account. It can't be undone. Enter your password to confirm.")
                    DuoField(password, { password = it }, "Password", password = true, imeAction = ImeAction.Done)
                    vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteAccount(password, ready.pair) }, enabled = password.isNotEmpty() && !vm.busy) {
                    Text("Delete everything", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDelete = false; vm.clearMessages() }) { Text("Cancel") } },
        )
    }
}
