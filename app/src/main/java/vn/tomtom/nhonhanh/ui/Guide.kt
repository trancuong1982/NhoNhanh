package vn.tomtom.nhonhanh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** Hướng dẫn một trang cho người mới. Hiện đúng một lần sau khi cài, xem lại được trong Cài đặt. Ví dụ chỉ là hình vẽ, không tạo dữ liệu. */
@Composable
fun Guide(first: Boolean, start: () -> Unit, close: () -> Unit) {
    BackHandler { close() }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 16.dp), Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Title("Lưu trong vài giây, tìm lại bất cứ lúc nào")
                Text("Không cần nhớ đã lưu ở đâu. Chỉ cần nhớ một từ.", style = MaterialTheme.typography.bodyLarge, color = soft)
            }
            Step(Ic.plus, Hue.INDIGO, "1. Lưu bất cứ thứ gì", "Ghi chú, ảnh, ảnh màn hình, PDF, link hoặc giọng nói. Không cần đặt tên hay xếp nhóm.")
            Step(Ic.doc, Hue.TEAL, "2. App giữ và đọc chữ", "Chữ trong ảnh và PDF được đọc ngay trong máy, không gửi đi đâu.")
            Step(Ic.find, Hue.BLUE, "3. Gõ một từ còn nhớ", "Có dấu hay không dấu đều được. App mở đúng ảnh, đúng trang.")
            Example()
            Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.share, null, tint = Hue.GREEN.ink()); Text("Lưu từ app khác", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                Text("Đang xem ở Zalo, Thư viện ảnh, Chrome hay app đọc PDF: bấm Chia sẻ, chọn Nhớ Nhanh, rồi bấm Lưu.")
            } }
            Text("Khi cần, app mới hỏi quyền micro để ghi âm và quyền thông báo để nhắc. Từ chối thì các phần khác vẫn dùng bình thường.", style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        Column(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Button(start, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(if (first) "Thử lưu ghi nhớ đầu tiên" else "Tạo ghi nhớ mới", style = MaterialTheme.typography.titleMedium) }
            TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (first) "Bỏ qua" else "Đóng") }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, hue: Hue, title: String, text: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Tile(icon, hue, 44.dp)
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Ví dụ vẽ bằng chữ: ảnh hóa đơn đã lưu, từ khóa đã gõ, kết quả có chữ được tô. */
@Composable
private fun Example() = Panel(Modifier.fillMaxWidth()) {
    val line = MaterialTheme.colorScheme.outlineVariant; val soft = MaterialTheme.colorScheme.onSurfaceVariant; val mark = highlight(); val small = MaterialTheme.typography.bodyMedium
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Ví dụ: tìm lại số serial", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Bạn chụp hóa đơn này rồi bấm Lưu", style = small, color = soft)
        Column(Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(12.dp)).padding(14.dp), Arrangement.spacedBy(2.dp)) {
            Text("HÓA ĐƠN BÁN HÀNG", fontWeight = FontWeight.Bold); Text("Máy lọc nước A8", style = small); Text("Serial: QX778899", style = small)
        }
        Text("Nửa năm sau, bạn gõ", style = small, color = soft)
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).heightIn(min = 48.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.find, null, tint = MaterialTheme.colorScheme.primary); Text("may loc nuoc") }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.image, null, Modifier.size(28.dp), tint = Hue.BLUE.ink())
            Column { Text(buildAnnotatedString { withStyle(SpanStyle(background = mark)) { append("Máy lọc nước") }; append(" A8, Serial: QX778899") }, fontWeight = FontWeight.Medium); Text("Chữ trong ảnh", style = small, color = soft) }
        }
    }
}
