package pro.devapp.walkietalkiek.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pro.devapp.walkietalkiek.core.settings.AppLanguage
import pro.devapp.walkietalkiek.core.settings.AppSettings
import pro.devapp.walkietalkiek.core.settings.ThemeColor
import pro.devapp.walkietalkiek.core.settings.ThemeMode
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.engine.LinkStats
import pro.devapp.walkietalkiek.engine.PeerInfo
import pro.devapp.walkietalkiek.link.ChatMessage
import pro.devapp.walkietalkiek.link.LocalAddress
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.link.Transmission
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.ui.chat.ChatContent
import pro.devapp.walkietalkiek.ui.pair.PairContent
import pro.devapp.walkietalkiek.netbird.NetBirdState
import pro.devapp.walkietalkiek.ui.settings.NetBirdUi
import pro.devapp.walkietalkiek.ui.settings.SettingsActions
import pro.devapp.walkietalkiek.ui.settings.SettingsContent
import pro.devapp.walkietalkiek.ui.talk.TalkContent
import java.io.File

/**
 * Renders every screen in light/dark x English/Arabic to PNGs under app/build/screenshots,
 * so layout, contrast and right-to-left mirroring can be reviewed without a device.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ScreenshotTest(private val dark: Boolean, private val arabic: Boolean) {

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0} arabic={1}")
        fun params() = listOf(
            arrayOf(false, false), arrayOf(true, false),
            arrayOf(false, true), arrayOf(true, true)
        )
    }

    @get:Rule
    val rule = createComposeRule()

    private val settings = AppSettings(
        themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
        themeColor = ThemeColor.BLUE,
        appLanguage = if (arabic) AppLanguage.ARABIC else AppLanguage.ENGLISH
    )
    private val peerName = if (arabic) "هاتف ليلى" else "Layla's Pixel"
    private val key = ByteArray(32) { (it * 7).toByte() }
    private val peer = SavedPeer("100.64.12.7", 47100, "00".repeat(32), peerName)
    private fun connected(floor: FloorState) =
        LinkState.Connected(PeerInfo(key, peerName, "100.64.12.7"), 42, floor)
    private val stats = LinkStats(1840, 1722, 3, 3)

    private fun shoot(screen: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false // pulsing animations never go idle
        rule.setContent {
            AppEnvironment(settings) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(700)
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        val name = "${screen}_${if (dark) "dark" else "light"}_${if (arabic) "ar" else "en"}.png"
        File(dir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val latency: List<Long?> = listOf(40L, 44, 38, 52, 47, 60, 55, 49, 43, 41, 46, 70, 58, 52, 45, 42, 40, 44, 48, 51, 47, 43, 41, 45)

    private fun talk(state: LinkState, online: Boolean = true) = @Composable {
        TalkContent(
            state = state, peerName = peerName, online = online, speaker = true,
            maxTalkSeconds = settings.talkDurationSeconds, latency = latency,
            onOnlineChange = {}, onPress = {}, onRelease = {}, onSpeaker = {},
            nowProvider = { 10_000L }
        )
    }

    @Test fun talkIdle() = shoot("talk_idle", talk(connected(FloorState.Idle)))
    @Test fun talkTalking() = shoot("talk_talking", talk(connected(FloorState.Talking(1, 6_500))))
    @Test fun talkListening() = shoot("talk_listening", talk(connected(FloorState.Listening(1, 0))))
    @Test fun talkReconnecting() = shoot("talk_reconnecting", talk(LinkState.Reconnecting("100.64.12.7:47100", 3, 4000, "timeout"), online = false))

    @Test fun pairConnect() = shoot("pair_connect") {
        PairContent(
            state = LinkState.Waiting(false), online = true, peer = null, pairingMode = false,
            deviceName = "Samsung SM-A546B", fingerprint = "3f2a 91c0 77de 0b1e 55aa",
            addresses = listOf(LocalAddress("100.64.3.21", "wt0", true), LocalAddress("192.168.1.42", "wlan0", false)),
            onOnlineChange = {}, onConnect = { _, _ -> }, onCancel = {}, onPairingMode = {}, initialHost = "100.64.12.7"
        )
    }

    @Test fun pairWait() = shoot("pair_wait") {
        PairContent(
            state = LinkState.Waiting(true), online = true, peer = null, pairingMode = true,
            deviceName = "Samsung SM-A546B", fingerprint = "3f2a 91c0 77de 0b1e 55aa",
            addresses = listOf(LocalAddress("100.64.3.21", "wt0", true)),
            onOnlineChange = {}, onConnect = { _, _ -> }, onCancel = {}, onPairingMode = {}
        )
    }

    @Test fun chat() = shoot("chat") {
        val now = 1_700_000_000_000L
        ChatContent(
            messages = listOf(
                ChatMessage(1, if (arabic) "مرحبا، هل تسمعني؟" else "Hey, can you hear me?", false, now, ChatMessage.Status.DELIVERED),
                ChatMessage(2, if (arabic) "نعم، الصوت واضح جدًا" else "Loud and clear!", true, now + 60_000, ChatMessage.Status.RECEIVED),
                ChatMessage(3, if (arabic) "ممتاز، سأصل بعد عشر دقائق" else "Great, I'll be there in ten minutes", false, now + 120_000, ChatMessage.Status.SENDING),
                ChatMessage(4, if (arabic) "لم تصل" else "This one failed", false, now + 180_000, ChatMessage.Status.FAILED)
            ),
            state = connected(FloorState.Idle), peer = peer, onSend = { true }
        )
    }

    @Test fun settings() = shoot("settings") {
        SettingsContent(
            settings = settings, deviceName = "Samsung SM-A546B",
            peer = peer, netBird = NetBirdUi(true, NetBirdState.Online("100.104.194.36"), true),
            actions = object : SettingsActions {
                override fun setDeviceName(name: String) {}
                override fun forgetPeer() {}
                override fun setTalkSeconds(seconds: Int) {}
                override fun setTones(enabled: Boolean) {}
                override fun setThemeMode(mode: ThemeMode) {}
                override fun setThemeColor(color: ThemeColor) {}
                override fun setLanguage(language: AppLanguage) {}
                override fun shareLogs() {}
                override fun clearLogs() {}
                override fun openAbout() {}
            }
        )
    }

    @Test fun about() = shoot("about") { AboutContent() }
}
