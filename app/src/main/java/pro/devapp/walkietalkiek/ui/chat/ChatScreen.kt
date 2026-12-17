package pro.devapp.walkietalkiek.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import pro.devapp.walkietalkiek.link.Conversation
import pro.devapp.walkietalkiek.link.VoicePlayer
import pro.devapp.walkietalkiek.link.VoiceClip
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VpnKey
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.ui.components.LtrText
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.mutableIntStateOf
import pro.devapp.walkietalkiek.link.Transmission
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.ChatMessage
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import pro.devapp.walkietalkiek.ui.components.StatusPill
import java.text.DateFormat
import java.util.Date

class ChatViewModel(private val repository: LinkRepository, private val voice: VoicePlayer) : ViewModel() {
    val playing = voice.playing
    val chatCode = repository.chatCode
    val keyOffered = repository.keyOffered
    val canShareKey = repository.canShareAudioKey
    fun shareKey() = repository.shareAudioKey()
    fun acceptKey(contactKey: String) = repository.acceptAudioKey(contactKey)
    fun dismissKey(contactKey: String) = repository.dismissAudioKey(contactKey)
    val speed = voice.speed
    fun toggleVoice(file: String, outgoing: Boolean) = voice.toggle(file, outgoing)
    fun seekVoice(file: String, outgoing: Boolean, fraction: Float) = voice.seek(file, outgoing, fraction)
    fun cycleSpeed() = voice.cycleSpeed()
    suspend fun waveform(file: String) = voice.waveform(file)
    override fun onCleared() = voice.stop()

    val conversations = repository.conversations
    val state = repository.state
    val peer = repository.peer

    fun messagesWith(key: String) = repository.messagesWith(key)
    fun send(text: String): Boolean = repository.sendText(text)
    fun setVisible(visible: Boolean) { repository.chatVisible.value = visible }
    fun setOpen(key: String?) { repository.openChat.value = key }
    fun switchTo(key: String) = repository.selectContact(key)
}

@Composable
fun ChatScreen(viewModel: ChatViewModel = koinViewModel()) {
    val conversations by viewModel.conversations.collectAsState()
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()
    // The volume keys follow what is audible: a voice clip plays on the media volume, everything else
    // (live push-to-talk) on the call volume that MainActivity normally binds the keys to.
    val clipPlaying by viewModel.playing.collectAsState()
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.DisposableEffect(clipPlaying != null) {
        val activity = generateSequence(hostContext) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        activity?.volumeControlStream =
            if (clipPlaying != null) android.media.AudioManager.STREAM_MUSIC else android.media.AudioManager.STREAM_VOICE_CALL
        onDispose { activity?.volumeControlStream = android.media.AudioManager.STREAM_VOICE_CALL }
    }
    // Opens the selected contact's chat first; the arrow in its header goes back to the list.
    var open by rememberSaveable { mutableStateOf(peer?.keyHex) }

    // The chat counts as "seen" only while it is on screen and the app is in the foreground.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> viewModel.setVisible(true)
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> viewModel.setVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) viewModel.setVisible(true)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setVisible(false)
        }
    }
    androidx.compose.runtime.DisposableEffect(open) {
        viewModel.setOpen(open)
        onDispose { viewModel.setOpen(null) }
    }

    val key = open
    if (key == null) {
        ChatList(conversations, onOpen = { open = it })
    } else {
        androidx.activity.compose.BackHandler { open = null }
        val messages by remember(key) { viewModel.messagesWith(key) }.collectAsState(emptyList())
        val name = conversations.firstOrNull { it.key == key }?.name.orEmpty()
        val active = peer?.keyHex == key
        val playing by viewModel.playing.collectAsState()
        val speed by viewModel.speed.collectAsState()
        val chatCode by viewModel.chatCode.collectAsState()
        val offered by viewModel.keyOffered.collectAsState()
        val canShareKey by viewModel.canShareKey.collectAsState()
        ChatContent(
            messages, state, peer, onSend = viewModel::send,
            voice = VoiceControls(
                playing = playing,
                speed = speed,
                onToggle = viewModel::toggleVoice,
                onSeek = viewModel::seekVoice,
                onSpeed = viewModel::cycleSpeed,
                waveform = viewModel::waveform
            ),
            chatCode = chatCode.takeIf { active },
            keyOffered = key in offered,
            canShareKey = canShareKey,
            onShareKey = viewModel::shareKey,
            onAcceptKey = { viewModel.acceptKey(key) },
            onDismissKey = { viewModel.dismissKey(key) },
            title = name, titleKey = key, active = active,
            onBack = { open = null },
            onSwitch = { viewModel.switchTo(key) }
        )
    }
}

