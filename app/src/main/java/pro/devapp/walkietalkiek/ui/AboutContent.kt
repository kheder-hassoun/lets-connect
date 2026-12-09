package pro.devapp.walkietalkiek.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.BuildConfig
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.components.BrandMark
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.ui.components.AppCard
import pro.devapp.walkietalkiek.ui.components.LtrText
import pro.devapp.walkietalkiek.ui.components.RowDivider
import pro.devapp.walkietalkiek.ui.components.SettingsGroup
import pro.devapp.walkietalkiek.ui.components.SettingsRow

@Composable
fun AboutContent() {
    var showDeveloper by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(top = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandMark(88.dp)
            Spacer(Modifier.size(Spacing.lg))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.about_version_format, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(Spacing.md))
            Text(
                stringResource(R.string.about_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        SettingsGroup(stringResource(R.string.about_core_features_title)) {
            SettingsRow(stringResource(R.string.about_feature_ptt_audio), icon = Icons.Outlined.GraphicEq)
            RowDivider()
            SettingsRow(stringResource(R.string.about_feature_peer_discovery), icon = Icons.Outlined.Public)
            RowDivider()
            SettingsRow(stringResource(R.string.about_feature_text_chat), icon = Icons.Outlined.Chat)
        }

        InfoCard(stringResource(R.string.about_how_it_works_title), stringResource(R.string.about_how_it_works_body))
        InfoCard(stringResource(R.string.about_support_title), stringResource(R.string.about_support_body))

        AppCard(onClick = { showDeveloper = true }) {
            Row(Modifier.fillMaxWidth().padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.dev_picture),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(CircleShape)
                )
                Spacer(Modifier.width(Spacing.lg))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.about_developer_card_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(stringResource(R.string.about_developer_profile_name), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.about_developer_profile_role),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.size(Spacing.sm))
    }

    if (showDeveloper) DeveloperDialog(onDismiss = { showDeveloper = false })
}

@Composable
private fun InfoCard(title: String, body: String) {
    AppCard {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DeveloperDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val number = stringResource(R.string.about_developer_contact_number)
    val copied = stringResource(R.string.about_developer_contact_copied)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_developer_popup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(stringResource(R.string.about_developer_popup_body))
                Text(
                    stringResource(R.string.about_developer_contact_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LtrText(number, style = MaterialTheme.typography.titleMedium, mono = false)
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(number))
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.about_developer_copy_button)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.about_developer_popup_close)) } }
    )
}
