package pro.devapp.walkietalkiek.ui

import pro.devapp.walkietalkiek.engine.CallOutcome
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Podcasts
import pro.devapp.walkietalkiek.ui.contacts.ContactsScreen
import pro.devapp.walkietalkiek.ui.contacts.DiscoverScreen
import pro.devapp.walkietalkiek.ui.contacts.MyCodeScreen
import pro.devapp.walkietalkiek.ui.components.PeerAvatar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import pro.devapp.walkietalkiek.core.theme.Spacing
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.settings.AppLanguage
import pro.devapp.walkietalkiek.core.settings.AppSettings
import pro.devapp.walkietalkiek.core.settings.ThemeMode
import pro.devapp.walkietalkiek.core.theme.DroidPTTTheme
import pro.devapp.walkietalkiek.core.theme.rememberBoundedDensity
import pro.devapp.walkietalkiek.core.theme.rememberResponsiveTypography
import pro.devapp.walkietalkiek.link.LinkNotice
import pro.devapp.walkietalkiek.localization.AppLocaleManager
import pro.devapp.walkietalkiek.protocol.FloorFailure
import pro.devapp.walkietalkiek.service.LinkService
import pro.devapp.walkietalkiek.ui.chat.ChatScreen
import pro.devapp.walkietalkiek.ui.contacts.AddContactScreen
import pro.devapp.walkietalkiek.ui.onboarding.OnboardingScreen
import pro.devapp.walkietalkiek.ui.settings.SettingsScreen
import pro.devapp.walkietalkiek.ui.components.BarItem
import pro.devapp.walkietalkiek.ui.components.FloatingBottomBar
import pro.devapp.walkietalkiek.ui.history.HistoryScreen
import pro.devapp.walkietalkiek.ui.profile.ProfileScreen
import pro.devapp.walkietalkiek.ui.talk.TalkScreen

private enum class Tab { CHAT, HISTORY, TALK, CONTACTS, SETTINGS }

