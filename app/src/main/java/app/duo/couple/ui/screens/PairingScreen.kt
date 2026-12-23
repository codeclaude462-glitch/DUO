package app.duo.couple.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.couple.avatar.AvatarCanvas
import app.duo.couple.avatar.AvatarCrop
import app.duo.couple.avatar.AvatarState
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.PairingCodes
import app.duo.couple.data.SessionState
import app.duo.couple.ui.AppViewModel
import app.duo.couple.ui.components.DuoBackground
import app.duo.couple.ui.components.DuoCard
import app.duo.couple.ui.components.DuoField
import app.duo.couple.ui.components.GradientButton
import app.duo.couple.ui.components.SoftButton
import app.duo.couple.ui.components.StepDots
import app.duo.couple.ui.theme.Duo

/**
 * Pairing in four moves, all visible to both people:
 *  1. A makes a code.  2. B enters it and sees A's name.  3. B sends a request.  4. A approves.
 * Until A approves, nothing is shared and B cannot read anything.
 */
@Composable
fun PairingScreen(vm: AppViewModel, state: SessionState.NeedsPairing) {
    val c = Duo.colors
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val me = state.me
    val pending = state.pending ?: vm.generatedPair?.takeIf { it.ownerUid == me.uid }
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = share my code, 1 = enter a code
    var code by rememberSaveable { mutableStateOf("") }

    DuoBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(20.dp))
            StepDots(3, 2)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarCanvas(
                    me.avatar ?: AvatarConfig(),
                    Modifier.size(84.dp),
                    state = AvatarState.IDLE,
                    crop = AvatarCrop.BUST,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Now, your person", style = MaterialTheme.typography.headlineMedium, color = c.ink)
                    Text(
                        "Pair once. After that, your characters can visit each other's screens.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.inkSoft,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))

            when {
                pending == null -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ModeButton("Share my code", mode == 0, Modifier.weight(1f)) { mode = 0; vm.clearLookup() }
                        ModeButton("I have a code", mode == 1, Modifier.weight(1f)) { mode = 1; vm.clearLookup() }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (mode == 0) {
                        DuoCard {
                            Text("Make a private code", style = MaterialTheme.typography.titleLarge, color = c.ink)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "You'll get an 8-character code to send to your person. It works for 24 hours, and you approve the connection before anything is shared.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.inkSoft,
                            )
                            Spacer(Modifier.height(16.dp))
                            GradientButton("Generate my code", { vm.createCode(me) }, Modifier.fillMaxWidth(), loading = vm.busy)
                        }
                    } else {
                        val found = vm.lookedUp
                        if (found == null) {
                            DuoCard {
                                Text("Enter their code", style = MaterialTheme.typography.titleLarge, color = c.ink)
                                Spacer(Modifier.height(12.dp))
                                DuoField(
                                    code, { code = PairingCodes.normalize(it).take(PairingCodes.LENGTH) }, "8-character code",
                                    imeAction = ImeAction.Done,
                                    onDone = { if (code.length == PairingCodes.LENGTH) vm.lookupCode(code, me.uid) },
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Letters and numbers. There's no 0, 1, I, L or O.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkSoft,
                                )
                                Spacer(Modifier.height(16.dp))
                                GradientButton(
                                    "Continue", { vm.lookupCode(code, me.uid) }, Modifier.fillMaxWidth(),
                                    enabled = code.length == PairingCodes.LENGTH, loading = vm.busy,
                                )
                            }
                        } else {
                            DuoCard {
                                Text("Connect with ${found.ownerName}?", style = MaterialTheme.typography.titleLarge, color = c.ink)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "They'll get a request on their phone and must approve it. Only continue if this is really your person.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.inkSoft,
                                )
                                Spacer(Modifier.height(16.dp))
                                GradientButton("Send request", { vm.requestJoin(found, me) }, Modifier.fillMaxWidth(), loading = vm.busy)
                                Spacer(Modifier.height(8.dp))
                                SoftButton("Back", { vm.clearLookup() }, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                pending.isIncomingRequest(me.uid) -> {
                    DuoCard {
                        Text("${pending.joinerName} wants to connect", style = MaterialTheme.typography.titleLarge, color = c.ink)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "They entered your code. Approve only if this is your person. Once approved, your avatars and messages sync between your two phones.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.inkSoft,
                        )
                        Spacer(Modifier.height(16.dp))
                        GradientButton("Approve", { vm.approve(pending) }, Modifier.fillMaxWidth(), loading = vm.busy)
                        Spacer(Modifier.height(8.dp))
                        SoftButton("Decline", { vm.decline(pending) }, Modifier.fillMaxWidth(), danger = true)
                    }
                }

                pending.isWaitingForApproval(me.uid) -> {
                    val owner = pending.nameOf(pending.ownerUid).ifBlank { "your partner" }
                    DuoCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = c.rose, strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(14.dp))
                            Text("Waiting for $owner to approve…", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Keep this screen open. It moves on by itself the moment they approve.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.inkSoft,
                        )
                        Spacer(Modifier.height(16.dp))
                        SoftButton("Cancel request", { vm.cancelPairing(pending, me.uid) }, Modifier.fillMaxWidth())
                    }
                }

                else -> {
                    val pretty = PairingCodes.pretty(pending.code)
                    DuoCard {
                        Text("YOUR PRIVATE CODE", style = MaterialTheme.typography.labelMedium, color = c.inkSoft)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            pretty,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 40.sp,
                            letterSpacing = 4.sp,
                            color = c.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Send it to your person. It expires in 24 hours.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.inkSoft,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SoftButton("Copy", {
                                clipboard.setText(AnnotatedString(pending.code))
                                Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
                            }, Modifier.weight(1f), leading = Icons.Rounded.ContentCopy)
                            GradientButton("Share", {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Join me on DUO 💕 My pairing code is $pretty. Install DUO, create your character, then choose “I have a code”.",
                                    )
                                }
                                ctx.startActivity(Intent.createChooser(send, "Share pairing code"))
                            }, Modifier.weight(1f), leading = Icons.Rounded.Share)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = c.rose, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Waiting for your person to enter the code…", style = MaterialTheme.typography.bodyMedium, color = c.inkSoft)
                    }
                    Spacer(Modifier.height(16.dp))
                    SoftButton("Cancel and start over", { vm.cancelPairing(pending, me.uid) }, Modifier.fillMaxWidth())
                }
            }

            vm.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { vm.signOut() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Sign out", color = c.inkSoft, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) GradientButton(label, onClick, modifier) else SoftButton(label, onClick, modifier)
}
