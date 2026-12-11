package ke.dash.core.data.maps.places

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.distanceMetersTo
import kotlinx.serialization.Serializable
import java.text.Normalizer

/** One file of bundled places (assets/places/). Each source stays in its own file, as their licences need. */
@Serializable
internal data class PlaceFile(
    val source: String,
    val license: String,
    val attribution: String,
    val places: List<PlaceEntry>,
)

@Serializable
internal data class PlaceEntry(
    val id: String,
    val name: String,
    val group: String,
    val lat: Double,
    val lon: Double,
)

/**
 * In-memory search over the bundled Murang'a places (about 1,200). Pure Kotlin, so it is unit-tested
 * without Android. Built once, then every search is a quick scan with no allocation-heavy work.
 *
 * - "Muranga", "Murang'a" and "MURANG'A" match; so do partial words ("kang" → Kangema) and one typo.
 * - Words for a kind of place ("hospital", "shule", "soko", "stage") find places of that group.
 * - Ranking: how well the words match, then distance from [search]'s `near` point.
 * - A name that occurs more than once ("Rubis", "Shell") gets its area: "Rubis · Kenol".
 */
internal class PlaceIndex(entries: List<PlaceEntry>) {

    private class Indexed(
        val place: Place,
        val group: String,
        val tokens: List<String>,
        val nameKey: String,
    )

    private val settlements: List<PlaceEntry>
    private val items: List<Indexed>

    init {
        val unique = dropDuplicates(entries)
        settlements = unique.filter { it.group == GROUP_SETTLEMENT }
        val areas = unique.associate { e ->
            val point = GeoPoint(e.lat, e.lon)
            e.id to if (e.group == GROUP_SETTLEMENT) null else nearestSettlement(point, exclude = e.id)
        }
        // Repeated names get their area ("Rubis · Kenol"); if that still repeats, the distance too.
        val repeated = unique.groupingBy { normalize(it.name) }.eachCount().filterValues { it > 1 }.keys
        val labels = unique.associate { e ->
            val area = areas[e.id]
            e.id to if (normalize(e.name) in repeated && area != null) "${e.name.trim()} · ${area.name.trim()}" else e.name.trim()
        }
        val clashing = labels.values.groupingBy { normalize(it) }.eachCount().filterValues { it > 1 }.keys
        items = unique.map { e ->
            val point = GeoPoint(e.lat, e.lon)
            val area = areas[e.id]
            val areaName = area?.name?.trim()
            var shownName = labels.getValue(e.id)
            if (normalize(shownName) in clashing && area != null) {
                val km = GeoPoint(area.lat, area.lon).distanceMetersTo(point) / 1000.0
                shownName = "${e.name.trim()} · %.1f km from %s".format(java.util.Locale.ROOT, km, areaName)
            }
            val address = when {
                e.group == GROUP_SETTLEMENT -> "Town or village"
                areaName != null -> "${e.group} · near $areaName"
                else -> e.group
            }
            Indexed(
                place = Place(e.id, shownName, address, point),
                group = e.group,
                tokens = (tokenize(e.name) + tokenize(areaName.orEmpty())).distinct(),
                nameKey = normalize(e.name),
            )
        }
    }

    val size: Int get() = items.size

    fun search(query: String, near: GeoPoint, limit: Int = MAX_RESULTS): List<Place> {
        val words = tokenize(query)
        if (words.isEmpty()) return suggestions(near, limit)
        val queryKey = normalize(query)
        return items.asSequence()
            .mapNotNull { item -> score(item, words, queryKey)?.let { it to item } }
            .sortedWith(
                compareByDescending<Pair<Int, Indexed>> { it.first }
                    .thenBy { it.second.place.location.distanceMetersTo(near) },
            )
            .take(limit)
            .map { it.second.place }
            .toList()
    }

    /** With no words: useful places nearest to [near] (no roads, buildings or farms). */
    private fun suggestions(near: GeoPoint, limit: Int): List<Place> = items.asSequence()
        .filter { it.group in SUGGESTED_GROUPS }
        .sortedBy { it.place.location.distanceMetersTo(near) }
        .take(limit)
        .map { it.place }
        .toList()

    /**
     * For a tapped point: the place right there, or "Near <village>".
     * Returns null when nothing we know is close.
     */
    fun reverse(point: GeoPoint): Place? {
        val spot = items.asSequence()
            .filter { it.group != GROUP_ROAD }
            .map { it to it.place.location.distanceMetersTo(point) }
            .filter { it.second <= SAME_SPOT_METERS }
            .minByOrNull { it.second }
        if (spot != null) return spot.first.place.copy(location = point)
        val town = nearestSettlement(point, exclude = null) ?: return null
        val km = GeoPoint(town.lat, town.lon).distanceMetersTo(point) / 1000.0
        if (km > NEAR_TOWN_KM) return null
        return Place("pin-${town.id}", "Near ${town.name.trim()}", "Pin on the map", point)
    }

