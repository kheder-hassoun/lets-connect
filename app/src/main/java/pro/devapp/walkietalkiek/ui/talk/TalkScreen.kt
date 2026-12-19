package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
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
import androidx.compose.material.icons.rounded.NoEncryption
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
import androidx.compose.foundation.border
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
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
    val usingDefaultKey get() = repository.usingDefaultAudioKey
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

    fun call() = repository.call()
    fun cancelCall() = repository.cancelCall()
    fun endSession() = repository.endSession()
    fun acceptCall() = repository.acceptCall()
    fun declineCall() = repository.declineCall()

    fun press() = repository.pressTalk()
    fun release() = repository.releaseTalk()
    fun setSpeaker(enabled: Boolean) = repository.setSpeakerEnabled(enabled)
}

@Composable
fun TalkScreen(onOnlineChange: (Boolean) -> Unit, onAddContact: () -> Unit, onOpenSettings: () -> Unit = {}, viewModel: TalkViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val online by viewModel.online.collectAsState()
    val speaker by viewModel.speaker.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val latency by viewModel.latency.collectAsState()
    val netBirdState by viewModel.netBirdState.collectAsState()
    val audioSecurity by viewModel.audioSecurity.collectAsState()
    val usingDefaultKey by viewModel.usingDefaultKey.collectAsState()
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
        onOpenSettings = onOpenSettings,
        usingDefaultKey = usingDefaultKey,
        onCall = viewModel::call,
        onCancelCall = viewModel::cancelCall,
        onEndSession = viewModel::endSession,
        onAcceptCall = viewModel::acceptCall,
        onDeclineCall = viewModel::declineCall,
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
    onOpenSettings: () -> Unit = {},
    usingDefaultKey: Boolean = false,
    onCall: () -> Unit = {},
    onCancelCall: () -> Unit = {},
    onEndSession: () -> Unit = {},
    onAcceptCall: () -> Unit = {},
    onDeclineCall: () -> Unit = {},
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
        connected == null && state is LinkState.Waiting && netBirdState is NetBirdState.Online -> GraphMode.OFF
        connected == null && netBirdState != null && netBirdState !is NetBirdState.Online -> GraphMode.CONNECTING
        connected != null -> when (floor) {
            is FloorState.Talking, is FloorState.Requesting -> GraphMode.TALKING
            is FloorState.Listening -> GraphMode.LISTENING
            else -> GraphMode.CONNECTED
        }
        state is LinkState.Reconnecting -> GraphMode.RECONNECTING
        state is LinkState.Waiting -> GraphMode.OFF // ready, nobody asked yet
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
        val linkTone = when (graphMode) {
            GraphMode.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
            GraphMode.FAILED, GraphMode.RECONNECTING -> MaterialTheme.colorScheme.error
            GraphMode.CONNECTING -> MaterialTheme.extra.warning
            else -> MaterialTheme.extra.success
        }
        // The other device: its picture and name, under the status panel and above the talk button.
        val idle = online && contacts.selectedId != null &&
            (state is LinkState.Waiting || state is LinkState.Reconnecting)
        val engaged = state is LinkState.Calling || state is LinkState.Ringing || state is LinkState.Connected ||
            state is LinkState.Connecting
        val contactCard: @Composable (Modifier) -> Unit = { m ->
            ContactRow(contacts, statusText, linkTone, m, onCall = if (idle) onCall else null, locked = engaged)
        }
        // Under the talk button: how the output is routed and where the session stands.
        val controls: @Composable (Modifier) -> Unit = { m ->
            SessionControls(
                state = state,
                online = online,
                name = contacts.items.firstOrNull { it.id == contacts.selectedId }?.name.orEmpty(),
                speaker = speaker,
                onSpeaker = onSpeaker,
                onCancel = onCancelCall, onEnd = onEndSession,
                onAccept = onAcceptCall, onDecline = onDeclineCall,
                modifier = m
            )
        }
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
                tone = linkTone,
                // The median of the last few pings, so one slow reply does not drop the bars.
                rttMs = latency.filterNotNull().takeLast(5).sorted().let { if (it.isEmpty()) null else it[it.size / 2] },
                security = audioSecurity,
                onOpenSettings = onOpenSettings,
                usingDefaultKey = usingDefaultKey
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
                    contactCard(Modifier.fillMaxWidth())
                    controls(Modifier.fillMaxWidth())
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
                Spacer(Modifier.height(Spacing.sm))
                contactCard(Modifier.fillMaxWidth())
                // The button takes what is left under the panel (not a share of the whole screen), so a
                // taller or shorter panel, or a small phone, can never push it into the panel.
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = Spacing.sm), contentAlignment = Alignment.Center) {
                    ptt(minOf(maxWidth * 0.92f, maxHeight * 0.92f, 360.dp))
                }
                controls(Modifier.fillMaxWidth())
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
    security: AudioSecurity,
    onOpenSettings: () -> Unit = {},
    usingDefaultKey: Boolean = false
) {
    var showLockInfo by rememberSaveable { mutableStateOf(false) }
    if (showLockInfo) {
        AudioLockDialog(
            security = security,
            usingDefaultKey = usingDefaultKey,
            onOpenSettings = { showLockInfo = false; onOpenSettings() },
            onDismiss = { showLockInfo = false }
        )
    }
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
                val broken = security != AudioSecurity.ON
                Icon(
                    when (security) {
                        AudioSecurity.ON -> Icons.Rounded.Lock
                        AudioSecurity.MISMATCH -> Icons.Rounded.LockOpen
                        AudioSecurity.OFF -> Icons.Rounded.NoEncryption
                    },
                    contentDescription = stringResource(
                        when (security) {
                            AudioSecurity.ON -> R.string.talk_enc_encrypted
                            AudioSecurity.MISMATCH -> R.string.talk_enc_mismatch
                            AudioSecurity.OFF -> R.string.talk_enc_off
                        }
                    ),
                    tint = if (broken) MaterialTheme.colorScheme.error else MaterialTheme.extra.success,
                    modifier = Modifier
                        .clickable(role = Role.Button) { showLockInfo = true }
                        .padding(8.dp)
                        .size(22.dp)
                )
                Spacer(Modifier.width(Spacing.md))
                SignalBars(rttMs = if (online) rttMs else null, modifier = Modifier.size(width = 34.dp, height = 24.dp))
                Spacer(Modifier.width(Spacing.lg))
                GlowSwitch(checked = online)
            }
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
    Surface(modifier = modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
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

/** Speaker / earpiece plus the session buttons that fit where the session stands, grouped under the talk button. */
@Composable
private fun SessionControls(
    state: LinkState,
    online: Boolean,
    name: String,
    speaker: Boolean,
    onSpeaker: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onEnd: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val active = online && (state is LinkState.Ringing || state is LinkState.Calling ||
        state is LinkState.Connecting || state is LinkState.Connected)
    val accent = when (state) {
        is LinkState.Connected -> MaterialTheme.extra.success
        is LinkState.Ringing, is LinkState.Calling, is LinkState.Connecting -> MaterialTheme.extra.warning
        else -> scheme.outline
    }
    val border by animateColorAsState(if (active) accent.copy(alpha = 0.7f) else scheme.outlineVariant, label = "controlsBorder")
    // One panel: sound routing on one side, the session buttons on the other.
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, border),
        tonalElevation = 2.dp
    ) {
        // Every control is the same tile: a round button with a caption. Only the icon and the selection differ.
        Row(
            Modifier.fillMaxWidth().padding(vertical = Spacing.sm, horizontal = Spacing.xs).animateContentSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            ControlTile(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.talk_speaker), speaker) { onSpeaker(true) }
            ControlTile(Icons.Rounded.Hearing, stringResource(R.string.talk_earpiece), !speaker) { onSpeaker(false) }
            if (online) when (state) {
                is LinkState.Ringing -> {
                    ControlTile(Icons.Rounded.Close, stringResource(R.string.ring_decline), false, scheme.error, onClick = onDecline)
                    ControlTile(Icons.Rounded.Check, stringResource(R.string.ring_accept), false, MaterialTheme.extra.success, onClick = onAccept)
                }
                is LinkState.Calling, is LinkState.Connecting ->
                    ControlTile(Icons.Rounded.Close, stringResource(R.string.session_cancel), false, MaterialTheme.extra.warning, onClick = onCancel)
                is LinkState.Connected ->
                    ControlTile(Icons.Rounded.CallEnd, stringResource(R.string.session_end), false, scheme.error, onClick = onEnd)
                else -> Unit
            }
        }
    }
}