/** Every contact's chat with its last message, newest first. */
@Composable
fun ChatList(conversations: List<Conversation>, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (conversations.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(Spacing.xl), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.chat_list_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(conversations, key = { it.key }) { c ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onOpen(c.key) }
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PeerAvatar(c.name, size = 44, keyHex = c.key)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            c.last?.text ?: stringResource(R.string.chat_no_messages),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        c.last?.let {
                            Text(
                                remember(it.timestampMs) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.timestampMs)) },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (c.unread > 0) {
                            Spacer(Modifier.size(4.dp))
                            Box(
                                Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(c.unread.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@Composable
fun ChatContent(
    messages: List<ChatMessage>,
    state: LinkState,
    peer: SavedPeer?,
    onSend: (String) -> Boolean,
    /** The conversation shown, when it is not simply the selected contact. */
    title: String? = null,
    titleKey: String? = null,
    /** False for a contact that is not selected: its history can be read, but nothing can be sent. */
    active: Boolean = true,
    onBack: (() -> Unit)? = null,
    onSwitch: (() -> Unit)? = null,
    /** The voice recording playing now, and the tap handler for a voice bubble. */
    voice: VoiceControls = VoiceControls(),
    /** The end-to-end code of this connection; null until the secure channel is ready. */
    chatCode: String? = null,
    /** This contact offered its audio key and is waiting for an answer. */
    keyOffered: Boolean = false,
    canShareKey: Boolean = false,
    onShareKey: () -> Boolean = { false },
    onAcceptKey: () -> Unit = {},
    onDismissKey: () -> Unit = {},
) {
    var showCode by rememberSaveable { mutableStateOf(false) }
    var confirmShare by rememberSaveable { mutableStateOf(false) }
    var confirmUse by rememberSaveable { mutableStateOf(false) }

    val connected = active && state is LinkState.Connected
    val secure = connected && chatCode != null
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val peerName = title?.takeIf { it.isNotBlank() }
        ?: (state as? LinkState.Connected)?.peer?.displayName ?: peer?.name ?: peer?.host.orEmpty()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        if (onSend(draft)) draft = ""
    }

    ChatDialogs(
        peerName, chatCode,
        showCode, { showCode = false },
        confirmShare, canShareKey, { confirmShare = false }, { confirmShare = false; onShareKey() },
        confirmUse, { confirmUse = false }, { confirmUse = false; onAcceptKey() }
    )

    Column(Modifier.fillMaxSize().imePadding()) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                }
            }
            PeerAvatar(peerName, size = 40, keyHex = titleKey ?: peer?.keyHex)
            Spacer(Modifier.width(Spacing.md))
            Text(
                peerName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
            if (secure) {
                androidx.compose.material3.IconButton(onClick = { confirmShare = true }) {
                    Icon(Icons.Rounded.VpnKey, contentDescription = stringResource(R.string.key_share_action))
                }
            }
            if (active) StatusPill(state)
        }
        EncryptionBar(chatCode, connected, onClick = { showCode = true })

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                EmptyChat(Modifier.align(Alignment.Center))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val lastKeyId = messages.lastOrNull { it.kind == ChatMessage.Kind.KEY_RECEIVED }?.id
                items(messages, key = { "${it.incoming}-${it.id}" }) {
                    if (it.kind == ChatMessage.Kind.TEXT) MessageBubble(it, voice)
                    else KeyNote(
                        it, peerName,
                        actionable = keyOffered && it.id == lastKeyId,
                        onUse = { confirmUse = true },
                        onDismiss = onDismissKey
                    )
                }
            }
        }

        if (!active) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.chat_inactive, peerName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (onSwitch != null) {
                    TextButton(onClick = onSwitch) { Text(stringResource(R.string.chat_switch, peerName)) }
                }
            }
        } else if (connected && chatCode == null) {
            Text(
                stringResource(R.string.e2e_not_secure_hint),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else if (!connected) {
            Text(
                stringResource(R.string.chat_not_connected),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        // Composer
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.Bottom
        ) {
            TextField(
                value = draft,
                onValueChange = { draft = it.take(2_000) },
                placeholder = { Text(stringResource(R.string.chat_hint)) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(26.dp),
                maxLines = 5,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() })
            )
            Spacer(Modifier.width(Spacing.sm))
            FilledIconButton(
                onClick = ::send,
                enabled = secure && draft.isNotBlank(),
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors()
            ) {
                // The send arrow points along the reading direction, so it mirrors in RTL.
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.chat_send))
            }
        }
    }
}