    private fun nearestSettlement(point: GeoPoint, exclude: String?): PlaceEntry? =
        settlements.asSequence()
            .filter { it.id != exclude }
            .minByOrNull { GeoPoint(it.lat, it.lon).distanceMetersTo(point) }

    /** Null when some word matches nothing. Higher is better. */
    private fun score(item: Indexed, words: List<String>, queryKey: String): Int? {
        var total = 0
        for (word in words) {
            val best = item.tokens.maxOfOrNull { tokenScore(word, it) } ?: 0
            val groupHit = GROUP_WORDS[word]?.contains(item.group) == true
            if (best == 0 && !groupHit) return null
            total += if (groupHit) maxOf(best, 2) + 1 else best
        }
        if (item.nameKey == queryKey) total += if (item.group == GROUP_SETTLEMENT) 8 else 6
        else if (item.nameKey.startsWith(queryKey)) total += 3
        // Roads are where people ride, not where they wait: a place with the same name comes first.
        if (item.group == GROUP_ROAD) total -= 1
        return total
    }

    private fun tokenScore(word: String, token: String): Int = when {
        token == word -> 4
        word.length >= 2 && token.startsWith(word) -> 3
        word.length >= 4 && withinEdits(word, token.take(word.length + 1), if (word.length >= 7) 2 else 1) -> 1
        else -> 0
    }

    companion object {
        const val GROUP_SETTLEMENT = "Village & town"
        const val GROUP_ROAD = "Road"
        const val MAX_RESULTS = 20
        private const val SAME_SPOT_METERS = 60.0
        private const val NEAR_TOWN_KM = 5.0

        private val SUGGESTED_GROUPS = setOf(
            "Market", "Stage & transport", "Health", "School", "Village & town", "Fuel", "Bank & money",
            "Hotel & lodging", "Church & worship", "Shop", "Food & drink", "Government & police",
        )

        /** English, Swahili and common Kenyan words for kinds of places. "Hoteli" is an eatery in Kenya. */
        private val GROUP_WORDS: Map<String, Set<String>> = buildMap {
            fun add(group: String, vararg words: String) = words.forEach { put(it, (get(it) ?: emptySet()) + group) }
            add("Health", "hospital", "hospitali", "clinic", "kliniki", "dispensary", "health", "pharmacy", "chemist", "dawa", "daktari", "doctor", "dentist")
            add("School", "school", "shule", "college", "chuo", "university", "academy", "polytechnic")
            add("Church & worship", "church", "kanisa", "mosque", "msikiti", "worship", "cathedral", "parish")
            add("Hotel & lodging", "hotel", "lodge", "lodging", "guest", "gesti", "resort", "bnb")
            add("Food & drink", "restaurant", "hoteli", "cafe", "food", "chakula", "bar", "pub", "grill", "butchery")
            add("Fuel", "petrol", "fuel", "sheli", "garage", "diesel")
            add("Bank & money", "bank", "benki", "atm", "sacco", "mpesa", "money")
            add("Market", "market", "soko", "marikiti", "mall")
            add("Stage & transport", "stage", "steji", "stand", "matatu", "bus", "basi", "station")
            add("Government & police", "police", "polisi", "chief", "office", "ofisi", "court", "post", "county")
            add("Shop", "shop", "duka", "supermarket", "store", "hardware", "wholesale")
            add("Village & town", "town", "village", "mji", "kijiji", "centre", "center")
            add("Road", "road", "barabara", "street", "avenue")
        }

        /**
         * The same place can be in both sources, or twice in one (a point and an outline). Keeps the first
         * (OpenStreetMap is listed first) and drops later ones of the same kind with the same name close by.
         */
        internal fun dropDuplicates(entries: List<PlaceEntry>): List<PlaceEntry> {
            val kept = mutableListOf<PlaceEntry>()
            val byName = HashMap<String, MutableList<PlaceEntry>>()
            for (e in entries) {
                val key = normalize(e.name)
                if (key.isEmpty()) continue
                val radius = if (e.group == GROUP_SETTLEMENT) 2_000.0 else 300.0
                val here = GeoPoint(e.lat, e.lon)
                val twins = byName.getOrPut(key) { mutableListOf() }
                if (twins.any { it.group == e.group && GeoPoint(it.lat, it.lon).distanceMetersTo(here) <= radius }) continue
                twins += e
                kept += e
            }
            return kept
        }

        /** Lower case, no accents or apostrophes, words split on anything that isn't a letter or digit. */
        fun normalize(text: String): String {
            val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return plain.lowercase()
                .replace(Regex("['’`]"), "")
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
        }

        fun tokenize(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

        /** Levenshtein distance ≤ [max], stopping early. */
        fun withinEdits(a: String, b: String, max: Int): Boolean {
            if (kotlin.math.abs(a.length - b.length) > max) return false
            var prev = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val cur = IntArray(b.length + 1)
                cur[0] = i
                var rowMin = cur[0]
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                    rowMin = minOf(rowMin, cur[j])
                }
                if (rowMin > max) return false
                prev = cur
            }
            return prev[b.length] <= max
        }
    }
}
