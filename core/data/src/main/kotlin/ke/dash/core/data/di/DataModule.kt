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
import ke.dash.core.data.BuildConfig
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
import ke.dash.core.data.maps.FakeRouteService
import ke.dash.core.data.maps.OsrmRouteService
import ke.dash.core.data.maps.places.OfflineGeocoder
import ke.dash.core.data.maps.places.OfflinePlaceSearch
import ke.dash.core.data.maps.places.DataStoreRecentPlaces
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.DataStoreSavedPlaces
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.data.safety.DataStoreEmergencyContacts
import ke.dash.core.data.safety.EmergencyContactsRepository
import ke.dash.core.data.profile.FileProfilePhoto
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.trip.FakeTripRepository
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.maps.Geocoder
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.maps.RouteService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Provider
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
    /** Murang'a places bundled in the app (OpenStreetMap + Overture), searched offline. */
    @Binds abstract fun placeSearch(impl: OfflinePlaceSearch): PlaceSearch
    @Binds abstract fun geocoder(impl: OfflineGeocoder): Geocoder
    @Binds abstract fun recentPlaces(impl: DataStoreRecentPlaces): RecentPlacesRepository
    @Binds abstract fun savedPlaces(impl: DataStoreSavedPlaces): SavedPlacesRepository
    @Binds abstract fun emergencyContacts(impl: DataStoreEmergencyContacts): EmergencyContactsRepository
    @Binds abstract fun profilePhoto(impl: FileProfilePhoto): ProfilePhotoRepository

    // Swap for the real implementation once the backend exists.
    @Binds abstract fun tripRepository(impl: FakeTripRepository): TripRepository
}

@Module
@InstallIn(SingletonComponent::class)
object DataProviders {
    @Provides @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    /** Real road routes when OSRM_BASE_URL is set in local.properties; the offline fake otherwise. */
    @Provides @Singleton
    fun routeService(osrm: Provider<OsrmRouteService>, fake: Provider<FakeRouteService>): RouteService =
        if (BuildConfig.OSRM_BASE_URL.isBlank()) fake.get() else osrm.get()

    @Provides @Singleton
    fun sessionDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("dash_session") }
}
