package pro.devapp.walkietalkiek.ui.contacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import pro.devapp.walkietalkiek.ui.components.linkStatusText

class ContactsViewModel(private val repository: LinkRepository) : ViewModel() {
    val contacts = repository.contacts
    val selected = repository.peer
    val state = repository.state
    fun select(id: String) = repository.selectContact(id)
    fun remove(id: String) = repository.removeContact(id)
}

@Composable
fun ContactsScreen(onAddContact: () -> Unit, onShowMyCode: () -> Unit, onDiscover: () -> Unit = {}, onOpenTalk: () -> Unit = {}, viewModel: ContactsViewModel = koinViewModel()) {
    val contacts by viewModel.contacts.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val state by viewModel.state.collectAsState()
    ContactsContent(contacts, selected?.id, state, { id -> viewModel.select(id); onOpenTalk() }, viewModel::remove, onAddContact, onShowMyCode, onDiscover)
}

/** Everyone you can talk to. Tap one to talk to them. Stateless for previews and screenshot tests. */
@Composable
fun ContactsContent(
    contacts: List<SavedPeer>,
    selectedId: String?,
    state: LinkState,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
    onMyCode: () -> Unit = {},
    onDiscover: () -> Unit = {}
) {
    var confirmRemove by remember { mutableStateOf<SavedPeer?>(null) }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Column {
                Text(stringResource(R.string.contacts_title), style = MaterialTheme.typography.headlineMedium)
                Text(
                    stringResource(R.string.contacts_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedButton(onClick = onMyCode, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.QrCode2, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.contacts_my_code), maxLines = 1)
                }
                Button(onClick = onAdd, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.PersonAdd, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.contact_add), maxLines = 1)
                }
            }
            androidx.compose.material3.FilledTonalButton(onClick = onDiscover, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Rounded.Radar, null, Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.discover_button), maxLines = 1)
            }
        }

        if (contacts.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(Spacing.xl),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(96.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.PersonAdd, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp)) }
                Spacer(Modifier.height(Spacing.lg))
                Text(stringResource(R.string.contacts_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.contacts_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.screen, end = Spacing.screen, top = Spacing.sm, bottom = Spacing.xl
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                items(contacts, key = { it.id }) { contact ->
                    val isSelected = contact.id == selectedId
                    ContactCardRow(
                        contact = contact,
                        selected = isSelected,
                        statusText = if (isSelected) linkStatusText(state) else null,
                        connected = isSelected && state is LinkState.Connected,
                        onClick = { onSelect(contact.id) },
                        onRemove = { confirmRemove = contact }
                    )
                }
            }
        }
    }

    confirmRemove?.let { contact ->
        val name = contact.name?.takeIf { it.isNotBlank() } ?: contact.host
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(stringResource(R.string.contact_remove_title, name)) },
            text = { Text(stringResource(R.string.contact_remove_body)) },
            confirmButton = {
                TextButton(onClick = { onRemove(contact.id); confirmRemove = null }) {
                    Text(stringResource(R.string.contact_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.contact_cancel)) } }
        )
    }
}

@Composable
private fun ContactCardRow(
    contact: SavedPeer,
    selected: Boolean,
    statusText: String?,
    connected: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val name = contact.name?.takeIf { it.isNotBlank() } ?: contact.host
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            PeerAvatar(name, size = 52, keyHex = contact.keyHex)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                LtrText(contact.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                contact.fingerprint?.let {
                    LtrText(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } ?: Text(
                    stringResource(R.string.contacts_unverified),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.extra.warning
                )
                if (selected && statusText != null) {
                    val tone = if (connected) MaterialTheme.extra.success else MaterialTheme.extra.warning
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Spacing.xs)) {
                        Box(Modifier.size(8.dp).background(tone, CircleShape))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            stringResource(R.string.contacts_talking_to) + " · " + statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = tone,
                            maxLines = 1
                        )
                    }
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.contact_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
