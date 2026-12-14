package pro.devapp.walkietalkiek.ui.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.combine
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.ui.netBirdText

class OnboardingViewModel(
    private val repository: LinkRepository,
    private val netBird: NetBirdManager
) : ViewModel() {
    val hasBuiltInKey = netBird.hasBuiltInKey
    val netBirdState = netBird.state
    val registered = netBird.registered

    /** Turns the master switch on (the service then brings NetBird up). */
    val deviceName = repository.deviceName
    val avatarId = repository.myAvatarId
    fun setDeviceName(name: String) = repository.setDeviceName(name)
    fun setAvatar(id: Int) = repository.setMyAvatar(id)

    fun connect(typedKey: String) {
        netBird.setUseBuiltIn(true)
        if (typedKey.isNotBlank()) netBird.setPendingKey(typedKey)
        repository.setEnabled(true)
    }

    fun finish() = repository.setOnboardingDone(true)
}

private const val STEPS = 5

@Composable
fun OnboardingScreen(
    onStartService: () -> Unit,
    onAddContact: () -> Unit,
    onFinish: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel()
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val savedName by viewModel.deviceName.collectAsState()
    val savedAvatar by viewModel.avatarId.collectAsState()
    // Drafts: nothing is saved unless the user presses Next on the profile step ("Use default" discards them).
    var nameDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var avatarDraft by rememberSaveable { mutableIntStateOf(-1) }
    val netState by viewModel.netBirdState.collectAsState()
    val registered by viewModel.registered.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = Spacing.screen, vertical = Spacing.lg)
    ) {
        // Progress dots
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "${step + 1} / $STEPS" },
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(STEPS) { i ->
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = if (i == step) 24.dp else 8.dp, height = 8.dp)
                        .background(
                            if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape
                        )
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onboarding") { current ->
                when (current) {
                    0 -> Page(R.string.ob_welcome_title, R.string.ob_welcome_body, { PhonesScene(LinkScene.OPEN) })
                    1 -> ProfilePage(
                        name = nameDraft ?: savedName,
                        onName = { nameDraft = it.take(40) },
                        avatar = if (avatarDraft >= 0) avatarDraft else savedAvatar,
                        onAvatar = { avatarDraft = it }
                    )
                    2 -> PermissionPage()
                    3 -> NetworkPage(viewModel, netState, registered, onStartService)
                    else -> Page(R.string.ob_contact_title, R.string.ob_contact_body, { ScanScene() }) {
                        Button(onClick = onAddContact, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text(stringResource(R.string.ob_contact_open))
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) {
                TextButton(onClick = { step-- }) { Text(stringResource(R.string.back)) }
            }
            Spacer(Modifier.weight(1f))
            if (step == 1) {
                TextButton(onClick = {
                    nameDraft = null
                    avatarDraft = -1
                    step++
                }) { Text(stringResource(R.string.ob_use_default)) }
            }
            if (step < STEPS - 1) {
                Button(
                    onClick = {
                        if (step == 1) {
                            nameDraft?.trim()?.takeIf { it.isNotEmpty() && it != savedName }?.let(viewModel::setDeviceName)
                            if (avatarDraft >= 0 && avatarDraft != savedAvatar) viewModel.setAvatar(avatarDraft)
                        }
                        step++
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text(stringResource(R.string.ob_next)) }
            } else {
                Button(
                    onClick = {
                        viewModel.finish()
                        onFinish()
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text(stringResource(R.string.ob_finish)) }
            }
        }
    }
}

@Composable
private fun Page(title: Int, body: Int, illustration: @Composable () -> Unit, extra: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        illustration()
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        extra()
    }
}

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun PermissionPage() {
    val context = LocalContext.current
    var micOk by remember { mutableStateOf(granted(context, Manifest.permission.RECORD_AUDIO)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        micOk = granted(context, Manifest.permission.RECORD_AUDIO)
    }
    Page(R.string.ob_perm_title, R.string.ob_perm_body, { PermissionScene() }) {
        if (micOk) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.extra.success)
                Text(stringResource(R.string.ob_perm_done), color = MaterialTheme.extra.success)
            }
        } else {
            Button(
                onClick = {
                    val wanted = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    launcher.launch(wanted.toTypedArray())
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(stringResource(R.string.ob_perm_grant)) }
        }
    }
}

@Composable
private fun NetworkPage(
    viewModel: OnboardingViewModel,
    state: NetBirdState,
    registered: Boolean,
    onStartService: () -> Unit
) {
    var key by rememberSaveable { mutableStateOf("") }
    val needsKey = !viewModel.hasBuiltInKey && !registered
    val online = state as? NetBirdState.Online
    Page(
        R.string.ob_net_title,
        if (needsKey) R.string.ob_net_body_key else R.string.ob_net_body_builtin,
        {
            PhonesScene(
                when {
                    online != null -> LinkScene.SECURE
                    state is NetBirdState.Connecting -> LinkScene.CONNECTING
                    else -> LinkScene.IDLE
                }
            )
        }
    ) {
        if (needsKey && online == null) {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(stringResource(R.string.ob_net_key)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
        }
        when {
            online != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.extra.success)
                Text(stringResource(R.string.ob_net_online, online.ip), color = MaterialTheme.extra.success)
            }
            state is NetBirdState.Connecting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(netBirdText(state))
            }
            else -> {
                if (state is NetBirdState.Failed || state is NetBirdState.NeedsKey) {
                    Text(netBirdText(state), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
                Button(
                    onClick = {
                        viewModel.connect(key)
                        onStartService()
                    },
                    enabled = !needsKey || key.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text(stringResource(R.string.ob_net_connect)) }
            }
        }
    }
}

/** Name and avatar: a live preview on top, the name field, and the avatar grid. */
@Composable
private fun ProfilePage(name: String, onName: (String) -> Unit, avatar: Int, onAvatar: (Int) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Box(
            Modifier.size(104.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) { pro.devapp.walkietalkiek.ui.components.AvatarArt(avatar, 88.dp, Modifier.clip(CircleShape)) }
        Text(stringResource(R.string.ob_profile_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.ob_profile_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            label = { Text(stringResource(R.string.ob_name_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        pro.devapp.walkietalkiek.ui.components.AvatarGrid(avatar, onAvatar)
    }
}
