package ke.dash.core.data.maps.places

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedPlacesTest {
    private fun place(name: String) = Place(name, name, "", GeoPoint(-0.72, 37.15))
    private fun saved(id: String, kind: SavedKind, name: String = id) = SavedPlace(id, kind, name, place(name))

    @Test fun homeAndWorkComeFirstAndThereIsOnlyOneOfEach() {
        var list = emptyList<SavedPlace>()
        list = DataStoreSavedPlaces.upsert(list, saved("church", SavedKind.Other))
        list = DataStoreSavedPlaces.upsert(list, saved("work1", SavedKind.Work))
        list = DataStoreSavedPlaces.upsert(list, saved("home1", SavedKind.Home))
        list = DataStoreSavedPlaces.upsert(list, saved("home2", SavedKind.Home))
        assertEquals(listOf("home2", "work1", "church"), list.map { it.id })
    }

    @Test fun savingWithAnIdEditsInPlace() {
        val list = listOf(saved("a", SavedKind.Other, "Mum"), saved("b", SavedKind.Other, "Church"))
        val edited = DataStoreSavedPlaces.upsert(list, saved("a", SavedKind.Other, "Mum's place"))
        assertEquals(listOf("b", "a"), edited.map { it.id })
        assertEquals("Mum's place", edited.last().label)
    }

    @Test fun othersAreCapped() {
        var list = emptyList<SavedPlace>()
        repeat(25) { list = DataStoreSavedPlaces.upsert(list, saved("o$it", SavedKind.Other)) }
        assertEquals(DataStoreSavedPlaces.MAX_OTHERS, list.size)
        assertEquals("o24", list.last().id)
    }

    @Test fun labelsAreCleaned() {
        assertEquals("Home", DataStoreSavedPlaces.cleanLabel(SavedKind.Home, "my house", place("Kahuro")))
        assertEquals("Kahuro", DataStoreSavedPlaces.cleanLabel(SavedKind.Other, "   ", place("Kahuro")))
        assertEquals(40, DataStoreSavedPlaces.cleanLabel(SavedKind.Other, "x".repeat(60), place("K")).length)
    }
}
