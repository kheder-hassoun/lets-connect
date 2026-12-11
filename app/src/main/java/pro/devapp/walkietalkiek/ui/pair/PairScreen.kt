package pro.devapp.walkietalkiek.ui.pair

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.components.BrandMark
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.LocalAddress
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.ui.netBirdText
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import pro.devapp.walkietalkiek.ui.components.AppCard
import pro.devapp.walkietalkiek.ui.components.ConnectionSwitch
import pro.devapp.walkietalkiek.ui.components.CopyableValue
import pro.devapp.walkietalkiek.ui.components.RowDivider
import pro.devapp.walkietalkiek.ui.components.SectionTitle

class PairViewModel(
    private val repository: LinkRepository,
    private val netBird: NetBirdManager
) : ViewModel() {
    /** Non-null only while the built-in NetBird carries the link. */
    val netBirdState = combine(netBird.useBuiltIn, netBird.state) { use, state -> if (use) state else null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state = repository.state
    val online = repository.enabled
    val peer = repository.peer
    val pairingMode = repository.pairingMode
    val deviceName = repository.deviceName
    val fingerprint: String get() = repository.fingerprint

    private val _addresses = MutableStateFlow<List<LocalAddress>>(emptyList())
    val addresses = _addresses.asStateFlow()

    init {
        // Addresses change when Wi-Fi or the VPN comes and goes.
        viewModelScope.launch {
            while (true) {
                _addresses.value = if (netBird.useBuiltIn.value) {
                    // Inside the built-in tunnel only the NetBird address is reachable.
                    listOfNotNull(netBird.address()?.let { LocalAddress(it, "NetBird", isOverlay = true) })
                } else {
                    repository.localAddresses()
                }
                delay(3_000)
            }
        }
    }

    fun connect(host: String, port: Int) = repository.connectTo(host, port)
    fun cancel() = repository.forgetPeer()
    fun setPairingMode(enabled: Boolean) = repository.setPairingMode(enabled)
}

@Composable
fun PairScreen(onOnlineChange: (Boolean) -> Unit, viewModel: PairViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val online by viewModel.online.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val pairingMode by viewModel.pairingMode.collectAsState()
    val deviceName by viewModel.deviceName.collectAsState()
    val addresses by viewModel.addresses.collectAsState()
    val netBirdState by viewModel.netBirdState.collectAsState()
    PairContent(
        state = state,
        online = online,
        peer = peer,
        pairingMode = pairingMode,
        deviceName = deviceName,
        fingerprint = viewModel.fingerprint,
        addresses = addresses,
        netBirdState = netBirdState,
        onOnlineChange = onOnlineChange,
        onConnect = viewModel::connect,
        onCancel = viewModel::cancel,
        onPairingMode = viewModel::setPairingMode
    )
}

private val HOST_PATTERN = Regex("^[A-Za-z0-9]([A-Za-z0-9.:-]*[A-Za-z0-9])?$")

/** Stateless so it can be rendered in previews and screenshot tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairContent(
    state: LinkState,
    online: Boolean,
    peer: SavedPeer?,
    pairingMode: Boolean,
    deviceName: String,
    fingerprint: String,
    addresses: List<LocalAddress>,
    netBirdState: NetBirdState? = null,
    onOnlineChange: (Boolean) -> Unit,
    onConnect: (String, Int) -> Unit,
    onCancel: () -> Unit,
    onPairingMode: (Boolean) -> Unit,
    initialHost: String = ""
) {
    var host by rememberSaveable { mutableStateOf(initialHost) }
    var port by rememberSaveable { mutableStateOf(ProtocolInfo.DEFAULT_PORT.toString()) }
    var hostError by rememberSaveable { mutableStateOf(false) }
    var portError by rememberSaveable { mutableStateOf(false) }
    var waitMode by rememberSaveable { mutableStateOf(pairingMode) }
    val dialing = peer != null && peer.keyHex == null

    fun submit() {
        val portValue = port.toIntOrNull()
        hostError = !HOST_PATTERN.matches(host.trim())
        portError = portValue == null || portValue !in 1..65535
        if (!hostError && !portError) onConnect(host.trim(), portValue!!)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        // Hero
        Column(Modifier.fillMaxWidth().padding(top = Spacing.md), horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark(72.dp)
            Spacer(Modifier.size(Spacing.lg))
            Text(stringResource(R.string.pair_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.size(Spacing.sm))
            Text(
                stringResource(R.string.pair_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        ConnectionSwitch(enabled = online, onChange = onOnlineChange, detail = netBirdState?.let { netBirdText(it) })

        // This device
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SectionTitle(stringResource(R.string.pair_this_device))
            AppCard {
                Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Spacing.md))
                        Text(deviceName, style = MaterialTheme.typography.titleMedium)
                    }
                    CopyableValue(stringResource(R.string.pair_fingerprint), fingerprint)
                }
                RowDivider(start = 0)
                Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.pair_addresses),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (addresses.isEmpty()) {
                        Text(stringResource(R.string.pair_no_addresses), color = MaterialTheme.colorScheme.error)
                    }
                    addresses.forEach { address ->
                        CopyableValue(
                            label = address.interfaceName,
                            value = address.address,
                            badge = if (address.isOverlay) stringResource(R.string.pair_overlay_badge) else null
                        )
                    }
                }
            }
        }

        // How to pair
        if (dialing) {
            AppCard {
                Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    DialProgress(state, "${peer?.host}:${peer?.port}")
                    OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !waitMode,
                    onClick = { waitMode = false; onPairingMode(false) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Outlined.Dns, null, Modifier.size(18.dp)) }
                ) { Text(stringResource(R.string.pair_mode_connect)) }
                SegmentedButton(
                    selected = waitMode,
                    onClick = { waitMode = true; onPairingMode(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.Podcasts, null, Modifier.size(18.dp)) }
                ) { Text(stringResource(R.string.pair_mode_wait)) }
            }
            AppCard {
                Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    if (!waitMode) {
                        Text(
                            stringResource(R.string.pair_connect_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it; hostError = false },
                                label = { Text(stringResource(R.string.pair_host_label)) },
                                isError = hostError,
                                supportingText = if (hostError) {
                                    { Text(stringResource(R.string.pair_host_invalid)) }
                                } else null,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { submit() }),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it.filter(Char::isDigit).take(5); portError = false },
                                label = { Text(stringResource(R.string.pair_port_label)) },
                                isError = portError,
                                supportingText = if (portError) {
                                    { Text(stringResource(R.string.pair_port_invalid)) }
                                } else null,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { submit() }),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.width(112.dp)
                            )
                        }
                        Button(
                            onClick = ::submit,
                            enabled = online && host.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) { Text(stringResource(R.string.pair_connect_button)) }
                    } else {
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            Radar(active = online)
                            Text(
                                stringResource(R.string.pair_waiting),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                stringResource(R.string.pair_accept_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(Spacing.md))
    }
}

@Composable
private fun DialProgress(state: LinkState, target: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Only spin while something is actually being attempted.
        if (state != LinkState.Stopped) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(Spacing.md))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when (state) {
                LinkState.Stopped -> Text(
                    stringResource(R.string.pair_stopped, target),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is LinkState.Reconnecting -> {
                    Text(stringResource(R.string.pair_retrying, target, ((state.retryInMs + 999) / 1000).toInt()))
                    state.lastError?.let {
                        Text(
                            stringResource(R.string.pair_last_error, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> Text(stringResource(R.string.pair_connecting, target))
            }
        }
    }
}

/** Expanding rings: "listening for a device". */
@Composable
private fun Radar(active: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "radar")
    val t by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "radarT")
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (active) {
                repeat(3) { i ->
                    val p = (t + i / 3f) % 1f
                    drawCircle(color.copy(alpha = (1f - p) * 0.30f), size.minDimension / 2f * (0.35f + 0.65f * p))
                }
            }
            drawCircle(color.copy(alpha = 0.14f), size.minDimension * 0.21f)
        }
        Icon(Icons.Rounded.Wifi, null, tint = color, modifier = Modifier.size(28.dp).alpha(if (active) 1f else 0.4f))
    }
}