@Composable
private fun ChatDialogs(
    peerName: String,
    chatCode: String?,
    showCode: Boolean, onCloseCode: () -> Unit,
    confirmShare: Boolean, canShareKey: Boolean, onCloseShare: () -> Unit, onShare: () -> Unit,
    confirmUse: Boolean, onCloseUse: () -> Unit, onUse: () -> Unit
) {
    if (showCode) {
        AlertDialog(
            onDismissRequest = onCloseCode,
            icon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.extra.success) },
            title = { Text(stringResource(R.string.e2e_dialog_title), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.e2e_dialog_body, peerName), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.e2e_dialog_code), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (chatCode != null) {
                        LtrText(chatCode, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Text(stringResource(R.string.e2e_bar_offline), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(stringResource(R.string.e2e_dialog_compare), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = onCloseCode) { Text(stringResource(R.string.lock_close)) } }
        )
    }
    if (confirmShare) {
        AlertDialog(
            onDismissRequest = onCloseShare,
            icon = { Icon(Icons.Rounded.VpnKey, null) },
            title = { Text(stringResource(R.string.key_share_title)) },
            text = { Text(stringResource(if (canShareKey) R.string.key_share_body else R.string.key_share_none, peerName)) },
            confirmButton = {
                if (canShareKey) TextButton(onClick = onShare) { Text(stringResource(R.string.key_share_send)) }
                else TextButton(onClick = onCloseShare) { Text(stringResource(R.string.lock_close)) }
            },
            dismissButton = if (canShareKey) ({ TextButton(onClick = onCloseShare) { Text(stringResource(R.string.contact_cancel)) } }) else null
        )
    }
    if (confirmUse) {
        AlertDialog(
            onDismissRequest = onCloseUse,
            icon = { Icon(Icons.Rounded.VpnKey, null) },
            title = { Text(stringResource(R.string.key_use_title)) },
            text = { Text(stringResource(R.string.key_use_body)) },
            confirmButton = { TextButton(onClick = onUse) { Text(stringResource(R.string.key_use)) } },
            dismissButton = { TextButton(onClick = onCloseUse) { Text(stringResource(R.string.contact_cancel)) } }
        )
    }
}

/** The always-visible reminder that this chat is encrypted, with the code both phones share. */
@Composable
private fun EncryptionBar(code: String?, connected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screen)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.extra.success.copy(alpha = 0.12f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.extra.success, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Spacing.sm))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.e2e_bar_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.success)
            if (code != null) {
                LtrText(code, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    stringResource(if (connected) R.string.e2e_bar_waiting else R.string.e2e_bar_offline),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "You sent / X sent you the audio key", never showing the key itself. */
@Composable
private fun KeyNote(message: ChatMessage, peerName: String, actionable: Boolean, onUse: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = Spacing.md, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.VpnKey, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                if (message.kind == ChatMessage.Kind.KEY_SENT) stringResource(R.string.key_sent)
                else stringResource(R.string.key_received, peerName),
                style = MaterialTheme.typography.labelLarge
            )
        }
        if (actionable) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(onClick = onUse) { Text(stringResource(R.string.key_use)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.key_dismiss)) }
            }
        }
    }
}

