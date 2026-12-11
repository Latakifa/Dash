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
import ke.dash.core.data.supabase.HttpSupabaseAuthApi
import ke.dash.core.data.supabase.SupabaseAuthApi
import ke.dash.core.data.supabase.SupabaseAuthRepository
import ke.dash.core.data.supabase.SupabaseConfig
import ke.dash.core.data.supabase.SessionProvider
import ke.dash.core.data.supabase.SupabaseProfileRepository
import ke.dash.core.data.supabase.SyncedProfilePhoto
import ke.dash.core.data.profile.LocalProfileRepository
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.FileProfilePhoto
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.supabase.RestTripsApi
import ke.dash.core.data.supabase.SupabaseTripRepository
import ke.dash.core.data.supabase.TripsApi
import ke.dash.core.data.supabase.realtime.RealtimeChannels
import ke.dash.core.data.supabase.realtime.SupabaseRealtime
import ke.dash.core.data.trip.ClosedTrips
import ke.dash.core.data.trip.FakeTripRepository
import ke.dash.core.data.trip.FareQuotes
import ke.dash.core.data.trip.LocalFareQuotes
import ke.dash.core.data.trip.PrefsClosedTrips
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
    @Binds abstract fun supabaseAuthApi(impl: HttpSupabaseAuthApi): SupabaseAuthApi
    /** Only used by the Supabase classes, which exist only when Supabase is set up. */
    @Binds abstract fun sessionProvider(impl: SupabaseAuthRepository): SessionProvider
    @Binds abstract fun tripsApi(impl: RestTripsApi): TripsApi
    @Binds abstract fun realtimeChannels(impl: SupabaseRealtime): RealtimeChannels
    @Binds abstract fun closedTrips(impl: PrefsClosedTrips): ClosedTrips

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

    /** Supabase phone sign-in when SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY are set; the fake otherwise. */
    @Provides @Singleton
    fun authRepository(supabase: Provider<SupabaseAuthRepository>, fake: Provider<FakeAuthRepository>): AuthRepository =
        if (SupabaseConfig.fromBuildConfig == null) fake.get() else supabase.get()

    /** Name and phone from the server when Supabase is set up; on the phone only otherwise. */
    @Provides @Singleton
    fun profileRepository(supabase: Provider<SupabaseProfileRepository>, local: Provider<LocalProfileRepository>): ProfileRepository =
        if (SupabaseConfig.fromBuildConfig == null) local.get() else supabase.get()

    /** The photo is kept on the phone either way; with Supabase it is also uploaded for riders to see. */
    @Provides @Singleton
    fun profilePhoto(synced: Provider<SyncedProfilePhoto>, local: Provider<FileProfilePhoto>): ProfilePhotoRepository =
        if (SupabaseConfig.fromBuildConfig == null) local.get() else synced.get()

    /** Real rides on the Dash backend when Supabase is set up; the simulated ride otherwise. */
    @Provides @Singleton
    fun tripRepository(supabase: Provider<SupabaseTripRepository>, fake: Provider<FakeTripRepository>): TripRepository =
        if (SupabaseConfig.fromBuildConfig == null) fake.get() else supabase.get()

    /** Fares priced by the server when Supabase is set up; on the phone otherwise. */
    @Provides @Singleton
    fun fareQuotes(supabase: Provider<SupabaseTripRepository>, local: Provider<LocalFareQuotes>): FareQuotes =
        if (SupabaseConfig.fromBuildConfig == null) local.get() else supabase.get()

    @Provides @Singleton
    fun sessionDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("dash_session") }
}
