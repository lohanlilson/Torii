package tachiyomi.presentation.core.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Torii: the app's own line icons, drawn on a 24 grid with round strokes, so the screens don't look like any other
 * reader. Tint them with `Icon(tint = …)`.
 */
object ToriiIcons {

    val Shelf by lazy { icon("Shelf", "M4 4v16M9 4v16M14 6l4 14M4 20h16") }
    val Bell by lazy { icon("Bell", "M6 9a6 6 0 0 1 12 0c0 6 2 7 2 7H4s2-1 2-7", "M10 20a2 2 0 0 0 4 0") }
    val Compass by lazy { icon("Compass", circle(12f, 12f, 9f), "M15.5 8.5l-2 5-5 2 2-5z") }
    val User by lazy { icon("User", circle(12f, 8f, 4f), "M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6") }
    val Search by lazy { icon("Search", circle(11f, 11f, 7f), "M20 20l-4-4") }
    val Filter by lazy { icon("Filter", "M4 6h16M7 12h10M10 18h4") }
    val Play by lazy { icon("Play", "M7 5l12 7-12 7z") }
    val Back by lazy { icon("Back", "M15 5l-7 7 7 7") }
    val Download by lazy { icon("Download", "M12 4v11M7 10l5 5 5-5M5 20h14") }
    val Heart by lazy { icon("Heart", "M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.5A4 4 0 0 1 19 10c0 5.5-7 10-7 10z") }
    val HeartFilled by lazy {
        icon("HeartFilled", "M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.5A4 4 0 0 1 19 10c0 5.5-7 10-7 10z", filled = true)
    }
    val Torii by lazy { icon("Torii", "M3 5c4 1 14 1 18 0M5 9h14M7 5v15M17 5v15M12 9v3") }
    /** The gate of the logo, filled, with its feet at the bottom edge so it stands on a shelf. */
    val Gate by lazy {
        icon(
            "Gate",
            "M0.00,7.15 Q12.00,4.62 24.00,7.15 L23.54,9.23 Q12.00,7.15 0.46,9.23Z" +
                " M2.31,9.23 L21.69,9.23 L21.69,10.38 L2.31,10.38Z" +
                " M2.77,12.23 L21.23,12.23 L21.23,13.62 L2.77,13.62Z" +
                " M5.77,10.38 L7.85,10.38 L8.08,24.00 L5.54,24.00Z" +
                " M16.15,10.38 L18.23,10.38 L18.46,24.00 L15.92,24.00Z" +
                " M11.08,10.38 L12.92,10.38 L12.92,12.23 L11.08,12.23Z",
            filled = true,
            outlined = false,
        )
    }
    val Check by lazy { icon("Check", "M5 12l5 5 9-10") }
    val Book by lazy { icon("Book", "M4 5a2 2 0 0 1 2-2h13v16H6a2 2 0 0 0-2 2z", "M4 19V5") }
    val Globe by lazy {
        icon("Globe", circle(12f, 12f, 9f), "M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18")
    }
    val Sync by lazy { icon("Sync", "M4 12a8 8 0 0 1 14-5l2 2M20 12a8 8 0 0 1-14 5l-2-2", "M20 4v5h-5M4 20v-5h5") }
    val Pen by lazy { icon("Pen", "M4 20l4-1 11-11-3-3L5 16z") }
    val Clock by lazy { icon("Clock", circle(12f, 12f, 9f), "M12 7v5l3 2") }
    val Bookmark by lazy { icon("Bookmark", "M6 4h12v16l-6-4-6 4z") }
    val Tag by lazy { icon("Tag", "M3 12V4h8l10 10-8 8z", circle(7.5f, 7.5f, 1.2f)) }
    val Sliders by lazy { icon("Sliders", "M4 7h10M18 7h2M4 17h4M12 17h8", circle(16f, 7f, 2f), circle(10f, 17f, 2f)) }
    val Brush by lazy { icon("Brush", "M19 3l2 2-9 9-2-2z", "M10 12c-3 0-5 2-5 5 0 1-1 2-2 2 3 2 9 1 9-4") }
    val OpenBook by lazy {
        icon("OpenBook", "M3 5c3-1 6-1 9 1 3-2 6-2 9-1v14c-3-1-6-1-9 1-3-2-6-2-9-1z", "M12 6v14")
    }
    val Shield by lazy { icon("Shield", "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z") }
    val Box by lazy { icon("Box", "M4 7l8-4 8 4v10l-8 4-8-4z", "M4 7l8 4 8-4M12 11v10") }
    val Code by lazy { icon("Code", "M8 7l-5 5 5 5M16 7l5 5-5 5M14 4l-4 16") }
    val Info by lazy { icon("Info", circle(12f, 12f, 9f), "M12 11v6M12 7.5v.5") }
    val Help by lazy {
        icon("Help", circle(12f, 12f, 9f), "M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17.5v.5")
    }
    val Chart by lazy { icon("Chart", "M4 20h16M7 20v-6M12 20V8M17 20V10") }
    val Mask by lazy { icon("Mask", "M3 9c3-2 15-2 18 0-1 6-4 7-6 6l-3-2-3 2c-2 1-5 0-6-6z") }
    val Offline by lazy { icon("Offline", "M7 18h10a4 4 0 0 0 0-8 6 6 0 0 0-11-1 4 4 0 0 0 1 9z", "M3 3l18 18") }
    val Pause by lazy { icon("Pause", "M8 5v14M16 5v14") }
    val Moon by lazy { icon("Moon", "M20 14a8 8 0 1 1-10-10 6 6 0 0 0 10 10z") }
    val Chevron by lazy { icon("Chevron", "M9 5l7 7-7 7") }

    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun icon(name: String, vararg paths: String, filled: Boolean = false, outlined: Boolean = true): ImageVector =
        ImageVector.Builder(
            name = "Torii.$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            paths.forEach { path ->
                addPath(
                    pathData = addPathNodes(path),
                    fill = if (filled) SolidColor(Color.Black) else null,
                    stroke = if (outlined) SolidColor(Color.Black) else null,
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
