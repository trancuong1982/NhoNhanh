package vn.tomtom.nhonhanh.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Text as T

// Khung chung cho mọi màn: một cỡ tiêu đề, một kiểu thanh trên, một kiểu bảng chọn.

/** Tiêu đề của bốn mục chính và của màn soạn. */
@Composable
fun Title(t: String, m: Modifier = Modifier) = Text(t, m.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

/** Thanh trên của màn con: nút quay lại và tên màn. */
@Composable
fun Bar(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconBtn(Ic.back, "Quay lại") { back() }
    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

/** Màn mới hiện dần rất nhanh. Máy đang tắt hiệu ứng thì hiện ngay, vì Compose theo đúng tỉ lệ hiệu ứng của hệ thống. */
@Composable
fun Appear(first: Boolean, content: @Composable () -> Unit) {
    val a = remember { Animatable(if (first) 1f else .4f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(140)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = a.value }) { content() }
}

/** Một mục trên Tổng quan, thu gọn được. Lựa chọn được nhớ lại cho lần mở sau. */
@Composable
fun Fold(app: App, key: String, title: String, all: Pair<String, () -> Unit>? = null, content: @Composable () -> Unit) {
    val shut = key in app.prefs.folded.collectAsState().value
    Column {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(onClickLabel = if (shut) "Mở ra" else "Thu gọn", role = Role.Button) { app.prefs.fold(key, !shut) }.semantics { stateDescription = if (shut) "Đang thu gọn" else "Đang mở" }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Head(title, Modifier.weight(1f, false)); Icon(Ic.next, null, Modifier.padding(start = 2.dp).size(20.dp).rotate(if (shut) 0f else 90f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (all != null && !shut) TextButton(all.second) { Text(all.first) }
        }
        if (!shut) content()
    }
}

/** Bảng chọn trượt lên từ cạnh dưới: tiêu đề và nút chính luôn thấy, phần giữa cuộn. */
@Composable
fun Sheet(title: String, close: () -> Unit, foot: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        // Chạm ra ngoài là đóng, như mọi hộp thoại khác.
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
        Surface(Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(top = 24.dp), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconBtn(Ic.close, "Đóng bảng", MaterialTheme.colorScheme.onSurfaceVariant) { close() }
                }
                Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), content = content)
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically, foot)
            }
        }
    }
}

class Choice(val key: String, val label: String, val icon: Pair<ImageVector, Hue>? = null)

/** Chọn một mục trong danh sách ĐẦY ĐỦ, có ô tìm khi danh sách dài. Không cắt bớt mục nào. */
@Composable
fun PickOne(title: String, list: List<Choice>, now: String?, close: () -> Unit, pick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val k = T.index(q).trim()
    val show = remember(list, k) { if (k.isEmpty()) list else list.filter { k in T.index(it.label) } }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column {
            if (list.size > 10) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true, shape = RoundedCornerShape(14.dp), placeholder = { Text("Tìm trong ${list.size} mục", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Ic.find, null) })
            if (show.isEmpty()) Text("Không có mục nào khớp.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f, false)) {
                items(show, { it.key }) { c ->
                    val on = c.key == now
                    Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { pick(c.key) }.semantics { stateDescription = if (on) "Đang chọn" else "Chưa chọn" }.heightIn(min = 48.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        c.icon?.let { (i, h) -> Icon(i, null, Modifier.size(22.dp), tint = h.ink()) }
                        Text(c.label, Modifier.weight(1f), fontWeight = if (on) FontWeight.Bold else null, color = if (on) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                        if (on) Icon(Ic.done, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text("Đóng") } })
}
