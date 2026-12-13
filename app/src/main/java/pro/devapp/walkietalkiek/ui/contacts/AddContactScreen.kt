package pro.devapp.walkietalkiek.ui.contacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.protocol.ContactCard
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import pro.devapp.walkietalkiek.ui.components.LtrText

class AddContactViewModel(
    private val repository: LinkRepository,
    private val netBird: NetBirdManager
) : ViewModel() {
    val contacts = repository.contacts

    /** This phone's reachable address (NetBird address when the built-in client is used). */
    private val _address = MutableStateFlow<String?>(null)
    val address = _address.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                _address.value = if (netBird.useBuiltIn.value) {
                    netBird.address()
                } else {
                    val all = repository.localAddresses()
                    (all.firstOrNull { it.isOverlay } ?: all.firstOrNull())?.address
                }
                delay(2_000)
            }
        }
    }

    fun myCard(host: String): ContactCard = repository.myCard(host)
    fun add(card: ContactCard) = repository.addContact(card)
    fun addManual(host: String, port: Int, name: String) = repository.addManualContact(host, port, name)

    /** "Waiting for them" mode: a device that connects to us while the code is shown is added. */
    fun setPairingMode(enabled: Boolean) = repository.setPairingMode(enabled)
}

private enum class Mode { SCAN, MY_CODE, ADDRESS }

private val HOST_PATTERN = Regex("^[A-Za-z0-9]([A-Za-z0-9.:-]*[A-Za-z0-9])?$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddContactScreen(onDone: () -> Unit, viewModel: AddContactViewModel = koinViewModel()) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsState()
    val address by viewModel.address.collectAsState()
    var mode by rememberSaveable { mutableStateOf(Mode.SCAN) }
    var scanned by remember { mutableStateOf<ContactCard?>(null) }
    var scanError by remember { mutableStateOf(false) }
    val initialIds = remember { contacts.map { it.id }.toSet() }

    // A contact appeared (we added it, or the other phone scanned our code): done.
    LaunchedEffect(contacts) {
        if (contacts.any { it.id !in initialIds }) onDone()
    }
    // Only while our code is on screen do we let a not-yet-known device in.
    DisposableEffect(mode) {
        viewModel.setPairingMode(mode == Mode.MY_CODE)
        onDispose { viewModel.setPairingMode(false) }
    }

    fun handle(text: String?) {
        val card = text?.let(ContactCard::parse)
        if (card == null) {
            scanError = true
        } else if (scanned == null) {
            scanError = false
            scanned = card
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Text(stringResource(R.string.contact_add_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.contact_add_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val labels = listOf(R.string.contact_mode_scan, R.string.contact_mode_mycode, R.string.contact_mode_address)
            Mode.entries.forEachIndexed { index, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { mode = m; scanError = false },
                    shape = SegmentedButtonDefaults.itemShape(index, Mode.entries.size)
                ) { Text(stringResource(labels[index]), maxLines = 1) }
            }
        }

        when (mode) {
            Mode.SCAN -> ScanPanel(
                onCode = { handle(it) },
                onImage = { uri -> scanQrFromImage(context, uri) { handle(it) } },
                error = scanError
            )
            Mode.MY_CODE -> MyCodePanel(address, viewModel)
            Mode.ADDRESS -> AddressPanel(onAdd = viewModel::addManual)
        }
    }

    scanned?.let { card ->
        AlertDialog(
            onDismissRequest = { scanned = null },
            title = { Text(stringResource(R.string.contact_confirm_title, card.name.ifEmpty { stringResource(R.string.contact_unnamed) })) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(stringResource(R.string.contact_confirm_body))
                    LtrText(card.host, style = MaterialTheme.typography.bodyMedium)
                    LtrText(card.fingerprint, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = { Button(onClick = { viewModel.add(card); scanned = null }) { Text(stringResource(R.string.contact_add)) } },
            dismissButton = { TextButton(onClick = { scanned = null }) { Text(stringResource(R.string.contact_cancel)) } }
        )
    }
}

@Composable
private fun ScanPanel(onCode: (String) -> Unit, onImage: (android.net.Uri) -> Unit, error: Boolean) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onImage) }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            if (granted) {
                QrScannerView(onCode = onCode, modifier = Modifier.fillMaxSize())
            } else {
                Column(Modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    Text(stringResource(R.string.contact_camera_needed), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.contact_grant)) }
                }
            }
        }
        Text(
            stringResource(if (error) R.string.contact_import_failed else R.string.contact_scan_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            androidx.compose.material3.Icon(Icons.Outlined.Image, null, Modifier.size(20.dp))
            Spacer(Modifier.size(Spacing.sm))
            Text(stringResource(R.string.contact_import_image))
        }
    }
}

@Composable
private fun MyCodePanel(address: String?, viewModel: AddContactViewModel) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        if (address == null) {
            Text(
                stringResource(R.string.contact_no_address),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Spacing.xl)
            )
        } else {
            val card = remember(address) { viewModel.myCard(address) }
            val bitmap = remember(card) { qrBitmap(card.encode()).asImageBitmap() }
            Box(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White).padding(16.dp)) {
                Image(bitmap, stringResource(R.string.contact_mycode_desc), Modifier.fillMaxWidth().aspectRatio(1f))
            }
            LtrText(address, style = MaterialTheme.typography.titleMedium)
            val context = LocalContext.current
            val chooserTitle = stringResource(R.string.share_qr_chooser)
            val message = stringResource(R.string.share_qr_message)
            OutlinedButton(
                onClick = { shareQrImage(context, card.encode(), card.name, chooserTitle, message) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                androidx.compose.material3.Icon(Icons.Rounded.Share, null, Modifier.size(20.dp))
                Spacer(Modifier.size(Spacing.sm))
                Text(stringResource(R.string.share_qr))
            }
            Text(
                stringResource(R.string.contact_mycode_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.contact_mycode_wait), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun AddressPanel(onAdd: (host: String, port: Int, name: String) -> Unit) {
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf(ProtocolInfo.DEFAULT_PORT.toString()) }
    var name by rememberSaveable { mutableStateOf("") }
    var hostError by rememberSaveable { mutableStateOf(false) }
    var portError by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        val portValue = port.toIntOrNull()
        hostError = !HOST_PATTERN.matches(host.trim())
        portError = portValue == null || portValue !in 1..65535
        if (!hostError && !portError) onAdd(host.trim(), portValue!!, name.trim())
    }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(
            stringResource(R.string.contact_manual_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = host,
            onValueChange = { host = it; hostError = false },
            label = { Text(stringResource(R.string.contact_host)) },
            isError = hostError,
            supportingText = if (hostError) ({ Text(stringResource(R.string.contact_invalid_host)) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text(stringResource(R.string.contact_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = port,
            onValueChange = { port = it.filter(Char::isDigit).take(5); portError = false },
            label = { Text(stringResource(R.string.contact_port)) },
            isError = portError,
            supportingText = if (portError) ({ Text(stringResource(R.string.contact_invalid_port)) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = ::submit, enabled = host.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.contact_add))
        }
    }
}
