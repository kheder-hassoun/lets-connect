package pro.devapp.walkietalkiek.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.height
import pro.devapp.walkietalkiek.core.theme.extra
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.BuildConfig
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.diagnostics.DeviceLogStore
import pro.devapp.walkietalkiek.core.settings.AppLanguage
import pro.devapp.walkietalkiek.core.settings.AppSettings
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.core.settings.ThemeColor
import pro.devapp.walkietalkiek.core.settings.ThemeMode
import pro.devapp.walkietalkiek.core.theme.BluePalette
import pro.devapp.walkietalkiek.core.theme.GreenPalette
import pro.devapp.walkietalkiek.core.theme.PurplePalette
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.link.DEFAULT_AUDIO_PASSPHRASE
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.service.LinkService
import pro.devapp.walkietalkiek.ui.netBirdText
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.RowDivider
import pro.devapp.walkietalkiek.ui.components.ScreenHeader
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import pro.devapp.walkietalkiek.ui.components.SettingsGroup
import pro.devapp.walkietalkiek.ui.components.SettingsRow
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import pro.devapp.walkietalkiek.protocol.AudioCipher
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import java.io.File

class SettingsViewModel(
    private val repository: LinkRepository,
    private val settingsRepository: AppSettingsRepository,
    private val logs: DeviceLogStore,
    val netBird: NetBirdManager
) : ViewModel() {
    val settings = settingsRepository.settings
    val deviceName = repository.deviceName
    val peer = repository.peer
    val online = repository.online
    val fingerprint: String get() = repository.fingerprint
    val encryptionEnabled = repository.audioEncryptionEnabled
    val encryptionPassphrase = repository.audioPassphrase
    val encryptionCheckCode = repository.audioCheckCode
    val discoverable = repository.discoverable
    fun setDiscoverable(value: Boolean) = repository.setDiscoverable(value)
    val recordAudio = repository.recordAudio
    fun setRecordAudio(value: Boolean) = repository.setRecordAudio(value)
    val requestTone = repository.requestTone
    fun setRequestTone(value: String?) = repository.setRequestTone(value)
    fun setEncryption(enabled: Boolean) = repository.setAudioEncryption(enabled)
    fun saveEncryptionPassphrase(passphrase: String) = repository.setAudioPassphrase(passphrase)

    fun setDeviceName(name: String) = repository.setDeviceName(name)
    val enabled get() = repository.enabled.value
    fun setEnabled(value: Boolean) = repository.setEnabled(value)
    fun forgetPeer() = repository.forgetPeer()
    fun setTalkSeconds(seconds: Int) = settingsRepository.updateTalkDurationSeconds(seconds)
    fun setTones(enabled: Boolean) = settingsRepository.updateToneEnabled(enabled)
    fun setVibration(enabled: Boolean) = settingsRepository.updateVibrationEnabled(enabled)
    fun setThemeMode(mode: ThemeMode) = settingsRepository.updateThemeMode(mode)
    fun setThemeColor(color: ThemeColor) = settingsRepository.updateThemeColor(color)
    fun setLanguage(language: AppLanguage) = settingsRepository.updateAppLanguage(language)
    fun logFiles(): List<File> = listOf(logs.appLogFile(), logs.crashLogFile()).filter { it.exists() && it.length() > 0 }
    fun clearLogs() = logs.clearLogs()
}

/** Everything the settings screen can change. */
interface SettingsActions {
    fun setDeviceName(name: String)
    fun forgetPeer()
    fun setTalkSeconds(seconds: Int)
    fun setTones(enabled: Boolean)
    fun setVibration(enabled: Boolean) {}
    fun pickRequestTone() {}
    fun setThemeMode(mode: ThemeMode)
    fun setThemeColor(color: ThemeColor)
    fun setLanguage(language: AppLanguage)
    fun shareLogs()
    fun clearLogs()
    fun openAbout()
    fun setUseBuiltInNetBird(use: Boolean) {}
    fun setEncryption(enabled: Boolean) {}
    fun setDiscoverable(value: Boolean) {}
    fun setRecordAudio(value: Boolean) {}
    fun saveEncryptionPassphrase(passphrase: String) {}
    fun connectNetBird(setupKey: String) {}
    fun forgetNetBird() {}
}

