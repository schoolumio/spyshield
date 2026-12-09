package io.spyshield.app.di

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.spyshield.app.BuildConfig
import io.spyshield.app.CrashReporter
import io.spyshield.app.actions.PrivacyActions
import io.spyshield.app.billing.BillingRepository
import io.spyshield.app.data.IncidentDao
import io.spyshield.app.data.IncidentRepository
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.data.SpyShieldDatabase
import io.spyshield.app.network.ApiClient
import io.spyshield.app.network.AuthStore
import io.spyshield.app.notify.AlertNotifier
import io.spyshield.app.protection.ProtectionCoordinator
import io.spyshield.app.security.DatabaseKeyProvider
import io.spyshield.app.security.KeystoreSecretCodec
import io.spyshield.app.security.SecretCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton fun codec(): SecretCodec = KeystoreSecretCodec()

    @Provides @Singleton fun database(@ApplicationContext c: Context, codec: SecretCodec): SpyShieldDatabase {
        val pass = DatabaseKeyProvider(File(c.filesDir, "db.key"), codec).passphrase()
        return Room.databaseBuilder(c, SpyShieldDatabase::class.java, "spyshield.db")
            .openHelperFactory(SupportOpenHelperFactory(pass)) // SQLCipher: database file is encrypted at rest
            .build()
    }

    @Provides fun incidentDao(db: SpyShieldDatabase): IncidentDao = db.incidents()

    @Provides @Singleton fun settingsStore(@ApplicationContext c: Context): DataStore<Preferences> = SettingsRepository.storeFor(c)

    @Provides @Singleton fun alertNotifier(@ApplicationContext c: Context) = AlertNotifier(c)

    @Provides @Singleton fun coordinator(
        settings: SettingsRepository, incidents: IncidentRepository, notifier: AlertNotifier,
    ): ProtectionCoordinator {
        // The detection engine is not thread-safe: confine it to one thread.
        val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it, "spyshield-engine") }.asCoroutineDispatcher())
        return ProtectionCoordinator(
            scope, settings, incidents, notifier, Build.VERSION.SDK_INT,
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        )
    }

    @Provides @Singleton fun actions(@ApplicationContext c: Context) = PrivacyActions(c)
    @Provides @Singleton fun authStore(@ApplicationContext c: Context, codec: SecretCodec) = AuthStore(c, codec)
    @Provides @Singleton fun api(store: AuthStore) = ApiClient(BuildConfig.BACKEND_URL, store, pins = BuildConfig.TLS_PINS.split(',').filter { it.isNotBlank() })
    @Provides @Singleton fun crash(@ApplicationContext c: Context) = CrashReporter(c)
    @Provides @Singleton fun billing(@ApplicationContext c: Context, settings: SettingsRepository, api: ApiClient) =
        BillingRepository(c, BuildConfig.PREMIUM_PRODUCT_IDS.split(','), settings, api)
}

