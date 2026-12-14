package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import pro.devapp.walkietalkiek.engine.AudioSecurity
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.ui.components.GlowSwitch
import pro.devapp.walkietalkiek.ui.components.GraphMode
import pro.devapp.walkietalkiek.ui.components.SignalBars
import pro.devapp.walkietalkiek.ui.components.LinkGraph
import pro.devapp.walkietalkiek.ui.components.MAX_SAMPLES
import pro.devapp.walkietalkiek.ui.components.linkStatusText
import pro.devapp.walkietalkiek.ui.haptics.rememberVibes
import pro.devapp.walkietalkiek.ui.netBirdText

class TalkViewModel(
    private val repository: LinkRepository,
    settings: AppSettingsRepository,
    netBird: NetBirdManager
) : ViewModel() {
    /** Non-null only while the built-in NetBird carries the link. */
    val netBirdState = combine(netBird.useBuiltIn, netBird.state) { use, state -> if (use) state else null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val state = repository.state
    val peer = repository.peer
    val contacts = repository.contacts
    /** The raw NetBird state and whether it is in use, for the "Network" status line. */
    val network = combine(netBird.useBuiltIn, netBird.state) { use, state -> if (use) state else null }
    fun selectContact(id: String) = repository.selectContact(id)
    fun removeContact(id: String) = repository.removeContact(id)
    val online = repository.enabled
    val speaker = repository.speakerEnabled
    val audioSecurity get() = repository.audioSecurity
    val settings = settings.settings

    /** The other device is talking, or won the race: the button should shake. */
    val rejections = repository.floorRejections

    /** One latency sample per second (null = no link), newest last: feeds the graph. */
    val latency = flow {
        while (true) {
            emit((repository.state.value as? LinkState.Connected)?.rttMs)
            delay(1_000)
        }
    }.scan(emptyList<Long?>()) { history, sample -> (history + sample).takeLast(MAX_SAMPLES) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun press() = repository.pressTalk()
    fun release() = repository.releaseTalk()
    fun setSpeaker(enabled: Boolean) = repository.setSpeakerEnabled(enabled)
}

@Composable
fun TalkScreen(onOnlineChange: (Boolean) -> Unit, onAddContact: () -> Unit, viewModel: TalkViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val online by viewModel.online.collectAsState()
    val speaker by viewModel.speaker.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val latency by viewModel.latency.collectAsState()
    val netBirdState by viewModel.netBirdState.collectAsState()
    val audioSecurity by viewModel.audioSecurity.collectAsState()
    val contacts by viewModel.contacts.collectAsState()

    var rejectTick by remember { mutableIntStateOf(0) }
    val vibes = rememberVibes(settings.vibrationEnabled)
    LaunchedEffect(viewModel, vibes) {
        viewModel.rejections.collect {
            rejectTick++
            vibes.rejected()
        }
    }

    TalkContent(
        state = state,
        peerName = (state as? LinkState.Connected)?.peer?.displayName ?: peer?.name ?: peer?.host.orEmpty(),
        online = online,
        speaker = speaker,
        maxTalkSeconds = settings.talkDurationSeconds,
        latency = latency,
        netBirdState = netBirdState,
        audioSecurity = audioSecurity,
        contacts = ContactPicker(
            items = contacts.map { ContactItem(it.id, it.name?.takeIf(String::isNotBlank) ?: it.host, it.host) },
            selectedId = peer?.id,
            onSelect = viewModel::selectContact,
            onAdd = onAddContact,
            onRemove = viewModel::removeContact
        ),
        rejectTick = rejectTick,
        vibesPress = vibes::press,
        vibesRelease = vibes::release,
        vibesGranted = vibes::granted,
        vibesIncoming = vibes::incoming,
        onBlockedPress = {
            // No request is sent: it is already known that this cannot work.
            rejectTick++
            vibes.rejected()
        },
        onOnlineChange = onOnlineChange,
        onPress = viewModel::press,
        onRelease = viewModel::release,
        onSpeaker = viewModel::setSpeaker
    )
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@Composable
fun TalkContent(
    state: LinkState,
    peerName: String,
    online: Boolean,
    speaker: Boolean,
    maxTalkSeconds: Int,
    latency: List<Long?>,
    onOnlineChange: (Boolean) -> Unit,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onSpeaker: (Boolean) -> Unit,
    netBirdState: NetBirdState? = null,
    audioSecurity: AudioSecurity = AudioSecurity.OFF,
    contacts: ContactPicker = ContactPicker(),
    rejectTick: Int = 0,
    vibesPress: () -> Unit = {},
    vibesRelease: () -> Unit = {},
    vibesGranted: () -> Unit = {},
    vibesIncoming: () -> Unit = {},
    onBlockedPress: () -> Unit = {},
    nowProvider: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    val connected = state as? LinkState.Connected
    val floor = connected?.floor ?: FloorState.Idle

    // Ticks only while talking, to animate the remaining-time ring.
    var nowMs by remember { mutableLongStateOf(nowProvider()) }
    LaunchedEffect(floor is FloorState.Talking) {
        while (floor is FloorState.Talking) {
            nowMs = nowProvider()
            delay(100)
        }
    }
    val maxTalkMs = maxTalkSeconds * 1_000L
    val elapsedMs = (floor as? FloorState.Talking)?.let { (nowMs - it.sinceMs).coerceIn(0, maxTalkMs) } ?: 0L

    val visual = when {
        connected == null -> PttVisual.DISABLED
        floor is FloorState.Requesting -> PttVisual.REQUESTING
        floor is FloorState.Talking -> PttVisual.TALKING
        floor is FloorState.Listening -> PttVisual.LISTENING
        else -> PttVisual.IDLE
    }

    // One buzz per change of who has the floor.
    var previousVisual by remember { mutableStateOf(visual) }
    LaunchedEffect(visual) {
        if (previousVisual == PttVisual.REQUESTING && visual == PttVisual.TALKING) vibesGranted()
        if (previousVisual != PttVisual.LISTENING && visual == PttVisual.LISTENING) vibesIncoming()
        previousVisual = visual
    }

    val graphMode = when {
        !online -> GraphMode.OFF
        netBirdState is NetBirdState.Failed -> GraphMode.FAILED
        connected == null && netBirdState != null && netBirdState !is NetBirdState.Online -> GraphMode.CONNECTING
        connected != null -> when (floor) {
            is FloorState.Talking, is FloorState.Requesting -> GraphMode.TALKING
            is FloorState.Listening -> GraphMode.LISTENING
            else -> GraphMode.CONNECTED
        }
        state is LinkState.Reconnecting -> GraphMode.RECONNECTING
        else -> GraphMode.CONNECTING
    }
    val statusText = linkStatusText(state)
    val networkText = when {
        !online -> stringResource(R.string.net_offline)
        netBirdState is NetBirdState.Online -> stringResource(R.string.net_netbird_online, netBirdState.ip)
        netBirdState == null -> stringResource(R.string.net_direct)
        else -> netBirdText(netBirdState)
    }
    val networkTone = when {
        !online -> MaterialTheme.colorScheme.onSurfaceVariant
        netBirdState == null || netBirdState is NetBirdState.Online -> MaterialTheme.extra.success
        netBirdState is NetBirdState.Connecting -> MaterialTheme.extra.warning
        else -> MaterialTheme.colorScheme.error
    }
    val netBirdLine = netBirdState?.let { netBirdText(it) }
    val graphDescription = if (netBirdLine != null) "$statusText. NetBird: $netBirdLine" else statusText
    val pttDescription = stringResource(
        when (visual) {
            PttVisual.IDLE -> R.string.talk_hold
            PttVisual.REQUESTING -> R.string.talk_requesting
            PttVisual.TALKING -> R.string.talk_talking
            PttVisual.LISTENING -> R.string.talk_listening_short
            PttVisual.DISABLED -> R.string.talk_not_connected
        }
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight

        val lastLatency = latency.lastOrNull { it != null }
        val header: @Composable (Modifier) -> Unit = { m ->
            StatusHeader(
                modifier = m,
                statusText = statusText,
                networkText = networkText,
                networkTone = networkTone,
                contacts = contacts,
                online = online,
                onOnlineChange = onOnlineChange,
                graph = {
                    LinkGraph(
                        mode = graphMode,
                        latencyMs = latency,
                        description = graphDescription,
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    )
                },
                // Always present (with a dash when unknown) so the panel never changes height.
                details = listOf(
                    Detail(
                        stringResource(R.string.talk_detail_latency),
                        if (connected != null && lastLatency != null) "\u2066$lastLatency ms\u2069" else "\u2014",
                        // Under 500 ms is fine for push-to-talk, up to a second is noticeable, beyond that it hurts.
                        when {
                            connected == null || lastLatency == null -> null
                            lastLatency < 500 -> MaterialTheme.extra.success
                            lastLatency <= 1000 -> MaterialTheme.extra.warning
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                ),
                tone = when (graphMode) {
                    GraphMode.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
                    GraphMode.FAILED, GraphMode.RECONNECTING -> MaterialTheme.colorScheme.error
                    GraphMode.CONNECTING -> MaterialTheme.extra.warning
                    else -> MaterialTheme.extra.success
                },
                rttMs = lastLatency,
                security = audioSecurity
            )
        }
        val ptt: @Composable (Dp) -> Unit = { buttonSize ->
            PttButton(
                visual = visual,
                talkProgress = if (maxTalkMs > 0) elapsedMs / maxTalkMs.toFloat() else 0f,
                description = pttDescription,
                size = buttonSize,
                rejectTick = rejectTick,
                onPress = {
                    vibesPress()
                    onPress()
                },
                onRelease = {
                    vibesRelease()
                    onRelease()
                },
                onBlockedPress = onBlockedPress
            )
        }

        if (landscape) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = Spacing.screen, vertical = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xl)
                ) {
                    header(Modifier.fillMaxWidth())
                    AudioOutputToggle(speaker, onSpeaker)
                }
                // Sized from the space it really has, so it can never reach into the panel.
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    ptt(minOf(maxWidth * 0.92f, maxHeight * 0.92f, 320.dp))
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = Spacing.screen, vertical = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                header(Modifier.fillMaxWidth())
                // The button takes what is left under the panel (not a share of the whole screen), so a
                // taller or shorter panel, or a small phone, can never push it into the panel.
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = Spacing.sm), contentAlignment = Alignment.Center) {
                    ptt(minOf(maxWidth * 0.92f, maxHeight * 0.92f, 360.dp))
                }
                AudioOutputToggle(speaker, onSpeaker)
                Spacer(Modifier.height(Spacing.sm))
            }
        }
    }
}

