package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.settings.AppSettings
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.engine.LinkStats
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.ui.components.AppCard
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import pro.devapp.walkietalkiek.ui.components.SignalBars
import pro.devapp.walkietalkiek.ui.components.StatusPill

class TalkViewModel(
    private val repository: LinkRepository,
    settings: AppSettingsRepository
) : ViewModel() {
    val state = repository.state
    val peer = repository.peer
    val online = repository.online
    val speaker = repository.speakerEnabled
    val settings = settings.settings

    val stats = flow {
        while (true) {
            emit(repository.stats())
            delay(1_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LinkStats())

    fun press() = repository.pressTalk()
    fun release() = repository.releaseTalk()
    fun setSpeaker(enabled: Boolean) = repository.setSpeakerEnabled(enabled)
}

@Composable
fun TalkScreen(onGoOnline: () -> Unit, viewModel: TalkViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val online by viewModel.online.collectAsState()
    val speaker by viewModel.speaker.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val stats by viewModel.stats.collectAsState()
    TalkContent(
        state = state,
        peer = peer,
        online = online,
        speaker = speaker,
        settings = settings,
        stats = stats,
        onGoOnline = onGoOnline,
        onPress = viewModel::press,
        onRelease = viewModel::release,
        onSpeaker = viewModel::setSpeaker
    )
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@Composable
fun TalkContent(
    state: LinkState,
    peer: SavedPeer?,
    online: Boolean,
    speaker: Boolean,
    settings: AppSettings,
    stats: LinkStats,
    onGoOnline: () -> Unit,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onSpeaker: (Boolean) -> Unit,
    nowProvider: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    val connected = state as? LinkState.Connected
    val peerName = connected?.peer?.displayName ?: peer?.name ?: peer?.host.orEmpty()
    val floor = connected?.floor ?: FloorState.Idle

    // Ticks only while talking, to animate the remaining-time ring.
    var nowMs by remember { mutableLongStateOf(nowProvider()) }
    LaunchedEffect(floor is FloorState.Talking) {
        while (floor is FloorState.Talking) {
            nowMs = nowProvider()
            delay(100)
        }
    }
    val maxTalkMs = settings.talkDurationSeconds * 1_000L
    val elapsedMs = (floor as? FloorState.Talking)?.let { (nowMs - it.sinceMs).coerceIn(0, maxTalkMs) } ?: 0L

    val visual = when {
        connected == null -> PttVisual.DISABLED
        floor is FloorState.Requesting -> PttVisual.REQUESTING
        floor is FloorState.Talking -> PttVisual.TALKING
        floor is FloorState.Listening -> PttVisual.LISTENING
        else -> PttVisual.IDLE
    }
    val title = when (visual) {
        PttVisual.IDLE -> stringResource(R.string.talk_hold)
        PttVisual.REQUESTING -> stringResource(R.string.talk_requesting)
        PttVisual.TALKING -> stringResource(R.string.talk_talking)
        PttVisual.LISTENING -> stringResource(R.string.talk_listening, peerName)
        PttVisual.DISABLED -> stringResource(R.string.talk_not_connected)
    }
    val hint = when (visual) {
        PttVisual.IDLE -> stringResource(R.string.talk_hint_idle)
        PttVisual.TALKING -> stringResource(R.string.talk_remaining, ((maxTalkMs - elapsedMs + 999) / 1000).toInt())
        PttVisual.DISABLED -> if (online) stringResource(R.string.talk_hint_waiting) else stringResource(R.string.talk_hint_offline)
        else -> ""
    }
    val titleColor = when (visual) {
        PttVisual.TALKING -> MaterialTheme.extra.talking
        PttVisual.LISTENING -> MaterialTheme.extra.listening
        else -> MaterialTheme.colorScheme.onSurface
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val buttonSize = if (landscape) minOf(maxHeight * 0.9f, maxWidth * 0.42f, 320.dp)
        else minOf(maxWidth * 0.86f, maxHeight * 0.5f, 340.dp)

        @Composable
        fun PeerPanel(modifier: Modifier) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                PeerCard(peerName = peerName, fingerprint = peer?.fingerprint, state = state, rtt = connected?.rttMs)
                if (!online) OfflineBanner(onGoOnline)
                Spacer(Modifier.weight(1f, fill = landscape))
                AudioRoute(speaker, onSpeaker)
                Details(stats, connected?.rttMs)
            }
        }

        @Composable
        fun PttArea(modifier: Modifier) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                PttButton(
                    visual = visual,
                    talkProgress = if (maxTalkMs > 0) elapsedMs / maxTalkMs.toFloat() else 0f,
                    description = title,
                    size = buttonSize,
                    onPress = onPress,
                    onRelease = onRelease
                )
                Spacer(Modifier.height(Spacing.lg))
                AnimatedContent(
                    targetState = title,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "pttTitle"
                ) { text ->
                    Text(text, style = MaterialTheme.typography.titleLarge, color = titleColor, textAlign = TextAlign.Center)
                }
                Text(
                    hint.ifEmpty { " " },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        if (landscape) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = Spacing.screen, vertical = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xl)
            ) {
                PeerPanel(Modifier.weight(1f).fillMaxSize())
                PttArea(Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = Spacing.screen, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                PeerCard(peerName = peerName, fingerprint = peer?.fingerprint, state = state, rtt = connected?.rttMs)
                if (!online) OfflineBanner(onGoOnline)
                PttArea(Modifier.weight(1f).fillMaxWidth())
                AudioRoute(speaker, onSpeaker)
                Details(stats, connected?.rttMs)
            }
        }
    }
}

@Composable
private fun PeerCard(peerName: String, fingerprint: String?, state: LinkState, rtt: Long?) {
    AppCard {
        Row(
            Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(peerName)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(peerName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (fingerprint != null) {
                    LtrText(
                        fingerprint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(state)
                if (state is LinkState.Connected) SignalBars(rtt)
            }
        }
    }
}

@Composable
private fun OfflineBanner(onGoOnline: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.extra.warning.copy(alpha = 0.14f)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.talk_offline_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.extra.warning
            )
            Button(onClick = onGoOnline) { Text(stringResource(R.string.action_go_online)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioRoute(speaker: Boolean, onSpeaker: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = speaker,
            onClick = { onSpeaker(true) },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
            icon = { Icon(Icons.Rounded.VolumeUp, null, Modifier.height(18.dp)) }
        ) { Text(stringResource(R.string.talk_speaker)) }
        SegmentedButton(
            selected = !speaker,
            onClick = { onSpeaker(false) },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            icon = { Icon(Icons.Rounded.Hearing, null, Modifier.height(18.dp)) }
        ) { Text(stringResource(R.string.talk_earpiece)) }
    }
}

@Composable
private fun Details(stats: LinkStats, rtt: Long?) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = { open = !open }) {
            Text(stringResource(R.string.talk_details), style = MaterialTheme.typography.labelLarge)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        AnimatedVisibility(open) {
            AppCard {
                Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailRow(stringResource(R.string.detail_latency), rtt?.let { "$it ms" } ?: "–")
                    DetailRow(stringResource(R.string.detail_sent), stats.sentAudioPackets.toString())
                    DetailRow(stringResource(R.string.detail_received), stats.receivedAudioPackets.toString())
                    DetailRow(stringResource(R.string.detail_dropped), stats.droppedAudioFrames.toString())
                    DetailRow(stringResource(R.string.detail_buffer), "${stats.jitterTargetFrames * 20} ms")
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LtrText(value, style = MaterialTheme.typography.bodyMedium, mono = false)
    }
}
