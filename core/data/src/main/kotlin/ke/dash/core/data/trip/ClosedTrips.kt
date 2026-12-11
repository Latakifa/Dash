package ke.dash.core.data.trip

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rides the customer has already closed on this phone (finished, or skipped the rating). The
 * server offers a completed, unrated ride again for two hours; these aren't shown again.
 */
interface ClosedTrips {
    operator fun contains(tripId: String): Boolean
    fun add(tripId: String)
    fun clear()
}

@Singleton
class PrefsClosedTrips internal constructor(private val prefs: SharedPreferences) : ClosedTrips {

    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    private fun ids(): List<String> = prefs.getString(KEY, null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    override fun contains(tripId: String): Boolean = tripId in ids()

    override fun add(tripId: String) {
        if (tripId.contains(',')) return
        val kept = (ids().filterNot { it == tripId } + tripId).takeLast(MAX)
        prefs.edit().putString(KEY, kept.joinToString(",")).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val PREFS = "dash_trips"
        const val KEY = "closed"
        const val MAX = 20
    }
}
