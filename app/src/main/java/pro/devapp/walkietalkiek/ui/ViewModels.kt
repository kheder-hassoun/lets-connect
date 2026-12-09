package pro.devapp.walkietalkiek.ui

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val notices = repository.notices
    val port: Int get() = repository.port

    /** The user's choice; survives rotation, resets to "online" on a fresh process. */
    private val _wantOnline = MutableStateFlow(true)
    val wantOnline: StateFlow<Boolean> = _wantOnline.asStateFlow()

    fun setWantOnline(value: Boolean) {
        _wantOnline.value = value
    }
}
