package ke.dash.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ke.dash.core.data.auth.AndroidBase64Codec
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.Base64Codec
import ke.dash.core.data.auth.EncryptedTokenStore
import ke.dash.core.data.auth.FakeAuthRepository
import ke.dash.core.data.auth.TinkTokenCipher
import ke.dash.core.data.auth.TokenCipher
import ke.dash.core.data.auth.TokenStore
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.location.PlatformLocationRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindings {
    // Swap for the real implementation once the backend exists.
    @Binds @Singleton
    abstract fun authRepository(impl: FakeAuthRepository): AuthRepository

    @Binds abstract fun tokenStore(impl: EncryptedTokenStore): TokenStore
    @Binds abstract fun tokenCipher(impl: TinkTokenCipher): TokenCipher
    @Binds abstract fun base64Codec(impl: AndroidBase64Codec): Base64Codec
    @Binds abstract fun locationRepository(impl: PlatformLocationRepository): LocationRepository
}

@Module
@InstallIn(SingletonComponent::class)
object DataProviders {
    @Provides @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides @Singleton
    fun sessionDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("dash_session") }
}
