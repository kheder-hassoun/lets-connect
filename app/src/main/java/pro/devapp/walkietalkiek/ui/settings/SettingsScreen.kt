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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BugReport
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
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.RowDivider
import pro.devapp.walkietalkiek.ui.components.ScreenHeader
import pro.devapp.walkietalkiek.ui.components.SettingsGroup
import pro.devapp.walkietalkiek.ui.components.SettingsRow
import java.io.File

class SettingsViewModel(
    private val repository: LinkRepository,
    private val settingsRepository: AppSettingsRepository,
    private val logs: DeviceLogStore
) : ViewModel() {
    val settings = settingsRepository.settings
    val deviceName = repository.deviceName
    val peer = repository.peer
    val online = repository.online
    val fingerprint: String get() = repository.fingerprint

    fun setDeviceName(name: String) = repository.setDeviceName(name)
    fun forgetPeer() = repository.forgetPeer()
    fun setTalkSeconds(seconds: Int) = settingsRepository.updateTalkDurationSeconds(seconds)
    fun setTones(enabled: Boolean) = settingsRepository.updateToneEnabled(enabled)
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
    fun setThemeMode(mode: ThemeMode)
    fun setThemeColor(color: ThemeColor)
    fun setLanguage(language: AppLanguage)
    fun setOnline(online: Boolean)
    fun shareLogs()
    fun clearLogs()
    fun openAbout()
}

@Composable
fun SettingsScreen(
    onGoOnline: () -> Unit,
    onGoOffline: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val deviceName by viewModel.deviceName.collectAsState()
    val peer by viewModel.peer.collectAsState()
    val online by viewModel.online.collectAsState()
    val context = LocalContext.current
    val actions = object : SettingsActions {
        override fun setDeviceName(name: String) = viewModel.setDeviceName(name)
        override fun forgetPeer() = viewModel.forgetPeer()
        override fun setTalkSeconds(seconds: Int) = viewModel.setTalkSeconds(seconds)
        override fun setTones(enabled: Boolean) = viewModel.setTones(enabled)
        override fun setThemeMode(mode: ThemeMode) = viewModel.setThemeMode(mode)
        override fun setThemeColor(color: ThemeColor) = viewModel.setThemeColor(color)
        override fun setLanguage(language: AppLanguage) = viewModel.setLanguage(language)
        override fun setOnline(online: Boolean) = if (online) onGoOnline() else onGoOffline()
        override fun shareLogs() = shareLogs(context, viewModel.logFiles())
        override fun clearLogs() {
            viewModel.clearLogs()
            Toast.makeText(context, R.string.settings_logs_cleared, Toast.LENGTH_SHORT).show()
        }
        override fun openAbout() = onOpenAbout()
    }
    SettingsContent(settings, deviceName, viewModel.fingerprint, peer, online, actions)
}

/** Stateless so it can be rendered in previews and screenshot tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    settings: AppSettings,
    deviceName: String,
    fingerprint: String,
    peer: SavedPeer?,
    online: Boolean,
    actions: SettingsActions
) {
    var confirmForget by rememberSaveable { mutableStateOf(false) }
    var editName by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        ScreenHeader(stringResource(R.string.tab_settings))

        // Connection
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_connection),
                subtitle = stringResource(if (online) R.string.settings_online_body else R.string.settings_offline_body),
                icon = Icons.Outlined.PowerSettingsNew,
                onClick = { actions.setOnline(!online) },
                trailing = { Switch(checked = online, onCheckedChange = actions::setOnline) }
            )
        }

        // This device
        SettingsGroup(stringResource(R.string.settings_device)) {
            SettingsRow(
                title = stringResource(R.string.settings_device_name),
                subtitle = deviceName,
                icon = Icons.Outlined.PhoneAndroid,
                onClick = { editName = true },
                trailing = { Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            )
            RowDivider()
            SettingsRow(
                title = stringResource(R.string.pair_fingerprint),
                icon = Icons.Outlined.Fingerprint,
                trailing = { LtrText(fingerprint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
                Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    ThemeColor.entries.forEach { color ->
                        AccentSwatch(color, selected = settings.themeColor == color) { actions.setThemeColor(color) }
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

        // Diagnostics and About
        SettingsGroup(stringResource(R.string.settings_diagnostics)) {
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
                    actions.setDeviceName(draft)
                    editName = false
                }) { Text(stringResource(R.string.settings_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editName = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/** Round color chip with a check when selected. Shows the accent as it appears in the current brightness. */
@Composable
private fun AccentSwatch(color: ThemeColor, selected: Boolean, onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminanceIsLow()
    val palette = when (color) {
        ThemeColor.BLUE -> BluePalette
        ThemeColor.GREEN -> GreenPalette
        ThemeColor.PURPLE -> PurplePalette
    }
    val fill = if (dark) palette.dark else palette.light
    val name = stringResource(
        when (color) {
            ThemeColor.BLUE -> R.string.color_blue
            ThemeColor.GREEN -> R.string.color_green
            ThemeColor.PURPLE -> R.string.color_purple
        }
    )
    val ring = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                contentDescription = name
            },
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(22.dp))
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
