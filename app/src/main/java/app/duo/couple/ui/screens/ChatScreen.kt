@file:OptIn(ExperimentalFoundationApi::class)

package app.duo.couple.ui.screens

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.couple.avatar.AvatarCanvas
import app.duo.couple.avatar.AvatarCrop
import app.duo.couple.avatar.AvatarCue
import app.duo.couple.avatar.AvatarState
import app.duo.couple.data.AppSettings
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.ChatMessage
import app.duo.couple.data.MessageStatus
import app.duo.couple.data.PartnerState
import app.duo.couple.data.SessionState
import app.duo.couple.ui.ChatViewModel
import app.duo.couple.ui.components.GradientButton
import app.duo.couple.ui.components.SoftButton
import app.duo.couple.ui.theme.Duo
import java.util.Date

private val EMOJIS = listOf(
    "❤️", "😘", "🥰", "😍", "😂", "😭", "🥺", "😴", "🔥", "🎉", "👍", "🙏",
    "💋", "💕", "✨", "😅", "🤗", "🌹", "😊", "😉", "🤍", "🍕", "☕", "🌙",
)

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    ready: SessionState.Ready,
    settings: AppSettings,
    unpairing: Boolean,
    onOpenAvatar: () -> Unit,
    onOpenCoupleStage: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onUnpair: (block: Boolean) -> Unit,
) {
    val c = Duo.colors
    val messages by vm.messages.collectAsStateWithLifecycle()
    val messageError by vm.messageError.collectAsStateWithLifecycle()
    val partner by vm.partnerState.collectAsStateWithLifecycle()
    val partnerAvatar by vm.partnerAvatar.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val s by settings.state.collectAsStateWithLifecycle()
    val draft = vm.draft
    var emojiOpen by remember { mutableStateOf(false) }
    var stageOpen by rememberSaveable { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var unpairDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    // Presence and read receipts only run while this screen is actually visible.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> vm.setActive(true)
                Lifecycle.Event.ON_STOP -> vm.setActive(false)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            vm.setActive(false)
        }
    }
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0)
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        // ---- header
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                AvatarCanvas(partnerAvatar ?: AvatarConfig(), Modifier.size(46.dp), crop = AvatarCrop.HEAD, animate = false)
                if (partner.online) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(13.dp).clip(CircleShape).background(c.bg).padding(2.dp)
                            .clip(CircleShape).background(c.success),
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(ready.partnerName, style = MaterialTheme.typography.titleLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = statusText(partner)
                Text(status.first, style = MaterialTheme.typography.bodySmall, color = if (status.second) c.success else c.inkSoft)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "Menu", tint = c.ink) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("My character") },
                        leadingIcon = { Icon(Icons.Rounded.Face, null) },
                        onClick = { menuOpen = false; onOpenAvatar() },
                    )
                    DropdownMenuItem(
                        text = { Text("3D couple stage") },
                        leadingIcon = { Icon(Icons.Rounded.Face, null) },
                        onClick = { menuOpen = false; onOpenCoupleStage() },
                    )
                    DropdownMenuItem(
                        text = { Text("Floating overlay") },
                        leadingIcon = { Icon(Icons.Rounded.Layers, null) },
                        onClick = { menuOpen = false; onOpenOverlay() },
                    )
                    DropdownMenuItem(
                        text = { Text("Privacy") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                        onClick = { menuOpen = false; onOpenPrivacy() },
                    )
                    DropdownMenuItem(
                        text = { Text("Unpair…", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.LinkOff, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; unpairDialog = true },
                    )
                }
            }
        }

        // ---- the two characters
        DuoStage(
            mine = ready.me.avatar ?: AvatarConfig(),
            theirs = partnerAvatar,
            myName = ready.me.displayName,
            partnerName = ready.partnerName,
            myTyping = draft.isNotBlank(),
            partnerTyping = partner.typing,
            myCue = vm.myCue,
            partnerCue = vm.partnerCue,
            expanded = stageOpen,
            onToggle = { stageOpen = !stageOpen },
        )

        AnimatedVisibility(!online, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
                    .background(c.surfaceAlt).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.WifiOff, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("You're offline. Messages will send when you're back.", style = MaterialTheme.typography.bodySmall, color = c.inkSoft)
            }
        }

        AnimatedVisibility(!s.overlayEnabled && !s.overlayHintDismissed) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceAlt).padding(14.dp),
            ) {
                Text("Let ${ready.partnerName} pop up over your apps", style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text(
                    "Turn on the floating overlay to see their character and messages without leaving what you're doing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkSoft,
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenOverlay) { Text("Set it up", color = c.rose, style = MaterialTheme.typography.labelLarge) }
                    TextButton(onClick = { settings.update { it.copy(overlayHintDismissed = true) } }) {
                        Text("Not now", color = c.inkSoft, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // ---- messages
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (partner.typing) item(key = "typing") { TypingBubble() }
            items(messages, key = { it.id }) { m ->
                MessageBubble(
                    m = m,
                    mine = m.senderId == vm.me,
                    onReply = { vm.replyTo = m },
                    onCopy = { clipboard.setText(AnnotatedString(m.text)) },
                    onDelete = { vm.delete(m) },
                )
            }
            if (messages.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Say hi to ${ready.partnerName}", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text(
                            "Your character will wave on their screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkSoft,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(messageError != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp)).background(c.surfaceAlt).padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(messageError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = vm::retryMessages) {
                    Text("Retry", color = c.rose, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        vm.sendError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clickable { vm.sendError = null },
            )
        }

        // ---- composer
        Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().imePadding()) {
            AnimatedVisibility(vm.replyTo != null) {
                val r = vm.replyTo
                if (r != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(14.dp))
                            .background(c.surfaceAlt).height(IntrinsicSize.Min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(c.rose))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(
                                if (r.senderId == vm.me) "Replying to yourself" else "Replying to ${ready.partnerName}",
                                style = MaterialTheme.typography.labelMedium, color = c.rose,
                            )
                            Text(r.text, style = MaterialTheme.typography.bodySmall, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { vm.replyTo = null }) { Icon(Icons.Rounded.Close, "Cancel reply", tint = c.inkSoft) }
                    }
                }
            }
            AnimatedVisibility(emojiOpen) {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(EMOJIS) { e ->
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).clickable {
                                vm.draft += e
                                vm.onDraftChanged(vm.draft)
                            },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = { emojiOpen = !emojiOpen }) {
                    Icon(Icons.Rounded.EmojiEmotions, "Emojis", tint = if (emojiOpen) c.rose else c.inkSoft)
                }
                TextField(
                    value = draft,
                    onValueChange = { vm.draft = it.take(2000); vm.onDraftChanged(vm.draft) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message ${ready.partnerName}", color = c.inkSoft) },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 5,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = c.surfaceAlt,
                        unfocusedContainerColor = c.surfaceAlt,
                        cursorColor = c.rose,
                        focusedTextColor = c.ink,
                        unfocusedTextColor = c.ink,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                val canSend = draft.isNotBlank() && !vm.sending
                Box(
                    Modifier.size(52.dp).clip(CircleShape)
                        .background(if (canSend) c.brand else Brush.linearGradient(listOf(c.line, c.line)))
                        .clickable(enabled = canSend) {
                            vm.send(vm.draft)
                            emojiOpen = false
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = if (canSend) Color.White else c.inkSoft)
                }
            }
        }
    }

    if (unpairDialog) {
        AlertDialog(
            onDismissRequest = { unpairDialog = false },
            title = { Text("Unpair from ${ready.partnerName}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This ends your private chat for both of you and removes the conversation. You can pair again later with a new code.",
                    )
                    TextButton(onClick = { unpairDialog = false; onUnpair(true) }, enabled = !unpairing) {
                        Text("Unpair and block", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { unpairDialog = false; onUnpair(false) }, enabled = !unpairing) {
                    Text("Unpair", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { unpairDialog = false }) { Text("Cancel") } },
        )
    }
}

private fun statusText(p: PartnerState): Pair<String, Boolean> = when {
    p.typing -> "typing…" to true
    p.online -> "online" to true
    p.lastSeenMs > 0L -> "last seen " + DateUtils.getRelativeTimeSpanString(
        p.lastSeenMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
    ).toString().replaceFirstChar { it.lowercase() } to false
    else -> "offline" to false
}

@Composable
private fun DuoStage(
    mine: AvatarConfig,
    theirs: AvatarConfig?,
    myName: String,
    partnerName: String,
    myTyping: Boolean,
    partnerTyping: Boolean,
    myCue: AvatarCue?,
    partnerCue: AvatarCue?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val c = Duo.colors
    val shape = RoundedCornerShape(28.dp)
    val pulse by rememberInfiniteTransition(label = "heart").animateFloat(
        initialValue = 0.88f, targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.surfaceAlt, c.surface)))
            .border(1.dp, c.line, shape)
            .clickable(onClick = onToggle)
            .animateContentSize(),
    ) {
        val crop = if (expanded) AvatarCrop.FULL else AvatarCrop.HEAD
        Row(
            Modifier.fillMaxWidth().height(if (expanded) 176.dp else 84.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                AvatarCanvas(
                    mine, Modifier.weight(1f).fillMaxWidth(),
                    state = if (myTyping) AvatarState.TYPING else AvatarState.IDLE, cue = myCue, crop = crop,
                )
                Text(myName, style = MaterialTheme.typography.labelSmall, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                Icons.Rounded.Favorite, null, tint = c.rose,
                modifier = Modifier.align(Alignment.CenterVertically).size(22.dp).scale(pulse),
            )
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                AvatarCanvas(
                    theirs ?: AvatarConfig(), Modifier.weight(1f).fillMaxWidth(),
                    state = if (partnerTyping) AvatarState.TYPING else AvatarState.IDLE, cue = partnerCue, crop = crop,
                )
                Text(partnerName, style = MaterialTheme.typography.labelSmall, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TypingBubble() {
    val c = Duo.colors
    val t = rememberInfiniteTransition(label = "typing")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Row(
            Modifier.clip(RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)).background(c.bubbleTheirs)
                .border(1.dp, c.line, RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (i in 0..2) {
                val a by t.animateFloat(
                    initialValue = 0.25f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(520, delayMillis = i * 140), RepeatMode.Reverse), label = "dot$i",
                )
                Box(Modifier.size(8.dp).clip(CircleShape).background(c.rose.copy(alpha = a)))
            }
        }
    }
}

@Composable
private fun MessageBubble(m: ChatMessage, mine: Boolean, onReply: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    val c = Duo.colors
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val shape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp) else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
    val fg = if (mine) Color.White else c.onBubbleTheirs
    val time = remember(m.createdAtMs) { DateFormat.getTimeFormat(ctx).format(Date(m.createdAtMs)) }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Box {
            Column(
                Modifier
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .then(if (mine) Modifier.background(c.brand) else Modifier.background(c.bubbleTheirs).border(1.dp, c.line, shape))
                    .combinedClickable(onClick = {}, onLongClick = { if (!m.deleted) menu = true })
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                if (!m.replyToText.isNullOrEmpty() && !m.deleted) {
                    Row(
                        Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(10.dp))
                            .background(fg.copy(alpha = 0.14f)).height(IntrinsicSize.Min),
                    ) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(if (mine) Color.White else c.rose))
                        Text(
                            m.replyToText,
                            style = MaterialTheme.typography.bodySmall,
                            color = fg.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
                if (m.deleted) {
                    Text("This message was deleted", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = fg.copy(alpha = 0.7f))
                } else {
                    Text(m.text, style = MaterialTheme.typography.bodyLarge, color = fg)
                }
                Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(time, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                    if (mine && !m.deleted) {
                        Spacer(Modifier.width(4.dp))
                        when (m.status) {
                            MessageStatus.SENDING -> Icon(Icons.Rounded.Schedule, "Sending", tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(13.dp))
                            MessageStatus.SENT -> Icon(Icons.Rounded.Check, "Sent", tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                            MessageStatus.DELIVERED -> Icon(Icons.Rounded.DoneAll, "Delivered", tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                            MessageStatus.READ -> Icon(Icons.Rounded.DoneAll, "Read", tint = Color(0xFF8CF0D5), modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Reply") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Reply, null) },
                    onClick = { menu = false; onReply() },
                )
                DropdownMenuItem(
                    text = { Text("Copy") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                    onClick = { menu = false; onCopy() },
                )
                if (mine) {
                    DropdownMenuItem(
                        text = { Text("Delete for both", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}
