package ke.dash.core.data.profile

import android.content.SharedPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonNameTest {
    @Test fun trimsAndSingleSpaces() = assertEquals("Wanjiku Kamau", PersonName.normalize("  Wanjiku   Kamau "))
    @Test fun keepsHyphensApostrophesAndDots() = assertEquals("Mary-Jane O'Neil Jr.", PersonName.normalize("Mary-Jane O'Neil Jr."))
    @Test fun acceptsLettersBeyondEnglish() = assertEquals("Zoë Achieng'", PersonName.normalize("Zoë Achieng'"))
    @Test fun refusesTooShortOrTooLong() {
        assertNull(PersonName.normalize("A"))
        assertNull(PersonName.normalize("a".repeat(PersonName.MAX_LENGTH + 1)))
    }
    @Test fun refusesDigitsSymbolsAndBlanks() {
        assertNull(PersonName.normalize("Agent 007"))
        assertNull(PersonName.normalize("<b>x</b>"))
        assertNull(PersonName.normalize("   "))
        assertNull(PersonName.normalize("--"))
    }
}

class LocalProfileRepositoryTest {
    private val prefs = MemoryPrefs()
    private val repo = LocalProfileRepository(ProfileCache(prefs))

    @Test fun newAccountIsKnownButIncomplete() = runTest {
        assertNull(repo.profile.value)
        assertTrue(repo.refresh())
        assertEquals(false, repo.profile.value!!.isComplete)
    }

    @Test fun savedNameSurvivesARestartAndClearsOnSignOut() = runTest {
        assertEquals(SaveResult.Saved, repo.setName(" Wanjiku  Kamau "))
        assertEquals("Wanjiku Kamau", LocalProfileRepository(ProfileCache(prefs)).profile.value!!.fullName)
        repo.clearLocal()
        assertNull(LocalProfileRepository(ProfileCache(prefs)).profile.value)
    }

    @Test fun invalidNameIsNotSaved() = runTest {
        assertEquals(SaveResult.Invalid, repo.setName("x"))
        assertNull(repo.profile.value)
    }
}

/** In-memory SharedPreferences for JVM tests (strings only, which is all ProfileCache uses). */
class MemoryPrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
    override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
    override fun getInt(key: String, defValue: Int) = defValue
    override fun getLong(key: String, defValue: Long) = defValue
    override fun getFloat(key: String, defValue: Float) = defValue
    override fun getBoolean(key: String, defValue: Boolean) = defValue
    override fun contains(key: String) = key in values
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { changes[key] = values }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { removals += key }
        override fun clear() = apply { removals += values.keys }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            removals.forEach { values.remove(it) }
            values.putAll(changes)
        }
    }
}