@Composable
private fun ControlTile(icon: ImageVector, label: String, selected: Boolean, iconColor: Color? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val background by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHighest, label = "tileBg")
    val tint by animateColorAsState(if (selected) scheme.onPrimary else iconColor ?: scheme.onSurfaceVariant, label = "tileTint")
    Column(
        Modifier
            .widthIn(min = 64.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The other device as its own card: avatar, name, connection status. Tap it to switch or add a contact. */
@Composable
private fun ContactRow(
    picker: ContactPicker,
    statusText: String,
    statusTone: Color,
    modifier: Modifier = Modifier,
    /** Shown as a round dial button on the card when a session can be requested. */
    onCall: (() -> Unit)? = null,
    /** A request or session is open: the contact cannot be switched until it ends. */
    locked: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val selected = picker.items.firstOrNull { it.id == picker.selectedId }

    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), MaterialTheme.shapes.extraLarge)
                .clickable(enabled = !locked, role = Role.DropdownList) { if (picker.items.isEmpty()) picker.onAdd() else open = true }
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected == null) {
                Box(
                    Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.PersonAdd, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp)) }
            } else {
                // A contact's id is its identity key (hex) once known, which also decides its avatar.
                val key = selected.id.takeIf { it.length == 64 && it.all { c -> c.isDigit() || c in 'a'..'f' } }
                Box(Modifier.border(2.dp, statusTone, CircleShape).padding(3.dp)) {
                    PeerAvatar(selected.name, size = 42, keyHex = key)
                }
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.contact_picker_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    selected?.name ?: stringResource(R.string.contact_none),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                if (selected != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(statusTone, CircleShape))
                        Spacer(Modifier.width(Spacing.xs))
                        Text(statusText, style = MaterialTheme.typography.labelMedium, color = statusTone, maxLines = 1)
                    }
                }
            }
            if (onCall != null) {
                Spacer(Modifier.width(Spacing.sm))
                IconButton(onClick = onCall) {
                    Icon(Icons.Rounded.Call, stringResource(R.string.session_request), tint = MaterialTheme.extra.success, modifier = Modifier.size(28.dp))
                }
            } else if (!locked) {
                Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (open) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { open = false }) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp) {
                Column(
                    Modifier.padding(vertical = Spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.contact_picker_label), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(Spacing.md))
                    Column(
                        Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        picker.items.forEach { item ->
                            val isSelected = item.id == picker.selectedId
                            val key = item.id.takeIf { it.length == 64 && it.all { c -> c.isDigit() || c in 'a'..'f' } }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.large)
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { open = false; picker.onSelect(item.id) }
                                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PeerAvatar(item.name, size = 44, keyHex = key)
                                Spacer(Modifier.width(Spacing.md))
                                Text(
                                    item.name,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (isSelected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    TextButton(onClick = { open = false; picker.onAdd() }) {
                        Icon(Icons.Rounded.PersonAdd, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(R.string.contact_add_new))
                    }
                }
            }
        }
    }
}
