package pro.devapp.walkietalkiek.di

import androidx.room.Room
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModelOf
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.core.diagnostics.DeviceLogStore
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.link.AudioRouteManager
import pro.devapp.walkietalkiek.link.AudioSecretStore
import pro.devapp.walkietalkiek.link.IdentityStore
import pro.devapp.walkietalkiek.link.LinkPreferences
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.link.VoicePlayer
import pro.devapp.walkietalkiek.link.NetworkMonitor
import pro.devapp.walkietalkiek.link.db.LinkDatabase
import pro.devapp.walkietalkiek.link.TonePlayer
import pro.devapp.walkietalkiek.service.NotificationController
import pro.devapp.walkietalkiek.ui.MainViewModel
import pro.devapp.walkietalkiek.ui.chat.ChatViewModel
import pro.devapp.walkietalkiek.ui.contacts.AddContactViewModel
import pro.devapp.walkietalkiek.ui.contacts.ContactsViewModel
import pro.devapp.walkietalkiek.ui.contacts.DiscoverViewModel
import pro.devapp.walkietalkiek.ui.onboarding.OnboardingViewModel
import pro.devapp.walkietalkiek.ui.history.HistoryViewModel
import pro.devapp.walkietalkiek.ui.profile.ProfileViewModel
import pro.devapp.walkietalkiek.ui.settings.SettingsViewModel
import pro.devapp.walkietalkiek.ui.talk.TalkViewModel

val appModule: Module = module {
    coreModule()
    linkModule()
    viewModels()
}

private fun Module.coreModule() {
    single { AppSettingsRepository(get()) }
    singleOf(::DeviceLogStore)
    singleOf(::NotificationController)
    singleOf(::NetBirdManager)
}

private fun Module.linkModule() {
    singleOf(::IdentityStore)
    singleOf(::LinkPreferences)
    singleOf(::AudioSecretStore)
    singleOf(::NetworkMonitor)
    singleOf(::TonePlayer)
    singleOf(::AudioRouteManager)
    single {
        Room.databaseBuilder(androidContext(), LinkDatabase::class.java, LinkDatabase.NAME)
            .addMigrations(LinkDatabase.MIGRATION_1_2, LinkDatabase.MIGRATION_2_3)
            .build()
    }
    single { pro.devapp.walkietalkiek.link.RecordingStore(java.io.File(androidContext().filesDir, "recordings")) }
    singleOf(::VoicePlayer)
    singleOf(::LinkRepository)
}

private fun Module.viewModels() {
    viewModelOf(::MainViewModel)
    viewModelOf(::AddContactViewModel)
    viewModelOf(::ContactsViewModel)
    viewModelOf(::DiscoverViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::TalkViewModel)
    viewModelOf(::ChatViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::ProfileViewModel)
    viewModelOf(::HistoryViewModel)
}
