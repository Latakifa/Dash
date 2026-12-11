package ke.dash.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Dash's own line icons (stroke only), for shapes the Material core icon set doesn't have.
 * Use with `Icon(...)`: the tint recolours the stroke. Built lazily, once.
 */
object DashIcons {
    val Boda: ImageVector by lazy {
        strokeIcon(
            name = "Boda", width = 40f, height = 32f, strokeWidth = 2.4f,
            paths = listOf(
                circle(8f, 23f, 6f),
                circle(32f, 23f, 6f),
                "M8 23h9l6-9h6l3 9",
                "M23 14l-3-5h-5",
                "M29 14l-2-5h4",
            ),
        )
    }

    val Parcel: ImageVector by lazy {
        strokeIcon("Parcel", paths = listOf("M21 8 12 3 3 8v8l9 5 9-5z", "M3 8l9 5 9-5", "M12 13v8"))
    }

    val Cab: ImageVector by lazy {
        strokeIcon(
            name = "Cab", width = 34f, height = 26f,
            paths = listOf("M3 18v-5l4-7h18l5 7v5z", "M7 13h20", circle(9f, 19f, 3f), circle(25f, 19f, 3f)),
        )
    }

    val CabXl: ImageVector by lazy {
        strokeIcon(
            name = "CabXl", width = 38f, height = 26f,
            paths = listOf("M2 18v-6l4-8h24l6 8v6z", "M6 12h28M17 4v8", circle(9f, 19f, 3f), circle(29f, 19f, 3f)),
        )
    }

    val Clock: ImageVector by lazy {
        strokeIcon("Clock", paths = listOf(circle(12f, 12f, 9f), "M12 7v5l3 2"))
    }

    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar", paths = listOf("M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M3 10h18M8 3v4M16 3v4"))
    }

    /** Bottom bar: Services. */
    val Grid: ImageVector by lazy {
        strokeIcon(
            "Grid",
            paths = listOf(
                "M5.5 4h3A1.5 1.5 0 0 1 10 5.5v3A1.5 1.5 0 0 1 8.5 10h-3A1.5 1.5 0 0 1 4 8.5v-3A1.5 1.5 0 0 1 5.5 4z",
                "M15.5 4h3A1.5 1.5 0 0 1 20 5.5v3A1.5 1.5 0 0 1 18.5 10h-3A1.5 1.5 0 0 1 14 8.5v-3A1.5 1.5 0 0 1 15.5 4z",
                "M5.5 14h3A1.5 1.5 0 0 1 10 15.5v3A1.5 1.5 0 0 1 8.5 20h-3A1.5 1.5 0 0 1 4 18.5v-3A1.5 1.5 0 0 1 5.5 14z",
                "M15.5 14h3A1.5 1.5 0 0 1 20 15.5v3A1.5 1.5 0 0 1 18.5 20h-3A1.5 1.5 0 0 1 14 18.5v-3A1.5 1.5 0 0 1 15.5 14z",
            ),
        )
    }

    /** Bottom bar: Activity. */
    val Receipt: ImageVector by lazy {
        strokeIcon("Receipt", paths = listOf("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M9 8h6M9 12h6M9 16h3"))
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield", paths = listOf("M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z", "M9 12l2 2 4-4"))
    }

    val House: ImageVector by lazy {
        strokeIcon("House", paths = listOf("M3 11 12 3l9 8", "M5 10v10h14V10", "M10 20v-6h4v6"))
    }

    val Briefcase: ImageVector by lazy {
        strokeIcon("Briefcase", paths = listOf("M5 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", "M9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2"))
    }

    val Pin: ImageVector by lazy {
        strokeIcon("Pin", paths = listOf("M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11z", circle(12f, 10f, 2.5f)))
    }

    val Wallet: ImageVector by lazy {
        strokeIcon("Wallet", paths = listOf("M5 6h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "M3 10h18M16 15h2"))
    }

    val Tag: ImageVector by lazy {
        strokeIcon("Tag", paths = listOf("M20 12 12 20 4 12V4h8z", circle(8.5f, 8.5f, 1.5f)))
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe", paths = listOf(circle(12f, 12f, 9f), "M3 12h18", "M12 3a14 14 0 0 1 0 18", "M12 3a14 14 0 0 0 0 18"))
    }

    val Contacts: ImageVector by lazy {
        strokeIcon("Contacts", paths = listOf(circle(10f, 8f, 4f), "M2 21a8 8 0 0 1 16 0", "M19 5v6M16 8h6"))
    }

    val Help: ImageVector by lazy {
        strokeIcon("Help", paths = listOf(circle(12f, 12f, 9f), "M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14", "M12 17h.01"))
    }
}

private fun strokeIcon(
    name: String,
    paths: List<String>,
    width: Float = 24f,
    height: Float = 24f,
    strokeWidth: Float = 1.8f,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = width.dp,
    defaultHeight = height.dp,
    viewportWidth = width,
    viewportHeight = height,
).apply {
    paths.forEach { d ->
        addPath(
            pathData = addPathNodes(d),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()

/** A full circle as two arcs, in SVG path syntax. */
private fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"
