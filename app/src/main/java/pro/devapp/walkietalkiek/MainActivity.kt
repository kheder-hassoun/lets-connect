package pro.devapp.walkietalkiek

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import pro.devapp.walkietalkiek.ui.AppRoot

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_CHAT = "open_chat"

        /** Emits when a notification asks to show the chat. */
        val openChat = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_CHAT, false)) openChat.tryEmit(Unit)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_OPEN_CHAT, false) == true) openChat.tryEmit(Unit)
        setContent {
            AppRoot()
        }
    }
}
