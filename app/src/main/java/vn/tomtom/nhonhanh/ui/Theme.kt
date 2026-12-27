package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF4B4FC4), onPrimary = Color.White, primaryContainer = Color(0xFFE6E7FA), onPrimaryContainer = Color(0xFF3A3EA8),
    secondaryContainer = Color(0xFFE6E7FA), onSecondaryContainer = Color(0xFF3A3EA8),
    tertiaryContainer = Color(0xFFFFEBD1), onTertiaryContainer = Color(0xFF6E3C00),
    background = Color(0xFFF1F3FA), onBackground = Color(0xFF14151C), surface = Color(0xFFF1F3FA), onSurface = Color(0xFF14151C),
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

// Bỏ giãn chữ mặc định: tiếng Việt có dấu đọc gọn và dễ hơn, nhất là trên phông của HONOR.
private val Type = Typography().run { copy(
    titleLarge = titleLarge.copy(letterSpacing = 0.sp), titleMedium = titleMedium.copy(letterSpacing = 0.sp), titleSmall = titleSmall.copy(letterSpacing = 0.sp),
    bodyLarge = bodyLarge.copy(letterSpacing = 0.sp), bodyMedium = bodyMedium.copy(letterSpacing = 0.sp), bodySmall = bodySmall.copy(letterSpacing = 0.sp),
    labelLarge = labelLarge.copy(letterSpacing = 0.sp), labelMedium = labelMedium.copy(letterSpacing = 0.sp), labelSmall = labelSmall.copy(letterSpacing = 0.sp)) }

/** Độ bo góc chung: thẻ 16, ô và khối nhỏ 12, chip 8. Hộp thoại dùng 20 thay cho 28 mặc định để cùng dáng với thẻ. */
private val Round = androidx.compose.material3.Shapes(small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp), medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(20.dp))

/** Màu theo nghĩa, dùng giống nhau ở mọi màn: ảnh xanh dương, ghi chú cam, ghi âm đỏ, tệp và tài liệu xanh ngọc... Icon trắng trên các màu này đều đủ tương phản. */
enum class Hue(val solid: Color) {
    INDIGO(Color(0xFF4B4FC4)), BLUE(Color(0xFF2F6FED)), ORANGE(Color(0xFFC2570C)), RED(Color(0xFFC9304A)), TEAL(Color(0xFF0B7F8C)),
    GREEN(Color(0xFF1B8553)), PURPLE(Color(0xFF8A3FC9)), AMBER(Color(0xFFC27C00)), SLATE(Color(0xFF5B6478));
    /** Nền nhạt và nét đậm cùng tông, cho hình đại diện và nhãn. */
    @Composable fun soft(): Color = if (isSystemInDarkTheme()) lerp(Color(0xFF1B1C24), solid, .38f) else lerp(Color.White, solid, .13f)
    @Composable fun ink(): Color = if (isSystemInDarkTheme()) lerp(solid, Color.White, .62f) else lerp(solid, Color.Black, .25f)
}
val Brand: Brush get() = Brush.linearGradient(listOf(Color(0xFF4B4FC4), Color(0xFF2F6FED)))
/** Riêng cho thẻ có bản mới, để không lẫn với ô Tìm. */
val Fresh: Brush get() = Brush.linearGradient(listOf(Color(0xFF1B8553), Color(0xFF0B7F8C)))

/** Icon và màu của nhóm. Nhóm có sẵn có hình riêng; nhóm tự đặt dùng thư mục, màu cố định theo tên. */
fun faceOf(name: String): Pair<ImageVector, Hue> = when (val k = vn.tomtom.nhonhanh.core.Text.index(name).trim()) {
    "cong viec" -> Ic.work to Hue.BLUE; "ca nhan" -> Ic.person to Hue.PURPLE; "gia dinh" -> Ic.family to Hue.GREEN; "mua sam" -> Ic.cart to Hue.ORANGE
    "du lich" -> Ic.flight to Hue.TEAL; "y tuong" -> Ic.bulb to Hue.AMBER; "tai lieu" -> Ic.doc to Hue.INDIGO; "khac" -> Ic.other to Hue.SLATE
    else -> Ic.folder to Hue.entries[Math.floorMod(k.hashCode(), Hue.entries.size)]
}

@Composable
fun NhoTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Type, shapes = Round, content = content)

@Composable
fun highlight(): Color = if (isSystemInDarkTheme()) Color(0xFF6B5200) else Color(0xFFFFE27A)