/** What the Encryption section shows. */
data class EncryptionUi(
    val enabled: Boolean = false,
    /** The saved passphrase (empty = none). */
    val passphrase: String = "",
    /** Short code derived from the saved passphrase; null until one is saved. */
    val checkCode: String? = null
)

/** What the NetBird section shows. */
data class NetBirdUi(
    val useBuiltIn: Boolean = false,
    val state: NetBirdState = NetBirdState.Off,
    val registered: Boolean = false,
    /** This build ships with a setup key, so typing one is only an override. */
    val hasBuiltInKey: Boolean = false
)

@Composable
fun SettingsScreen(
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val deviceName by viewModel.deviceName.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val useBuiltIn by viewModel.netBird.useBuiltIn.collectAsState()
    val netBirdState by viewModel.netBird.state.collectAsState()
    val registered by viewModel.netBird.registered.collectAsState()
    val netBird = NetBirdUi(useBuiltIn, netBirdState, registered, viewModel.netBird.hasBuiltInKey)
    val encEnabled by viewModel.encryptionEnabled.collectAsState()
    val encPassphrase by viewModel.encryptionPassphrase.collectAsState()
    val encCode by viewModel.encryptionCheckCode.collectAsState()
    val discoverable by viewModel.discoverable.collectAsState()
    val recordAudio by viewModel.recordAudio.collectAsState()
    val requestTone by viewModel.requestTone.collectAsState()
    val context = LocalContext.current
    val toneLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val picked = result.data?.let {
                if (android.os.Build.VERSION.SDK_INT >= 33) it.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") it.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            // No uri = "Silent"; the phone's default ringtone is stored as "no choice" so it keeps following the phone.
            viewModel.setRequestTone(
                when {
                    picked == null -> ""
                    picked == android.provider.Settings.System.DEFAULT_RINGTONE_URI -> null
                    else -> picked.toString()
                }
            )
        }
    }
    val toneName = pro.devapp.walkietalkiek.service.RequestTone.title(
        context, requestTone, stringResource(R.string.request_tone_silent), stringResource(R.string.request_tone_default)
    )
    val actions = object : SettingsActions {
        override fun setDeviceName(name: String) = viewModel.setDeviceName(name)
        override fun forgetPeer() = viewModel.forgetPeer()
        override fun setTalkSeconds(seconds: Int) = viewModel.setTalkSeconds(seconds)
        override fun setTones(enabled: Boolean) = viewModel.setTones(enabled)
        override fun setVibration(enabled: Boolean) = viewModel.setVibration(enabled)
        override fun setEncryption(enabled: Boolean) = viewModel.setEncryption(enabled)
        override fun setDiscoverable(value: Boolean) = viewModel.setDiscoverable(value)
        override fun setRecordAudio(value: Boolean) = viewModel.setRecordAudio(value)
        override fun pickRequestTone() {
            val intent = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_RINGTONE or android.media.RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.request_tone))
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, android.provider.Settings.System.DEFAULT_RINGTONE_URI)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, pro.devapp.walkietalkiek.service.RequestTone.uriOf(requestTone).takeIf { requestTone != "" })
            runCatching { toneLauncher.launch(intent) }
        }
        override fun saveEncryptionPassphrase(passphrase: String) = viewModel.saveEncryptionPassphrase(passphrase)
        override fun setThemeMode(mode: ThemeMode) = viewModel.setThemeMode(mode)
        override fun setThemeColor(color: ThemeColor) = viewModel.setThemeColor(color)
        override fun setLanguage(language: AppLanguage) = viewModel.setLanguage(language)
        override fun shareLogs() = shareLogs(context, viewModel.logFiles())
        override fun clearLogs() {
            viewModel.clearLogs()
            Toast.makeText(context, R.string.settings_logs_cleared, Toast.LENGTH_SHORT).show()
        }
        override fun openAbout() = onOpenAbout()
        override fun setUseBuiltInNetBird(use: Boolean) {
            viewModel.netBird.setUseBuiltIn(use)
            // Switch the running link to the other transport right away.
            if (viewModel.enabled) LinkService.restart(context)
        }
        override fun connectNetBird(setupKey: String) {
            viewModel.netBird.setPendingKey(setupKey)
            viewModel.netBird.setUseBuiltIn(true)
            viewModel.setEnabled(true)
            LinkService.restart(context)
        }
        override fun forgetNetBird() {
            // Forgetting the identity also turns the connection off; it cannot work without one.
            viewModel.setEnabled(false)
            LinkService.stop(context)
            viewModel.netBird.forgetIdentity()
        }
    }
    SettingsContent(settings, deviceName, peer, netBird, actions, EncryptionUi(encEnabled, encPassphrase, encCode), discoverable, recordAudio, toneName)
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    settings: AppSettings,
    deviceName: String,
    peer: SavedPeer?,
    netBird: NetBirdUi,
    actions: SettingsActions,
    encryption: EncryptionUi = EncryptionUi(),
    discoverable: Boolean = true,
    recordAudio: Boolean = true,
    requestToneName: String = ""
) {
    var confirmForget by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        ScreenHeader(stringResource(R.string.tab_settings))

        EncryptionSection(encryption, actions)

        SettingsGroup(stringResource(R.string.discover_privacy_title)) {
            SettingsRow(
                title = stringResource(R.string.discover_visible),
                subtitle = stringResource(R.string.discover_visible_body),
                icon = Icons.Outlined.Visibility,
                onClick = { actions.setDiscoverable(!discoverable) },
                trailing = { Switch(checked = discoverable, onCheckedChange = null) }
            )
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.record_audio),
                subtitle = stringResource(R.string.record_audio_body),
                icon = Icons.Outlined.Mic,
                onClick = { actions.setRecordAudio(!recordAudio) },
                trailing = { Switch(checked = recordAudio, onCheckedChange = null) }
            )
        }

        // Paired device
        if (peer != null) {
            SettingsGroup(stringResource(R.string.settings_peer)) {
                SettingsRow(
                    title = peer.name ?: peer.host,
                    icon = Icons.Outlined.Link,
                    subtitle = stringResource(R.string.settings_peer_address)
                        .let { "$it: ${peer.host}:${peer.port}" }
                )
                peer.fingerprint?.let {
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.pair_fingerprint),
                        icon = Icons.Outlined.Fingerprint,
                        trailing = { LtrText(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }
                RowDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_forget),
                    icon = Icons.Outlined.LinkOff,
                    danger = true,
                    onClick = { confirmForget = true }
                )
            }
        }

        // Talking
        SettingsGroup(stringResource(R.string.settings_talk)) {
            var seconds by rememberSaveable(settings.talkDurationSeconds) {
                mutableFloatStateOf(settings.talkDurationSeconds.toFloat())
            }
            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Timer, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(Spacing.md))
                    Text(stringResource(R.string.settings_max_talk), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_seconds, seconds.toInt()),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Slider(
                    value = seconds,
                    onValueChange = { seconds = it },
                    onValueChangeFinished = { actions.setTalkSeconds(seconds.toInt()) },
                    valueRange = 5f..120f,
                    steps = 22
                )
            }
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.settings_tones),
                subtitle = stringResource(R.string.settings_tones_body),
                icon = Icons.Outlined.NotificationsActive,
                onClick = { actions.setTones(!settings.toneEnabled) },
                trailing = { Switch(checked = settings.toneEnabled, onCheckedChange = actions::setTones) }
            )
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.request_tone),
                subtitle = requestToneName.ifEmpty { stringResource(R.string.request_tone_default) },
                icon = Icons.Outlined.NotificationsActive,
                onClick = actions::pickRequestTone
            )
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.settings_vibration),
                subtitle = stringResource(R.string.settings_vibration_body),
                icon = Icons.Outlined.Vibration,
                onClick = { actions.setVibration(!settings.vibrationEnabled) },
                trailing = { Switch(checked = settings.vibrationEnabled, onCheckedChange = null) }
            )
        }

        // Appearance
        SettingsGroup(stringResource(R.string.settings_appearance)) {
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = listOf(
                        Triple(ThemeMode.SYSTEM, R.string.theme_system, Icons.Outlined.SettingsBrightness),
                        Triple(ThemeMode.LIGHT, R.string.theme_light, Icons.Outlined.LightMode),
                        Triple(ThemeMode.DARK, R.string.theme_dark, Icons.Outlined.DarkMode)
                    )
                    modes.forEachIndexed { index, (mode, label, icon) ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { actions.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            icon = { Icon(icon, null, Modifier.size(18.dp)) }
                        ) { Text(stringResource(label), maxLines = 1) }
                    }
                }
            }
            RowDivider(start = 0)
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val languages = listOf(AppLanguage.ENGLISH to R.string.language_en, AppLanguage.ARABIC to R.string.language_ar)
                    languages.forEachIndexed { index, (language, label) ->
                        SegmentedButton(
                            selected = settings.appLanguage == language,
                            onClick = { actions.setLanguage(language) },
                            shape = SegmentedButtonDefaults.itemShape(index, languages.size)
                        ) { Text(stringResource(label)) }
                    }
                }
            }
        }

        AdvancedSection(netBird, actions)

        // About
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                icon = Icons.Outlined.Info,
                onClick = actions::openAbout,
                // The chevron points toward the reading direction's end, so it mirrors in RTL.
                trailing = {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }
        Text(
            stringResource(R.string.settings_protocol, ProtocolInfo.VERSION, ProtocolInfo.DEFAULT_PORT),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.size(Spacing.sm))
    }

    if (confirmForget && peer != null) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.settings_forget_title)) },
            text = { Text(stringResource(R.string.settings_forget_body, peer.name ?: peer.host)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    actions.forgetPeer()
                }) { Text(stringResource(R.string.settings_forget), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

private fun Color.luminanceIsLow(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f

private fun shareLogs(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    val authority = "${context.packageName}.fileprovider"
    val uris = files.map { FileProvider.getUriForFile(context, authority, it) }
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "text/plain"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/**
 * Carry the link through a NetBird network built into the app, so the NetBird app is not
 * needed. The setup key is asked for once; after that this phone has its own identity.
 */
@Composable
private fun NetBirdSection(netBird: NetBirdUi, actions: SettingsActions) {
    var key by rememberSaveable { mutableStateOf("") }
    var confirmForget by rememberSaveable { mutableStateOf(false) }

    SettingsGroup(stringResource(R.string.netbird_title)) {
        SettingsRow(
            title = stringResource(R.string.netbird_use),
            subtitle = stringResource(R.string.netbird_use_body),
            icon = Icons.Outlined.Hub,
            onClick = { actions.setUseBuiltInNetBird(!netBird.useBuiltIn) },
            trailing = { Switch(checked = netBird.useBuiltIn, onCheckedChange = null) }
        )
        if (netBird.useBuiltIn) {
            RowDivider()
            val statusColor = when (netBird.state) {
                is NetBirdState.Online -> MaterialTheme.extra.success
                is NetBirdState.Failed -> MaterialTheme.colorScheme.error
                NetBirdState.NeedsKey, NetBirdState.Connecting -> MaterialTheme.extra.warning
                NetBirdState.Off -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.netbird_status),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.width(Spacing.md))
                Text(netBirdText(netBird.state), color = statusColor, style = MaterialTheme.typography.bodyMedium)
            }
            RowDivider(start = 0)
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.trim() },
                    label = { Text(stringResource(R.string.netbird_key_label)) },
                    supportingText = {
                        Text(stringResource(when {
                            netBird.hasBuiltInKey -> R.string.netbird_key_builtin_note
                            netBird.registered -> R.string.netbird_key_help_registered
                            else -> R.string.netbird_key_help
                        }))
                    },
                    leadingIcon = { Icon(Icons.Outlined.VpnKey, null) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        actions.connectNetBird(key)
                        key = ""
                    },
                    enabled = key.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text(stringResource(if (netBird.registered) R.string.netbird_register_again else R.string.netbird_connect)) }
            }
            if (netBird.registered) {
                RowDivider()
                SettingsRow(
                    title = stringResource(R.string.netbird_forget),
                    icon = Icons.Outlined.LinkOff,
                    danger = true,
                    onClick = { confirmForget = true }
                )
            }
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.netbird_forget_title)) },
            text = { Text(stringResource(R.string.netbird_forget_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    actions.forgetNetBird()
                }) { Text(stringResource(R.string.netbird_forget_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}


/**
 * Rarely needed options, folded away until tapped. Today that is everything about NetBird; the
 * header shows its status so a problem is visible without opening it, and it opens by itself
 * when NetBird needs attention.
 */
@Composable
private fun AdvancedSection(netBird: NetBirdUi, actions: SettingsActions) {
    val needsAttention = netBird.useBuiltIn &&
        (netBird.state is NetBirdState.Failed || netBird.state == NetBirdState.NeedsKey)
    var expanded by rememberSaveable { mutableStateOf(needsAttention) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "advancedChevron")

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_advanced),
                subtitle = stringResource(
                    if (netBird.useBuiltIn) R.string.settings_advanced_summary_on else R.string.settings_advanced_summary_off
                ).let { if (netBird.useBuiltIn) "$it · ${netBirdText(netBird.state)}" else it },
                icon = Icons.Outlined.Tune,
                onClick = { expanded = !expanded },
                trailing = {
                    Icon(
                        Icons.Outlined.ExpandMore,
                        stringResource(if (expanded) R.string.settings_advanced_hide else R.string.settings_advanced_show),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(rotation)
                    )
                }
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                NetBirdSection(netBird, actions)
                SettingsGroup(stringResource(R.string.settings_developer)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_share_logs),
                        icon = Icons.Outlined.Share,
                        onClick = actions::shareLogs
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_clear_logs),
                        icon = Icons.Outlined.DeleteSweep,
                        onClick = actions::clearLogs
                    )
                }
            }
        }
    }
}

