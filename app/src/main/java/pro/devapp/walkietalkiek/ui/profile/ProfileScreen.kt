package pro.devapp.walkietalkiek.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.border
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.LocalAddress
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.ui.components.CopyableValue
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import pro.devapp.walkietalkiek.ui.components.linkStatusText

class ProfileViewModel(private val repository: LinkRepository, private val netBird: NetBirdManager) : ViewModel() {
    val deviceName = repository.deviceName
    val fingerprint: String get() = repository.fingerprint
    val state = repository.state
    val peer = repository.peer
    val talks = repository.history.map { it.size }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val messages = repository.messages.map { it.size }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val viaNetBird get() = netBird.useBuiltIn.value
    val avatarId = repository.myAvatarId
    fun setAvatar(id: Int) = repository.setMyAvatar(id)

    private val _addresses = MutableStateFlow<List<LocalAddress>>(emptyList())
    val addresses = _addresses.asStateFlow()

    init {
        // Addresses change when Wi-Fi or the VPN comes and goes.
        viewModelScope.launch {
            while (true) {
                _addresses.value = if (netBird.useBuiltIn.value) {
                    listOfNotNull(netBird.address()?.let { LocalAddress(it, "NetBird", isOverlay = true) })
                } else {
                    repository.localAddresses()
                }
                delay(3_000)
            }
        }
    }

    fun setDeviceName(name: String) = repository.setDeviceName(name)
}

@Composable
fun ProfileScreen(onShowMyCode: () -> Unit = {}, viewModel: ProfileViewModel = koinViewModel()) {
    val name by viewModel.deviceName.collectAsState()
    val addresses by viewModel.addresses.collectAsState()
    val state by viewModel.state.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val talks by viewModel.talks.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val avatarId by viewModel.avatarId.collectAsState()
    ProfileContent(
        deviceName = name,
        fingerprint = viewModel.fingerprint,
        addresses = addresses,
        state = state,
        peer = peer,
        talks = talks,
        messages = messages,
        viaNetBird = viewModel.viaNetBird,
        onRename = viewModel::setDeviceName,
        onShowMyCode = onShowMyCode,
        avatarId = avatarId,
        onAvatarPick = viewModel::setAvatar
    )
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@Composable
fun ProfileContent(
    deviceName: String,
    fingerprint: String,
    addresses: List<LocalAddress>,
    state: LinkState,
    peer: SavedPeer?,
    talks: Int,
    messages: Int,
    viaNetBird: Boolean,
    onRename: (String) -> Unit,
    onShowMyCode: () -> Unit = {},
    avatarId: Int = 0,
    onAvatarPick: (Int) -> Unit = {}
) {
    var pickAvatar by rememberSaveable { mutableStateOf(false) }
    var editName by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val connected = state is LinkState.Connected
    val statusColor = if (connected) MaterialTheme.extra.success else scheme.onSurfaceVariant

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen)
            .padding(top = Spacing.md, bottom = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Cover with the avatar overlapping its lower edge.
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(scheme.primary, MaterialTheme.extra.brandEnd, scheme.primary.copy(alpha = 0.5f)),
                            start = Offset(0f, 0f),
                            end = Offset(900f, 400f)
                        ),
                        RoundedCornerShape(28.dp)
                    )
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .size(112.dp)
                    .shadow(18.dp, CircleShape, ambientColor = scheme.primary, spotColor = scheme.primary)
                    .background(scheme.background, CircleShape)
                    .padding(5.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.avatar_change)) { pickAvatar = true },
                contentAlignment = Alignment.Center
            ) {
                PeerAvatar(deviceName, size = 102, keyHex = pro.devapp.walkietalkiek.ui.components.ME_KEY)
                // Pencil badge: says "tap to change".
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(32.dp)
                        .background(scheme.primary, CircleShape)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.Edit, null, tint = Color.White) }
            }
        }

        Spacer(Modifier.height(Spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(48.dp)) // balances the edit button so the name stays centered
            Text(
                deviceName,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            IconButton(onClick = { editName = true }) {
                Icon(Icons.Outlined.Edit, stringResource(R.string.settings_device_name), tint = scheme.onSurfaceVariant)
            }
        }
        // Status chip.
        Row(
            Modifier.background(statusColor.copy(alpha = 0.14f), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).background(statusColor, CircleShape))
            Spacer(Modifier.width(Spacing.sm))
            Text(linkStatusText(state), style = MaterialTheme.typography.labelLarge, color = statusColor, maxLines = 1)
        }

        Spacer(Modifier.height(Spacing.xl))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Stat(talks.toString(), stringResource(R.string.profile_stat_talks), Modifier.weight(1f))
            Stat(messages.toString(), stringResource(R.string.profile_stat_messages), Modifier.weight(1f))
            Stat(
                stringResource(if (viaNetBird) R.string.talk_network_netbird else R.string.talk_network_direct),
                stringResource(R.string.profile_network),
                Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(scheme.primary.copy(alpha = 0.14f))
                .clickable(role = Role.Button, onClick = onShowMyCode)
                .padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.QrCode2, null, tint = scheme.primary, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.profile_my_code), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.profile_my_code_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(Spacing.xl))
        Section(stringResource(R.string.profile_section_device)) {
            CopyableValue(stringResource(R.string.pair_fingerprint), fingerprint)
            if (addresses.isEmpty()) {
                Text(
                    stringResource(R.string.pair_no_addresses),
                    modifier = Modifier.padding(vertical = Spacing.md),
                    color = scheme.error
                )
            } else {
                addresses.forEach { address ->
                    CopyableValue(
                        label = stringResource(R.string.profile_ip),
                        value = address.address,
                        badge = if (address.isOverlay) "NetBird" else address.interfaceName
                    )
                }
            }
        }

        if (peer != null) {
            Spacer(Modifier.height(Spacing.lg))
            Section(stringResource(R.string.profile_section_paired)) {
                Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    PeerAvatar(peer.name ?: peer.host, size = 44, keyHex = peer.keyHex)
                    Spacer(Modifier.width(Spacing.md))
                    Column {
                        Text(peer.name ?: peer.host, style = MaterialTheme.typography.titleMedium)
                        LtrText("${peer.host}:${peer.port}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                peer.fingerprint?.let { CopyableValue(stringResource(R.string.pair_fingerprint), it) }
            }
        }
    }

    if (pickAvatar) {
        AvatarPickerDialog(
            selected = avatarId,
            onPick = {
                onAvatarPick(it)
                pickAvatar = false
            },
            onDismiss = { pickAvatar = false }
        )
    }

    if (editName) {
        var draft by rememberSaveable { mutableStateOf(deviceName) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text(stringResource(R.string.settings_device_name)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(40) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(draft)
                    editName = false
                }) { Text(stringResource(R.string.settings_save)) }
            },
            dismissButton = { TextButton(onClick = { editName = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    ) {
        Column(Modifier.padding(vertical = Spacing.md), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            title,
            modifier = Modifier.padding(start = Spacing.sm),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
        ) {
            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) { content() }
        }
    }
}

/** The built-in avatars in a grid; tap one to use it. Contacts see the same picture on their phone. */
@Composable
private fun AvatarPickerDialog(selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.avatar_choose)) },
        text = {
            pro.devapp.walkietalkiek.ui.components.AvatarGrid(selected, onPick)
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
