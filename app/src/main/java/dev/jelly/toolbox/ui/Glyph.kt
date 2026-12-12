package dev.jelly.toolbox.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class Glyph(val path: String) {
    Controls("M3 7H6 M12 7H21 M3 17H12 M18 17H21 M6 7A3 3 0 1 0 12 7A3 3 0 1 0 6 7Z M12 17A3 3 0 1 0 18 17A3 3 0 1 0 12 17Z"),
    SideKey("M7 2.5H14Q17 2.5 17 5.5V18.5Q17 21.5 14 21.5H7Q4 21.5 4 18.5V5.5Q4 2.5 7 2.5Z M20.5 7.5V13 M9 18H12"),
    Desktop("M6 4H18Q21 4 21 7V13Q21 16 18 16H6Q3 16 3 13V7Q3 4 6 4Z M7 20H7.1 M11 20H13 M17 20H17.1"),
    Up("M5 4H19 M12 20V9 M6 15L12 9L18 15"),
    Layers("M3 7L12 2.5L21 7L12 11.5Z M3 12L12 16.5L21 12 M3 17L12 21.5L21 17"),
    Pulse("M2 12H7L10 4L14 20L17 12H22"),
    Theme("M12 2.75A9.25 9.25 0 1 0 12 21.25A9.25 9.25 0 1 0 12 2.75Z M12 6V18A6 6 0 0 0 12 6Z"),
    Help("M12 2.75A9.25 9.25 0 1 0 12 21.25A9.25 9.25 0 1 0 12 2.75Z M9.3 9A2.8 2.7 0 1 1 13.4 11.4Q12 12.2 12 13.6 M12 16.8V17"),
    Align("M4 4H20 M7 14L12 9L17 14 M12 10V20"),
    NoRefresh("M3 3L21 21 M9 4.6A8 8 0 0 1 20 11 M20 5V11H14 M4 19V13H10 M4 13A8 8 0 0 0 15.2 19.3"),
    Range("M4 7V5Q4 3 6 3H9 M15 3H18Q20 3 20 5V7 M4 17V19Q4 21 6 21H9 M15 21H18Q20 21 20 19V17 M8.5 12L12 8.5L15.5 12 M12 9V16"),
    Apps("M4 5.5Q4 4 5.5 4H9Q10.5 4 10.5 5.5V9Q10.5 10.5 9 10.5H5.5Q4 10.5 4 9Z M14 5.5Q14 4 15.5 4H19Q20.5 4 20.5 5.5V9Q20.5 10.5 19 10.5H15.5Q14 10.5 14 9Z M4 15Q4 13.5 5.5 13.5H9Q10.5 13.5 10.5 15V18.5Q10.5 20 9 20H5.5Q4 20 4 18.5Z M14 15Q14 13.5 15.5 13.5H19Q20.5 13.5 20.5 15V18.5Q20.5 20 19 20H15.5Q14 20 14 18.5Z"),
    Globe("M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3Z M3 12H21 M12 3C7 7 7 17 12 21C17 17 17 7 12 3Z"),
    Next("M9 6L15 12L9 18"),
    Info("M12 2.75A9.25 9.25 0 1 0 12 21.25A9.25 9.25 0 1 0 12 2.75Z M12 11V16 M12 7.4V7.6"),
    Cloud("M6 18A4.5 4.5 0 0 1 6 9A6.2 6.2 0 0 1 18 10A4 4 0 0 1 18 18Z"),
    Person("M12 3A4 4 0 1 0 12 11A4 4 0 1 0 12 3Z M4.5 20Q4.5 14 12 14Q19.5 14 19.5 20Z"),
    Restore("M3 5V11H9 M3.5 10A8.5 8.5 0 1 1 5.5 17 M12 8V12L15 14"),
    Refresh("M20 5V11H14 M4 19V13H10 M4 13A8 8 0 0 0 19 16 M20 11A8 8 0 0 0 5 8"),
    Import("M4 15V18Q4 20 6 20H18Q20 20 20 18V15 M12 3V15 M7.5 10.5L12 15L16.5 10.5"),
    Export("M4 15V18Q4 20 6 20H18Q20 20 20 18V15 M12 15V3 M7.5 7.5L12 3L16.5 7.5"),
    Delete("M4 6H20 M9 6V3H15V6 M6 6L7 19Q7 21 9 21H15Q17 21 17 19L18 6 M10 10V17 M14 10V17"),
    Shield("M12 2.5L20 6V11Q20 18 12 21.5Q4 18 4 11V6Z M8.5 12L11 14.5L15.5 10"),
    Check("M5 12L10 17L19 7"),
}

@Composable
internal fun Mark(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    label: String? = null,
) {
    val path = remember(glyph) { PathParser().parsePathString(glyph.path).toPath() }
    Canvas(modifier.size(24.dp).semantics { if (label != null) contentDescription = label }) {
        scale(size.minDimension / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
