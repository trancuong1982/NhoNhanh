package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF4B4FC4), onPrimary = Color.White, primaryContainer = Color(0xFFE6E7FA), onPrimaryContainer = Color(0xFF3A3EA8),
    secondaryContainer = Color(0xFFE6E7FA), onSecondaryContainer = Color(0xFF3A3EA8),
    tertiaryContainer = Color(0xFFFFEBD1), onTertiaryContainer = Color(0xFF6E3C00),
    background = Color(0xFFF3F3F8), onBackground = Color(0xFF14151C), surface = Color(0xFFF3F3F8), onSurface = Color(0xFF14151C),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFFAFAFD),
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color.White,
    surfaceVariant = Color(0xFFE9E9F1), onSurfaceVariant = Color(0xFF5D5F6E), outline = Color(0xFF8A8C9C), outlineVariant = Color(0xFFE2E2EB),
    error = Color(0xFFC4281C))
private val Dark = darkColorScheme(
    primary = Color(0xFFA9ADFF), onPrimary = Color(0xFF15163A), primaryContainer = Color(0xFF2B2D55), onPrimaryContainer = Color(0xFFC9CBFF),
    secondaryContainer = Color(0xFF2B2D55), onSecondaryContainer = Color(0xFFC9CBFF),
    tertiaryContainer = Color(0xFF46300F), onTertiaryContainer = Color(0xFFFFD9A8),
    background = Color(0xFF0E0F14), onBackground = Color(0xFFF4F4F8), surface = Color(0xFF0E0F14), onSurface = Color(0xFFF4F4F8),
    surfaceContainerLowest = Color(0xFF1B1C24), surfaceContainerLow = Color(0xFF1B1C24), surfaceContainer = Color(0xFF15161D),
    surfaceContainerHigh = Color(0xFF1B1C24), surfaceContainerHighest = Color(0xFF1B1C24),
    surfaceVariant = Color(0xFF282A35), onSurfaceVariant = Color(0xFFA5A7B8), outline = Color(0xFF7D7F92), outlineVariant = Color(0xFF30323E),
    error = Color(0xFFFF8A7D))

@Composable
fun NhoTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

@Composable
fun highlight(): Color = if (isSystemInDarkTheme()) Color(0xFF6B5200) else Color(0xFFFFE27A)

object Ic {
    private fun v(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    private fun o(x: Float, y: Float, r: Float) = "M${x - r},${y}a$r,$r 0 1 0 ${2 * r},0a$r,$r 0 1 0 ${-2 * r},0z"

    val home = v("M4 11l8-7 8 7v9h-5.5v-6h-5v6H4z")
    val lib = v("M4 5h6v6H4zM14 5h6v6h-6zM4 15h6v5H4zM14 15h6v5h-6z")
    val list = v("M4 6h16M4 12h16M4 18h16")
    val find = v(o(11f, 11f, 6.5f) + "M16 16l4.5 4.5")
    val cam = v("M3 7.5h4.5L9 5h6l1.5 2.5H21V19H3z" + o(12f, 13f, 3.5f))
    val image = v("M4 5h16v14H4zM4 16l5-5 4 4 2.5-2.5L20 17" + o(15.5f, 9f, 1.2f))
    val note = v("M5 3.5h14v17H5zM8.5 8.5h7M8.5 12h7M8.5 15.5h4")
    val paste = v("M8 5H5.5v15.5h13V5H16M8 3.5h8v3.5H8zM8.5 12h7M8.5 15.5h5")
    val file = v("M20 11l-8.5 8.5a5 5 0 0 1-7-7L13 4a3.3 3.3 0 0 1 4.7 4.7l-8.4 8.4a1.6 1.6 0 0 1-2.3-2.3L14.5 7.5")
    val doc = v("M6 3h8l4 4v14H6zM14 3v4h4M9 13h6M9 16.5h6")
    val audio = v("M4 10v4M8 7v10M12 4v16M16 8v8M20 10.5v3")
    val link = v("M10 14a4 4 0 0 0 6 .5l3-3a4 4 0 0 0-5.7-5.7L12 7M14 10a4 4 0 0 0-6-.5l-3 3a4 4 0 0 0 5.7 5.7L12 17")
    val check = v("M4 5h16v14H4zM8 12l3 3 5-6")
    val gear = v(o(12f, 12f, 3f) + "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1")
    val plus = v("M12 5v14M5 12h14")
    val back = v("M15 5l-7 7 7 7")
    val close = v("M6 6l12 12M18 6L6 18")
    val pin = v("M9 4h6l-1 6 3 3H7l3-3zM12 13v7")
    val star = v("M12 4l2.5 5.2 5.5.8-4 4 1 5.7-5-2.8-5 2.8 1-5.7-4-4 5.5-.8z")
    val share = v("M12 15V4M8 7.5L12 4l4 3.5M5 12v8h14v-8")
    val edit = v("M4 20l1-4.5L16.5 4 20 7.5 8.5 19z")
    val more = v(o(12f, 5f, .8f) + o(12f, 12f, .8f) + o(12f, 19f, .8f))
    val bell = v("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15zM10 21h4")
    val mic = v("M8.5 6a3.5 3.5 0 0 1 7 0v5a3.5 3.5 0 0 1-7 0zM5 11.5a7 7 0 0 0 14 0M12 18.5v3")
    val play = v("M8 5l11 7-11 7z")
    val pause = v("M8.5 5v14M15.5 5v14")
    val stop = v("M7 7h10v10H7z")
    val turn = v("M19 12a7 7 0 1 1-2-4.9M19 4v4h-4")
}