@Composable
private fun EmptyChat(modifier: Modifier) {
    Column(modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.ChatBubbleOutline,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(20.dp).size(32.dp)
            )
        }
        Text(
            stringResource(R.string.chat_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, voice: VoiceControls) {
    val time = remember(message.timestampMs) {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.timestampMs))
    }
    val mine = !message.incoming
    val container = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val onContainer = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val meta = onContainer.copy(alpha = 0.7f)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            // "Start" and "End" corners follow the layout direction, so the tail flips in RTL.
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (mine) 20.dp else 6.dp,
                bottomEnd = if (mine) 6.dp else 20.dp
            ),
            color = container,
            border = if (mine) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                val clip = message.voice
                if (clip != null) {
                    VoiceRow(clip, outgoing = mine, voice = voice, mine = mine)
                } else {
                    Text(message.text, style = MaterialTheme.typography.bodyLarge, color = onContainer)
                }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    Text(time, style = MaterialTheme.typography.labelSmall, color = meta)
                    if (mine && clip == null) {
                        Spacer(Modifier.width(4.dp))
                        val (icon, description) = when (message.status) {
                            ChatMessage.Status.SENDING -> Icons.Rounded.Schedule to R.string.chat_status_sending
                            ChatMessage.Status.SENT -> Icons.Rounded.Done to R.string.chat_status_sent
                            ChatMessage.Status.DELIVERED -> Icons.Rounded.DoneAll to R.string.chat_status_delivered
                            ChatMessage.Status.READ -> Icons.Rounded.DoneAll to R.string.chat_status_read
                            ChatMessage.Status.FAILED -> Icons.Rounded.ErrorOutline to R.string.chat_status_failed
                            ChatMessage.Status.RECEIVED -> Icons.Rounded.Done to R.string.chat_status_delivered
                        }
                        Icon(
                            icon,
                            contentDescription = stringResource(description),
                            tint = when (message.status) {
                                ChatMessage.Status.FAILED -> MaterialTheme.colorScheme.errorContainer
                                ChatMessage.Status.READ -> androidx.compose.ui.graphics.Color(0xFF7DE3FF)
                                else -> meta
                            },
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/** What the voice bubbles need from the player. */
class VoiceControls(
    val playing: VoicePlayer.Playing? = null,
    val speed: Float = 1f,
    val onToggle: (file: String, outgoing: Boolean) -> Unit = { _, _ -> },
    val onSeek: (file: String, outgoing: Boolean, fraction: Float) -> Unit = { _, _, _ -> },
    val onSpeed: () -> Unit = {},
    val waveform: suspend (String) -> FloatArray = { FloatArray(0) }
)

/**
 * A saved push-to-talk recording, voice-note style: a round play button, the clip's waveform that
 * fills in as it plays (tap it to jump), the time, and a speed chip.
 */
@Composable
private fun VoiceRow(clip: VoiceClip, outgoing: Boolean, voice: VoiceControls, mine: Boolean) {
    val playing = voice.playing?.takeIf { it.file == clip.file }
    val isPlaying = playing != null
    val accent = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
    val onAccent = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
    val bars by produceState(FloatArray(0), clip.file) { value = runCatching { voice.waveform(clip.file) }.getOrDefault(FloatArray(0)) }
    val target = if (playing != null && clip.durationMs > 0) (playing.positionMs.toFloat() / clip.durationMs).coerceIn(0f, 1f) else 0f
    val progress by animateFloatAsState(target, tween(if (isPlaying) 120 else 250), label = "voiceProgress")
    val shownMs = if (playing != null) playing.positionMs else clip.durationMs
    val seconds = ((shownMs + 500) / 1000).toInt()

    Row(Modifier.width(248.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { voice.onToggle(clip.file, outgoing) },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(isPlaying, label = "playIcon", transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) }) { on ->
                Icon(
                    if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (on) R.string.chat_voice_stop else R.string.chat_voice_play),
                    tint = onAccent,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // A timeline reads left to right in every language.
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Waveform(
                    bars = bars,
                    progress = progress,
                    active = isPlaying,
                    color = accent,
                    onSeek = { voice.onSeek(clip.file, outgoing, it) }
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "%d:%02d".format(seconds / 60, seconds % 60),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent.copy(alpha = 0.85f)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (voice.speed == 1f) "1x" else if (voice.speed == 1.5f) "1.5x" else "2x",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f))
                        .clickable { voice.onSpeed() }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/** Rounded bars scaled to the loudness; the played part is solid, the rest faded. Before the audio is read it shows a flat placeholder. */
@Composable
private fun Waveform(bars: FloatArray, progress: Float, active: Boolean, color: androidx.compose.ui.graphics.Color, onSeek: (Float) -> Unit) {
    val count = if (bars.isEmpty()) VoicePlayer.BARS else bars.size
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "wave").animateFloat(
        1f, 1.18f,
        androidx.compose.animation.core.infiniteRepeatable(tween(420), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "pulse"
    )
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
    ) {
        val slot = size.width / count
        val barWidth = slot * 0.62f
        val playedBars = progress * count
        for (i in 0 until count) {
            val level = if (bars.isEmpty()) 0.18f else bars[i].coerceIn(0.06f, 1f)
            var h = size.height * level
            val isCurrent = active && i == playedBars.toInt()
            if (isCurrent) h = (h * pulse).coerceAtMost(size.height)
            val x = slot * i + (slot - barWidth) / 2
            drawRoundRect(
                color = if (i < playedBars) color else color.copy(alpha = 0.35f),
                topLeft = androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2),
                size = androidx.compose.ui.geometry.Size(barWidth, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2)
            )
        }
    }
}