@Composable
fun AppRoot(viewModel: MainViewModel = koinViewModel()) {
    val settings by viewModel.settings.collectAsState()
    val baseContext = LocalContext.current

    // Keeps the app's own resources (notifications) in sync with the chosen language.
    LaunchedEffect(settings.appLanguage) { AppLocaleManager.applyLanguage(baseContext, settings.appLanguage) }

    val avatars by viewModel.avatars.collectAsState(pro.devapp.walkietalkiek.ui.components.AvatarChoices())
    AppEnvironment(settings) { darkTheme ->
        SystemBars(darkTheme)
        CompositionLocalProvider(pro.devapp.walkietalkiek.ui.components.LocalAvatars provides avatars) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val micGranted = rememberMicPermission()
            val onboardingDone by viewModel.onboardingDone.collectAsState()
            val context = LocalContext.current
            var adding by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                when {
                    // First run: a guided setup (it asks for the permissions itself).
                    // These full-screen pages sit outside the Scaffold, so they keep clear of the
                    // status bar, camera cutout and the navigation buttons themselves.
                    !onboardingDone -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        OnboardingScreen(
                            onStartService = { LinkService.start(context) },
                            onAddContact = { adding = true },
                            onFinish = { micGranted.value = hasMic(context) }
                        )
                    }
                    !micGranted.value -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        PermissionScreen(onGranted = { micGranted.value = true })
                    }
                    else -> LinkedApp(viewModel, onAddContact = { adding = true })
                }
                if (adding) {
                    BackHandler { adding = false }
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            WithBackBar(onBack = { adding = false }) { AddContactScreen(onDone = { adding = false }) }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * Applies everything the user's settings decide about presentation: light/dark, accent,
 * language, layout direction. Switching language re-skins the UI instantly (strings, RTL,
 * number formatting) without recreating the activity. Used by the app and by screenshot tests.
 */
@Composable
fun AppEnvironment(settings: AppSettings, content: @Composable (darkTheme: Boolean) -> Unit) {
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val localized = rememberLocalizedContext(LocalContext.current, settings.appLanguage)
    CompositionLocalProvider(
        LocalContext provides localized.context,
        LocalConfiguration provides localized.configuration,
        LocalLayoutDirection provides if (settings.appLanguage == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        DroidPTTTheme(
            darkTheme = darkTheme,
            themeColor = settings.themeColor,
            typography = rememberResponsiveTypography()
        ) {
            CompositionLocalProvider(LocalDensity provides rememberBoundedDensity()) {
                content(darkTheme)
            }
        }
    }
}

private class LocalizedContext(val context: Context, val configuration: Configuration)

/** The activity's context with resources in [language]; still unwraps to the Activity. */
@Composable
private fun rememberLocalizedContext(base: Context, language: AppLanguage): LocalizedContext =
    remember(base, language) {
        val locale = Locale.forLanguageTag(language.code)
        val configuration = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        val resources = base.createConfigurationContext(configuration).resources
        LocalizedContext(
            context = object : ContextWrapper(base) {
                override fun getResources(): Resources = resources
            },
            configuration = configuration
        )
    }

@Composable
private fun LinkedApp(viewModel: MainViewModel, onAddContact: () -> Unit) {
    val context = LocalContext.current
    val peer by viewModel.peer.collectAsState()
    val deviceName by viewModel.deviceName.collectAsState()
    val wantOnline by viewModel.wantOnline.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    val goOnline = {
        viewModel.setWantOnline(true)
        LinkService.start(context)
    }
    val goOffline = {
        viewModel.setWantOnline(false)
        LinkService.stop(context)
    }
    val setOnline: (Boolean) -> Unit = { if (it) goOnline() else goOffline() }
    LaunchedEffect(wantOnline) {
        if (wantOnline) LinkService.start(context)
    }
    LaunchedEffect(Unit) {
        viewModel.notices.collect { notice -> snackbar.showSnackbar(noticeText(context, notice, viewModel.port)) }
    }

    val unread by viewModel.unread.collectAsState()
    val requests by viewModel.requests.collectAsState()
    val savedContacts by viewModel.contacts.collectAsState()
    requests.firstOrNull()?.let { request ->
        val name = request.name.ifBlank { request.address }
        val known = savedContacts.any { it.keyHex == request.keyHex }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.declineRequest(request.keyHex) },
            icon = { Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.request_title, name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (known) R.string.request_known else R.string.request_body_long_plain))
                    pro.devapp.walkietalkiek.ui.components.LtrText(
                        request.fingerprint,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.acceptRequest(request.keyHex) }) { Text(stringResource(R.string.request_accept)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.declineRequest(request.keyHex) }) {
                    Text(stringResource(R.string.request_decline))
                }
            }
        )
    }
    var tab by rememberSaveable { mutableStateOf(Tab.TALK) }
    LaunchedEffect(Unit) { pro.devapp.walkietalkiek.MainActivity.openChat.collect { tab = Tab.CHAT } }
    var overlay by rememberSaveable { mutableStateOf<String?>(null) } // "about" | "settings"
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    BackHandler(enabled = overlay != null) { overlay = null }
    BackHandler(enabled = overlay == null && tab != Tab.TALK) { tab = Tab.TALK }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (overlay == null && !imeVisible) {
                // Same order on the screen in English and Arabic: Settings, History, Talk, Messages, Contacts.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    FloatingBottomBar(
                        start = listOf(
                            BarItem(Icons.Rounded.Settings, stringResource(R.string.tab_settings), tab == Tab.SETTINGS) { tab = Tab.SETTINGS },
                            BarItem(Icons.Rounded.History, stringResource(R.string.tab_history), tab == Tab.HISTORY) { tab = Tab.HISTORY }
                        ),
                        center = BarItem(Icons.Rounded.Podcasts, stringResource(R.string.tab_talk), tab == Tab.TALK) { tab = Tab.TALK },
                        end = listOf(
                            BarItem(Icons.AutoMirrored.Rounded.Chat, stringResource(R.string.tab_chat), tab == Tab.CHAT, unread) { tab = Tab.CHAT },
                            BarItem(Icons.Rounded.Group, stringResource(R.string.tab_contacts), tab == Tab.CONTACTS) { tab = Tab.CONTACTS }
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.18f else 0.10f),
                            androidx.compose.ui.graphics.Color.Transparent
                        ),
                        center = androidx.compose.ui.geometry.Offset(540f, 1300f),
                        radius = 1100f
                    )
                )
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
          Column(Modifier.fillMaxSize()) {
            if (overlay == null) {
                AppTopBar(
                    title = stringResource(
                        when (tab) {
                            Tab.CHAT -> R.string.tab_chat
                            Tab.HISTORY -> R.string.tab_history
                            Tab.TALK -> R.string.app_name
                            Tab.CONTACTS -> R.string.tab_contacts
                            Tab.SETTINGS -> R.string.tab_settings
                        }
                    ),
                    deviceName = deviceName,
                    onProfile = { overlay = "profile" }
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            val screen = when {
                overlay == "about" -> "about"
                overlay == "settings" -> "settings"
                overlay == "profile" -> "profile"
                overlay == "mycode" -> "mycode"
                overlay == "discover" -> "discover"
                else -> tab.name
            }
            AnimatedContent(targetState = screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { current ->
                when (current) {
                    "about" -> WithBackBar(onBack = { overlay = null }) { AboutContent() }
                    "profile" -> WithBackBar(onBack = { overlay = null }) { ProfileScreen(onShowMyCode = { overlay = "mycode" }) }
                    "mycode" -> WithBackBar(onBack = { overlay = null }) { MyCodeScreen() }
                    "discover" -> WithBackBar(onBack = { overlay = null }) { DiscoverScreen(onDone = { overlay = null }) }
                    "settings" -> WithBackBar(onBack = { overlay = null }) {
                        SettingsScreen(onOpenAbout = { overlay = "about" })
                    }
                    Tab.TALK.name -> TalkScreen(onOnlineChange = setOnline, onAddContact = onAddContact, onOpenSettings = { tab = Tab.SETTINGS })
                    Tab.CHAT.name -> ChatScreen()
                    Tab.HISTORY.name -> HistoryScreen()
                    Tab.CONTACTS.name -> ContactsScreen(onAddContact = onAddContact, onShowMyCode = { overlay = "mycode" }, onDiscover = { overlay = "discover" }, onOpenTalk = { tab = Tab.TALK })
                    else -> SettingsScreen(onOpenAbout = { overlay = "about" })
                }
            }
            }
          }
        }
    }
}

