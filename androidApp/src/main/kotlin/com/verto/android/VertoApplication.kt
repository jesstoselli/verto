package com.verto.android

import android.app.Application
import com.verto.data.db.vertoDatabase
import com.verto.data.remote.TokenStore
import com.verto.data.remote.vertoHttpClient
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.settings.SettingsStore
import com.verto.data.sync.SyncScheduler
import com.verto.ui.di.vertoModule
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class VertoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val koin = startKoin {
            androidContext(this@VertoApplication)
            modules(
                module {
                    single { vertoDatabase(androidContext()) }
                    single<TokenStore> { PrefsTokenStore(androidContext()) }
                    single<SettingsStore> { PrefsSettingsStore(androidContext()) }
                    single { vertoHttpClient(OkHttp.create()) }
                },
                vertoModule,
            )
        }.koin
        // Blocks on purpose: a save clears the pin flag, so the move to dates must finish before she can edit.
        // It is a one-shot over a handful of rows behind a flag; later launches cost one key lookup.
        runBlocking { koin.get<LegacyTaskMigration>().run() }
        koin.get<SyncScheduler>().start()
        SyncWorker.schedule(this)
    }
}
