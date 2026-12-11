package ke.dash.core.model

/** A place the customer named: their Home, their Work, or any other ("Mum's place"). */
data class SavedPlace(
    val id: String,
    val kind: SavedKind,
    /** "Home", "Work", or the name the customer gave. */
    val label: String,
    val place: Place,
)

enum class SavedKind { Home, Work, Other }