/** Audio encryption: the switch, the shared passphrase (typed or generated) and the check code. */
@Composable
private fun EncryptionSection(ui: EncryptionUi, actions: SettingsActions) {
    var draft by rememberSaveable(ui.passphrase) { mutableStateOf(ui.passphrase) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var needKey by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val valid = draft.trim().length >= AudioCipher.MIN_PASSPHRASE
    val dirty = draft.trim() != ui.passphrase

    SettingsGroup(stringResource(R.string.enc_title)) {
        SettingsRow(
            title = stringResource(R.string.enc_switch),
            subtitle = stringResource(R.string.enc_body),
            icon = Icons.Outlined.Lock,
            onClick = {
                if (!ui.enabled && ui.passphrase.length < AudioCipher.MIN_PASSPHRASE) {
                    needKey = true // cannot switch on without a saved passphrase
                } else {
                    needKey = false
                    actions.setEncryption(!ui.enabled)
                }
            },
            trailing = { Switch(checked = ui.enabled, onCheckedChange = null) }
        )
        RowDivider(start = 0)
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            if (ui.passphrase == DEFAULT_AUDIO_PASSPHRASE) {
                Text(
                    stringResource(R.string.enc_default_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    needKey = false
                },
                label = { Text(stringResource(R.string.enc_passphrase)) },
                isError = needKey,
                supportingText = {
                    Text(stringResource(if (needKey) R.string.enc_need_key else R.string.enc_help))
                },
                leadingIcon = { Icon(Icons.Outlined.VpnKey, null) },
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            stringResource(if (visible) R.string.enc_hide else R.string.enc_show)
                        )
                    }
                },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        draft = AudioCipher.generatePassphrase()
                        visible = true // show it, so it can be read out or copied
                        needKey = false
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(stringResource(R.string.enc_generate), maxLines = 1) }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(draft.trim()))
                        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                    },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(stringResource(R.string.copy), maxLines = 1) }
                Button(
                    onClick = {
                        actions.saveEncryptionPassphrase(draft.trim())
                        needKey = false
                    },
                    enabled = valid && dirty,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(stringResource(R.string.settings_save), maxLines = 1) }
            }
        }
        if (ui.checkCode != null) {
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.enc_check_code),
                subtitle = stringResource(R.string.enc_check_help),
                icon = Icons.Outlined.Fingerprint,
                trailing = {
                    LtrText(
                        ui.checkCode,
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            )
        }
    }
}
