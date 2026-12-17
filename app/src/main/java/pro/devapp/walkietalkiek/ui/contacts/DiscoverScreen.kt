package pro.devapp.walkietalkiek.ui.contacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.engine.DiscoveredPeer
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.ui.components.AvatarArt
import pro.devapp.walkietalkiek.ui.components.LtrText

sealed interface DiscoverUi {
    /** Discovery needs the built-in NetBird connection to be on and online. */
    data object Unavailable : DiscoverUi
    data object Scanning : DiscoverUi
    data class Done(val found: List<DiscoveredPeer>) : DiscoverUi
}

class DiscoverViewModel(
    private val repository: LinkRepository,
    private val netBird: NetBirdManager
) : ViewModel() {
    private val _ui = MutableStateFlow<DiscoverUi>(DiscoverUi.Scanning)
    val ui: StateFlow<DiscoverUi> = _ui.asStateFlow()

    /** Contacts that exist now, so a row flips to "Added" as soon as it is added. */
    val contactKeys = repository.contacts
    private var job: Job? = null

    fun scan() {
        job?.cancel()
        job = viewModelScope.launch {
            val online = netBird.state.value is NetBirdState.Online && netBird.useBuiltIn.value
            if (!online || repository.state.value is LinkState.Stopped) {
                _ui.value = DiscoverUi.Unavailable
                return@launch
            }
            _ui.value = DiscoverUi.Scanning
            val hosts = netBird.peerAddresses()
            _ui.value = DiscoverUi.Done(if (hosts.isEmpty()) emptyList() else repository.discover(hosts))
        }
    }

    fun add(peer: DiscoveredPeer) = repository.addDiscovered(peer)
}

/** Finds friends on the same NetBird network. Starts scanning when opened. */
@Composable
fun DiscoverScreen(onDone: () -> Unit, viewModel: DiscoverViewModel = koinViewModel()) {
    val ui by viewModel.ui.collectAsState()
    val contacts by viewModel.contactKeys.collectAsState()
    LaunchedEffect(Unit) { viewModel.scan() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.md)) {
            Text(stringResource(R.string.discover_title), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.discover_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        when (val state = ui) {
            DiscoverUi.Scanning -> Centered {
                CircularProgressIndicator()
                Spacer(Modifier.height(Spacing.lg))
                Text(stringResource(R.string.discover_scanning), style = MaterialTheme.typography.titleMedium)
            }
            DiscoverUi.Unavailable -> Centered {
                Text(stringResource(R.string.discover_unavailable_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.discover_unavailable_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            is DiscoverUi.Done -> {
                val added = contacts.mapNotNull { it.keyHex }.toSet()
                val rows = state.found
                if (rows.isEmpty()) {
                    Centered {
                        Text(stringResource(R.string.discover_none_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            stringResource(R.string.discover_none_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(Spacing.lg))
                        OutlinedButton(onClick = viewModel::scan) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text(stringResource(R.string.discover_again))
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.sm, bottom = Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md)
                    ) {
                        items(rows, key = { it.keyHex }) { peer ->
                            FoundRow(peer, added = peer.keyHex in added, onAdd = { viewModel.add(peer) })
                        }
                    }
                    OutlinedButton(
                        onClick = viewModel::scan,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(R.string.discover_again))
                    }
                    Spacer(Modifier.height(Spacing.md))
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) { content() }
}

@Composable
private fun FoundRow(peer: DiscoveredPeer, added: Boolean, onAdd: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            AvatarArt(
                peer.avatarId.takeIf { pro.devapp.walkietalkiek.protocol.Avatars.isValid(it) }
                    ?: pro.devapp.walkietalkiek.protocol.Avatars.forKey(peer.keyHex),
                52.dp,
                Modifier.clip(CircleShape)
            )
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(peer.name.ifBlank { peer.host }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                LtrText(peer.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LtrText(peer.fingerprint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (added) {
                Icon(Icons.Rounded.Check, stringResource(R.string.discover_added), tint = MaterialTheme.colorScheme.primary)
            } else {
                Button(onClick = onAdd) { Text(stringResource(R.string.contact_add)) }
            }
        }
    }
}