/** One labeled tile in the status card; [color] tints the value (null = normal text color). */
private data class Detail(val label: String, val value: String, val color: Color? = null)

/** Status label with the master switch, the live graph and a few labeled details. */
@Composable
private fun StatusHeader(
    modifier: Modifier,
    statusText: String,
    networkText: String,
    networkTone: Color,
    contacts: ContactPicker,
    online: Boolean,
    onOnlineChange: (Boolean) -> Unit,
    graph: @Composable () -> Unit,
    details: List<Detail>,
    tone: Color,
    rttMs: Long?,
    security: AudioSecurity
) {
    val color by animateColorAsState(tone, label = "statusTone")
    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Row(
                Modifier.fillMaxWidth().toggleable(value = online, role = Role.Switch, onValueChange = onOnlineChange),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Status pill: dot + label.
                Row(
                    Modifier.background(color.copy(alpha = 0.14f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).background(networkTone, CircleShape))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(networkText, style = MaterialTheme.typography.labelLarge, color = networkTone, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                if (security != AudioSecurity.OFF) {
                    val lockColor = if (security == AudioSecurity.MISMATCH) MaterialTheme.colorScheme.error else MaterialTheme.extra.success
                    Icon(
                        if (security == AudioSecurity.MISMATCH) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = stringResource(
                            if (security == AudioSecurity.MISMATCH) R.string.talk_enc_mismatch else R.string.talk_enc_encrypted
                        ),
                        tint = lockColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(Spacing.md))
                }
                SignalBars(rttMs = if (online) rttMs else null, modifier = Modifier.size(width = 34.dp, height = 24.dp))
                Spacer(Modifier.width(Spacing.lg))
                GlowSwitch(checked = online)
            }
            ContactRow(contacts, statusText, color)
            // Fixed-height slot: the warning takes the graph's place, so the panel never grows.
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                if (security == AudioSecurity.MISMATCH) {
                    Row(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f), MaterialTheme.shapes.medium)
                            .padding(horizontal = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.LockOpen, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            stringResource(R.string.talk_enc_mismatch),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                } else {
                    graph()
                }
            }
            if (details.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                details.forEach { (label, value, valueColor) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
                            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(
                            value,
                            style = MaterialTheme.typography.titleSmall,
                            color = valueColor ?: Color.Unspecified,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Speaker or earpiece, as two round icon buttons. */
@Composable
private fun AudioOutputToggle(speaker: Boolean, onSpeaker: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutputOption(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.talk_speaker), speaker) { onSpeaker(true) }
            OutputOption(Icons.Rounded.Hearing, stringResource(R.string.talk_earpiece), !speaker) { onSpeaker(false) }
        }
    }
}

@Composable
private fun OutputOption(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val background by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "outputBg")
    val tint by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurfaceVariant, label = "outputTint")
    Box(
        Modifier
            .size(width = 64.dp, height = 44.dp)
            .clip(CircleShape)
            .background(background)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}


data class ContactItem(val id: String, val name: String, val address: String)

/** The contacts to choose from and what to do with them. */
data class ContactPicker(
    val items: List<ContactItem> = emptyList(),
    val selectedId: String? = null,
    val onSelect: (String) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onRemove: (String) -> Unit = {}
)

/** "Talking to [name] ▾" with the connection status of that contact; opens the contact list. */
@Composable
private fun ContactRow(picker: ContactPicker, statusText: String, statusTone: Color) {
    var open by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<ContactItem?>(null) }
    val selected = picker.items.firstOrNull { it.id == picker.selectedId }

    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(role = Role.DropdownList) { if (picker.items.isEmpty()) picker.onAdd() else open = true }
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (selected == null) Icons.Rounded.PersonAdd else Icons.Rounded.Person,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(Spacing.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.contact_picker_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    selected?.name ?: stringResource(R.string.contact_none),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
            }
            if (selected != null) {
                Box(Modifier.size(8.dp).background(statusTone, CircleShape))
                Spacer(Modifier.width(Spacing.sm))
                Text(statusText, style = MaterialTheme.typography.labelMedium, color = statusTone, maxLines = 1)
                Spacer(Modifier.width(Spacing.xs))
            }
            Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            picker.items.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge)
                            Text(item.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = {
                        if (item.id == picker.selectedId) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        else Spacer(Modifier.size(24.dp))
                    },
                    trailingIcon = {
                        IconButton(onClick = { open = false; confirmRemove = item }) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.contact_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = {
                        open = false
                        picker.onSelect(item.id)
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.contact_add_new)) },
                leadingIcon = { Icon(Icons.Rounded.PersonAdd, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = {
                    open = false
                    picker.onAdd()
                }
            )
        }
    }

    confirmRemove?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(stringResource(R.string.contact_remove_title, item.name)) },
            text = { Text(stringResource(R.string.contact_remove_body)) },
            confirmButton = {
                TextButton(onClick = { picker.onRemove(item.id); confirmRemove = null }) {
                    Text(stringResource(R.string.contact_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.contact_cancel)) } }
        )
    }
}
