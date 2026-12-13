package pro.devapp.walkietalkiek.ui

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.link.LinkRepository

/** App-level state: which top-level screen to show, online intent, one-off notices. */
class MainViewModel(
    private val repository: LinkRepository,
    settingsRepository: AppSettingsRepository
) : ViewModel() {
    val settings = settingsRepository.settings
    val online = repository.online
    val peer = repository.peer
    val deviceName = repository.deviceName
    val notices = repository.notices
    val unread = repository.unreadCount
    val onboardingDone = repository.onboardingDone
    val port: Int get() = repository.port

    /** The master switch. Persisted: "off" stays off across restarts. */
    val wantOnline: StateFlow<Boolean> = repository.enabled

    fun setWantOnline(value: Boolean) = repository.setEnabled(value)
}