/** Title of the current tab on the left, this phone's avatar on the right (opens the profile). */
@Composable
private fun AppTopBar(title: String, deviceName: String, onProfile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Spacing.screen),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.profile_open), onClick = onProfile),
            contentAlignment = Alignment.Center
        ) { PeerAvatar(deviceName, size = 36, keyHex = pro.devapp.walkietalkiek.ui.components.ME_KEY) }
    }
}

@Composable
private fun WithBackBar(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

private fun noticeText(context: Context, notice: LinkNotice, port: Int): String = when (notice) {
    is LinkNotice.FloorFailed -> context.getString(
        when (notice.reason) {
            FloorFailure.BUSY -> R.string.notice_busy
            FloorFailure.COLLISION_LOST -> R.string.notice_collision
            FloorFailure.TIMEOUT -> R.string.notice_timeout
            FloorFailure.NOT_CONNECTED -> R.string.notice_not_connected
            FloorFailure.MAX_TALK_TIME -> R.string.notice_max_talk
        }
    )
    is LinkNotice.Paired -> context.getString(R.string.notice_paired, notice.name)
    is LinkNotice.RejectedPeer -> context.getString(R.string.notice_rejected_peer, notice.address)
    LinkNotice.RejectedByPeer -> context.getString(R.string.notice_rejected_by_peer)
    LinkNotice.EndSessionFirst -> context.getString(R.string.notice_end_session_first)
    is LinkNotice.CallEnded -> {
        val res = when (notice.outcome) {
            CallOutcome.DECLINED -> R.string.notice_call_declined
            CallOutcome.MISSED -> R.string.notice_call_missed
            CallOutcome.NO_ANSWER -> R.string.notice_call_no_answer
            CallOutcome.UNREACHABLE -> R.string.notice_call_unreachable
            CallOutcome.BUSY -> R.string.notice_call_busy
            CallOutcome.UNKNOWN_TO_PEER -> R.string.notice_call_unknown
            CallOutcome.ENDED_BY_PEER -> R.string.notice_call_ended
            CallOutcome.LOST -> R.string.notice_call_lost
        }
        context.getString(res, notice.name)
    }
    is LinkNotice.RemovedByPeer -> context.getString(R.string.notice_removed_by_peer, notice.name)
    LinkNotice.PortInUse -> context.getString(R.string.notice_port_in_use, port)
    LinkNotice.NotConnected -> context.getString(R.string.notice_not_connected)
    LinkNotice.ChatNotSecure -> context.getString(R.string.notice_chat_not_secure)
}

// ---------------------------------------------------------------------- permissions

private fun hasMic(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Microphone permission state, re-checked whenever the app resumes (e.g. back from Settings). */
@Composable
private fun rememberMicPermission(): androidx.compose.runtime.MutableState<Boolean> {
    val context = LocalContext.current
    val granted = remember { mutableStateOf(hasMic(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted.value = hasMic(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return granted
}

@Composable
private fun PermissionScreen(onGranted: () -> Unit) {
    val context = LocalContext.current
    var deniedPermanently by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasMic(context)) {
            onGranted()
        } else {
            val activity = context.findActivity()
            deniedPermanently = activity != null &&
                !activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        Spacer(Modifier.size(24.dp))
        Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.size(12.dp))
        Text(
            stringResource(if (deniedPermanently) R.string.perm_denied_body else R.string.perm_body),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.size(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (deniedPermanently) {
                Button(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }) { Text(stringResource(R.string.perm_open_settings)) }
            } else {
                Button(onClick = {
                    val permissions = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    launcher.launch(permissions.toTypedArray())
                }) { Text(stringResource(R.string.perm_grant)) }
            }
        }
    }
}

// ---------------------------------------------------------------------- system bars

@Composable
private fun SystemBars(darkTheme: Boolean) {
    val view = LocalView.current
    val background = MaterialTheme.colorScheme.background
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        // Behind the (transparent, edge-to-edge) bars; also what shows before Compose draws.
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
