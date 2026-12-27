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
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 16.dp), Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Title("Lưu trong vài giây, tìm lại bất cứ lúc nào")
                Text("Không cần nhớ đã lưu ở đâu. Chỉ cần nhớ một từ.", style = MaterialTheme.typography.bodyLarge, color = soft)
            }
            Example()
            Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.share, null, tint = Hue.GREEN.ink()); Text("Lưu từ app khác", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                Text("Đang xem ở Zalo, Thư viện ảnh, Chrome hay app đọc PDF: bấm Chia sẻ, chọn Nhớ Nhanh, rồi bấm Lưu.")
            } }
            Text("Khi cần, app mới hỏi quyền micro để ghi âm và quyền thông báo để nhắc. Từ chối thì các phần khác vẫn dùng bình thường.", style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        Column(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Button(start, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(if (first) "Thử lưu ghi nhớ đầu tiên" else "Tạo ghi nhớ mới", style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (first) "Bỏ qua" else "Đóng") }
        }
    }
}

/** Một ví dụ đi suốt ba bước: chụp hóa đơn, gõ serial, mở đúng ảnh. Chỉ là hình vẽ bằng chữ. */
@Composable
private fun Example() {
    val line = MaterialTheme.colorScheme.outlineVariant; val soft = MaterialTheme.colorScheme.onSurfaceVariant; val mark = highlight(); val small = MaterialTheme.typography.bodyMedium
    Step(Ic.cam, Hue.BLUE, "1. Chụp hóa đơn, bấm Lưu", "Không cần đặt tên hay xếp nhóm. Ghi chú, PDF, link, ghi âm cũng vậy.") {
        Column(Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(12.dp)).padding(12.dp), Arrangement.spacedBy(2.dp)) {
            Text("HÓA ĐƠN BÁN HÀNG", fontWeight = FontWeight.Bold); Text("Máy lọc nước A8", style = small); Text("Serial: QX778899", style = small)
        }
    }
    Step(Ic.find, Hue.INDIGO, "2. Khi cần, gõ số serial", "Hoặc bất cứ từ nào còn nhớ, có dấu hay không dấu.") {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).heightIn(min = 48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.find, null, tint = MaterialTheme.colorScheme.primary); Text("QX778899") }
    }
    Step(Ic.done, Hue.GREEN, "3. App mở đúng ảnh, đúng trang PDF", "Chữ trong ảnh và PDF được đọc ngay trong máy, không gửi đi đâu.") {
        Row(Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(12.dp)).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Ic.image, null, Modifier.size(28.dp), tint = Hue.BLUE.ink())
            Column { Text(buildAnnotatedString { append("Máy lọc nước A8, Serial: "); withStyle(SpanStyle(background = mark)) { append("QX778899") } }, fontWeight = FontWeight.Medium); Text("Chữ trong ảnh", style = small, color = soft) }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, hue: Hue, title: String, text: String, shown: @Composable () -> Unit) = Panel(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(icon, hue, 40.dp)
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        shown()
    }
}
