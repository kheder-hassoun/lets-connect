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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Done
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

class ChatViewModel(private val repository: LinkRepository) : ViewModel() {
    val messages = repository.messages
    val state = repository.state
    val peer = repository.peer

    fun send(text: String): Boolean = repository.sendText(text)
    fun setVisible(visible: Boolean) { repository.chatVisible.value = visible }
}

@Composable
fun ChatScreen(viewModel: ChatViewModel = koinViewModel()) {
    val messages by viewModel.messages.collectAsState()
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()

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
    ChatContent(messages, state, peer, onSend = viewModel::send)
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@Composable
fun ChatContent(
    messages: List<ChatMessage>,
    state: LinkState,
    peer: SavedPeer?,
    onSend: (String) -> Boolean,
) {

    val connected = state is LinkState.Connected
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val peerName = (state as? LinkState.Connected)?.peer?.displayName ?: peer?.name ?: peer?.host.orEmpty()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        if (onSend(draft)) draft = ""
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(peerName, size = 40, keyHex = peer?.keyHex)
            Spacer(Modifier.width(Spacing.md))
            Text(
                peerName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
            StatusPill(state)
        }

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
                items(messages, key = { "${it.incoming}-${it.id}" }) { MessageBubble(it) }
            }
        }

        if (!connected) {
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
                enabled = connected && draft.isNotBlank(),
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
private fun MessageBubble(message: ChatMessage) {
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
                Text(message.text, style = MaterialTheme.typography.bodyLarge, color = onContainer)
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    Text(time, style = MaterialTheme.typography.labelSmall, color = meta)
                    if (mine) {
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
