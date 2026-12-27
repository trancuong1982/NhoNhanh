package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bảng màu gốc, khai báo một lần ở đây. Sáng: Indigo Clean. Tối: Graphite Pro.
 * Chữ phụ bản sáng đậm hơn màu tham chiếu #68758D một chút để đạt tương phản 4,5:1 cả trên nền nhấn.
 */
private class Skin(val back: Color, val card: Color, val text: Color, val soft: Color, val main: Color, val onMain: Color, val glow: Color, val onGlow: Color, val line: Color, val edge: Color, val well: Color,
    val warn: Color, val onWarn: Color, val bad: Color, val onBad: Color, val mark: Color)
private val Indigo = Skin(back = Color(0xFFF4F6FB), card = Color.White, text = Color(0xFF15243A), soft = Color(0xFF5C6880), main = Color(0xFF5146C9), onMain = Color.White, glow = Color(0xFFEDEAFF), onGlow = Color(0xFF3F35AE),
    line = Color(0xFFDFE4EF), edge = Color(0xFF8490A6), well = Color(0xFFEFF1F7), warn = Color(0xFFFFF2D9), onWarn = Color(0xFF6B4200), bad = Color(0xFFC4283C), onBad = Color.White, mark = Color(0xFFFFE29A))
private val Graphite = Skin(back = Color(0xFF131820), card = Color(0xFF1D2531), text = Color(0xFFF1F4F9), soft = Color(0xFFA7B2C4), main = Color(0xFFB4AEFF), onMain = Color(0xFF1B1740), glow = Color(0xFF343449), onGlow = Color(0xFFD6D2FF),
    line = Color(0xFF34404E), edge = Color(0xFF7C889C), well = Color(0xFF2A3441), warn = Color(0xFF3D3222), onWarn = Color(0xFFFFD9A0), bad = Color(0xFFFF9DA6), onBad = Color(0xFF4A0A12), mark = Color(0xFF80591A))

/** Cả hai chế độ đi qua cùng một phép gán, nên chỉ khác màu, không khác bố cục hay thành phần. */
private fun scheme(base: ColorScheme, s: Skin, other: Skin) = base.copy(
    primary = s.main, onPrimary = s.onMain, primaryContainer = s.glow, onPrimaryContainer = s.onGlow, secondary = s.main, onSecondary = s.onMain, secondaryContainer = s.glow, onSecondaryContainer = s.onGlow,
    tertiary = s.main, onTertiary = s.onMain, tertiaryContainer = s.warn, onTertiaryContainer = s.onWarn, background = s.back, onBackground = s.text, surface = s.back, onSurface = s.text, surfaceTint = s.main,
    surfaceContainerLowest = s.card, surfaceContainerLow = s.card, surfaceContainer = s.card, surfaceContainerHigh = s.card, surfaceContainerHighest = s.card, surfaceVariant = s.well, onSurfaceVariant = s.soft,
    outline = s.edge, outlineVariant = s.line, error = s.bad, onError = s.onBad, inverseSurface = s.text, inverseOnSurface = s.back, inversePrimary = other.main)
private val Light = scheme(lightColorScheme(), Indigo, Graphite)
private val Dark = scheme(darkColorScheme(), Graphite, Indigo)

// Bỏ giãn chữ mặc định: tiếng Việt có dấu đọc gọn và dễ hơn, nhất là trên phông của HONOR.
private val Type = Typography().run { copy(headlineSmall = headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
    titleLarge = titleLarge.copy(letterSpacing = 0.sp), titleMedium = titleMedium.copy(letterSpacing = 0.sp), titleSmall = titleSmall.copy(letterSpacing = 0.sp),
    bodyLarge = bodyLarge.copy(letterSpacing = 0.sp), bodyMedium = bodyMedium.copy(letterSpacing = 0.sp), bodySmall = bodySmall.copy(letterSpacing = 0.sp),
    labelLarge = labelLarge.copy(letterSpacing = 0.sp), labelMedium = labelMedium.copy(letterSpacing = 0.sp), labelSmall = labelSmall.copy(letterSpacing = 0.sp)) }

/** Độ bo góc chung: thẻ và hộp thoại 16; ô nhập, nút, chip, bảng chọn 12. */
private val Round = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(16.dp))

/** Màu theo nghĩa, dùng giống nhau ở mọi màn: ghi chú cam, ảnh xanh dương, tài liệu xanh ngọc, ghi âm đỏ hồng, tìm và nhắc indigo. */
enum class Hue(private val day: Color, private val pale: Color, private val night: Color) {
    INDIGO(Color(0xFF5146C9), Color(0xFFEDEAFF), Color(0xFFB4AEFF)), BLUE(Color(0xFF2563C9), Color(0xFFE7F0FE), Color(0xFF82B4FF)), ORANGE(Color(0xFFAD5217), Color(0xFFFDEEE0), Color(0xFFF2A469)),
    RED(Color(0xFFB92F53), Color(0xFFFCE7EC), Color(0xFFF496AC)), TEAL(Color(0xFF0A766F), Color(0xFFDFF4EF), Color(0xFF70D3BF)), GREEN(Color(0xFF1B7A4B), Color(0xFFE2F4E9), Color(0xFF82D3A2)),
    PURPLE(Color(0xFF8540BF), Color(0xFFF3E9FC), Color(0xFFCFA9F3)), AMBER(Color(0xFF8F5B08), Color(0xFFFFF2D9), Color(0xFFEDC271)), SLATE(Color(0xFF5C6880), Color(0xFFEDF0F6), Color(0xFFB2BCCC));
    /** Nét icon và chữ. */
    @Composable fun ink(): Color = if (isSystemInDarkTheme()) night else day
    /** Nền ô icon: pastel nhẹ khi sáng, than chì khi tối. */
    @Composable fun tile(): Color = if (isSystemInDarkTheme()) Graphite.well else pale
    /** Nền nhãn chữ: luôn mang tông của nhãn. */
    @Composable fun soft(): Color = if (isSystemInDarkTheme()) lerp(Graphite.card, night, .2f) else pale
}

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
fun highlight(): Color = (if (isSystemInDarkTheme()) Graphite else Indigo).mark

/** Thẻ sáng tách nền bằng màu trắng; thẻ tối cần thêm viền mảnh mới thấy mép. */
@Composable
fun cardLine(): BorderStroke? = if (isSystemInDarkTheme()) BorderStroke(1.dp, Graphite.line) else null
