package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.BuildConfig
import vn.tomtom.nhonhanh.Update
import vn.tomtom.nhonhanh.data.Collection

@Composable
private fun Page(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Bar(title, back)
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), content = content)
    }

@Composable
private fun Toggle(icon: ImageVector, hue: Hue, title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) =
    Line(icon, hue, title, sub, Modifier.toggleable(on, role = Role.Switch, onValueChange = set)) { Switch(on, null) }

private val PARTS = listOf("new" to "Mới lưu", "pin" to "Đã ghim", "dos" to "Hồ sơ đã ghim", "grp" to "Nhóm và tag hay dùng")

@Composable
internal fun Settings(app: App, go: (String) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val list by remember { app.repo.dao.collections() }.collectAsState(emptyList())
    val used by produceState(0L) { value = withContext(Dispatchers.IO) { app.repo.files.usedBytes() } }
    var quick by remember { mutableStateOf(false) }
    if (quick) QuickDialog(app) { quick = false }
    var widgets by remember { mutableStateOf(false) }
    if (widgets) WidgetDialog { widgets = false }
    val now by app.prefs.quick.collectAsState()
    var parts by remember { mutableStateOf(false) }
    val off by app.prefs.hidden.collectAsState()
    if (parts) AlertDialog({ parts = false }, { TextButton({ parts = false }) { Text("Xong") } }, title = { Text("Các mục trên Tổng quan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Bỏ chọn để ẩn. Ô tìm, nút ghi nhanh và Cần xử lý luôn hiện.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            PARTS.forEach { (k, l) -> CheckLine(k !in off, l) { app.prefs.hide(k, k !in off) } }
        }
    })
    val alerts = onResume { app.remind.allowed() }
    val seen by app.prefs.showSeen.collectAsState()
    val keep by app.prefs.keepSearch.collectAsState()

    Page("Cài đặt", back) {
        // Bốn mục giữ an toàn cho dữ liệu đứng đầu, rồi tới các mục chỉnh theo ý thích.
        Head("Sao lưu, khôi phục")
        val last = app.backupJob.last; val old = last > 0 && System.currentTimeMillis() - last > 30 * 86_400_000L
        Panel { Line(Ic.cloud, if (last > 0 && !old) Hue.GREEN else Hue.AMBER, "Sao lưu và khôi phục", (if (last <= 0) "Chưa sao lưu lần nào. Mất máy là mất dữ liệu." else "Sao lưu gần nhất: ${moment(last)}." + if (old) " Đã hơn 30 ngày." else "") + " Tệp đã lưu chiếm ${bytes(used)}.", Modifier.clickable { go("backup") }) { Chevron() } }
        Head("Nhắc lại")
        Panel { Line(Ic.bell, Hue.INDIGO, "Thông báo nhắc", if (alerts) "Đang bật. Chạm để chỉnh âm báo, rung trong cài đặt máy." else "Đang tắt. Lời nhắc chỉ hiện trong app. Chạm để bật.", Modifier.clickable { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } }) { Chevron() } }
        Head("Bảo mật")
        Panel { LockSettings(app) }
        Head("Cập nhật")
        Updating(app)
        Head("Giao diện")
        Panel {
            Line(Ic.home, Hue.BLUE, "Các mục trên Tổng quan", if (off.isEmpty()) "Đang hiện đủ các mục" else "Đang ẩn: " + PARTS.filter { it.first in off }.joinToString(", ") { it.second }, Modifier.clickable { parts = true }) { Chevron() }
            Split()
            Toggle(Ic.history, Hue.TEAL, "Hiện mục Vừa xem", "Các ghi nhớ mới mở gần đây, ở đầu trang Tổng quan", seen) { app.prefs.setShowSeen(it) }
        }
        Head("Ghi nhanh")
        Panel {
            Line(Ic.bolt, Hue.ORANGE, "Nút ghi nhanh", now.joinToString(", ") { quickOf(it).second }, Modifier.clickable { quick = true }) { Chevron() }
            Split()
            Line(Ic.folder, Hue.BLUE, "Nhóm", "${list.size} nhóm. Thêm, đổi tên, ẩn hoặc xóa.", Modifier.clickable { go("groups") }) { Chevron() }
        }
        Head("Tìm kiếm")
        Panel { Toggle(Ic.find, Hue.INDIGO, "Nhớ từ khóa đã tìm", "Tắt là xóa luôn các từ khóa đã lưu", keep) { app.prefs.setKeepSearch(it) } }
        Head("Widget")
        Panel { Line(Ic.lib, Hue.PURPLE, "Thêm widget ra màn hình chính", "Năm widget. Nội dung luôn ẩn cho tới khi bạn bật trong cài đặt của từng widget.", Modifier.clickable { widgets = true }) { Chevron() } }
        Head("Hướng dẫn")
        Panel { Line(Ic.bulb, Hue.AMBER, "Xem lại hướng dẫn", "Cách lưu, cách tìm và cách nhận từ app khác", Modifier.clickable { go("guide") }) { Chevron() } }
        Head("Giới thiệu")
        Panel {
            // Nhiều người tìm chỗ cập nhật ngay dưới số phiên bản, nên chạm dòng này cũng kiểm tra được.
            val st by app.update.state.collectAsState(); val fresh by app.update.found.collectAsState(); var asked by rememberSaveable { mutableStateOf(false) }
            if (asked) fresh?.let { n -> Column(Modifier.padding(16.dp)) { UpdateCard(n) } }
            val now = if (!asked) "Chạm để kiểm tra bản mới" else when (val s = st) { Update.State.Busy -> "Đang kiểm tra…"; Update.State.Latest -> "Đây là bản mới nhất"; is Update.State.Failed -> s.why; Update.State.Idle -> fresh?.let { "Có bản ${it.name}, cập nhật ở ngay trên" } ?: "Chạm để kiểm tra bản mới" }
            Line(Ic.info, Hue.SLATE, "Nhớ Nhanh ${BuildConfig.VERSION_NAME}", now.trimEnd('.') + ".\nMã bản ${BuildConfig.COMMIT}. Tác giả: Tom Tom.\nMọi thứ nằm trong máy này, kể cả việc đọc chữ trong ảnh. App chỉ dùng Internet khi bạn bấm Kiểm tra bản mới, và không gửi nội dung nào của bạn.",
                Modifier.clickable(enabled = st != Update.State.Busy, onClickLabel = "Kiểm tra bản mới") { asked = true; app.update.check() }.semantics { liveRegion = LiveRegionMode.Polite }) { if (asked && st == Update.State.Busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp) else Chevron() }
        }
    }
}

/** Nhờ màn hình chính đặt widget. Màn hình chính tự hỏi lại người dùng; máy không hỗ trợ thì chỉ cách làm tay. */
@Composable
private fun WidgetDialog(close: () -> Unit) {
    val ctx = LocalContext.current
    val m = android.appwidget.AppWidgetManager.getInstance(ctx); val can = m.isRequestPinAppWidgetSupported
    AlertDialog(onDismissRequest = close, title = { Text("Thêm widget") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (!can) Text("Màn hình chính của máy này không cho app tự thêm. Hãy nhấn giữ chỗ trống trên màn hình chính, chọn Widget rồi tìm Nhớ Nhanh.")
            else vn.tomtom.nhonhanh.Widgets.menu.forEach { (k, name, what) ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { close(); m.requestPinAppWidget(android.content.ComponentName(ctx, k), null, null) }.heightIn(min = 56.dp).padding(vertical = 8.dp), Arrangement.Center) {
                    Text(name, fontWeight = FontWeight.SemiBold); Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text("Đóng") } })
}

/** Chỉ hỏi GitHub khi người dùng bấm. Có bản mới thì thay bằng thẻ có nút Cập nhật. */
@Composable
private fun Updating(app: App) {
    val st by app.update.state.collectAsState()
    val fresh by app.update.found.collectAsState()
    fresh?.let { UpdateCard(it) }
    val busy = st == Update.State.Busy
    Panel {
        val sub = when (val s = st) {
            Update.State.Busy -> "Đang hỏi GitHub…"
            Update.State.Latest -> "Đang dùng bản mới nhất, ${BuildConfig.VERSION_NAME}."
            is Update.State.Failed -> s.why
            Update.State.Idle -> "Đang dùng ${BuildConfig.VERSION_NAME}. App chỉ kết nối mạng khi bạn bấm đây."
        }
        Line(if (st == Update.State.Latest) Ic.done else Ic.refresh, if (st == Update.State.Latest) Hue.GREEN else if (st is Update.State.Failed) Hue.RED else Hue.INDIGO, "Kiểm tra bản mới", sub,
            Modifier.clickable(enabled = !busy) { app.update.check() }.semantics { liveRegion = LiveRegionMode.Polite }) { if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp) else Chevron() }
    }
}

@Composable
fun UpdateCard(n: Update.New) {
    val ctx = LocalContext.current
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.down, null, Modifier.size(28.dp))
                Text("Có bản mới ${n.name}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(if (Update.trial) "Đây là bản thử. Bản tải về là bản chính, cài song song và không mang theo dữ liệu ở đây."
                else "Trình duyệt sẽ tải tệp cài" + (if (n.size > 0) " (${bytes(n.size)})" else "") + ". Tải xong thì mở tệp để cài đè. Ghi nhớ giữ nguyên, không cần gỡ app.")
            Button({ openLink(ctx, n.url) }, Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onPrimary, contentColor = MaterialTheme.colorScheme.primary)) { Text(if (Update.trial) "Tải bản chính" else "Cập nhật", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
internal fun Groups(app: App, back: () -> Unit) {
    val repo = app.repo
    val scope = rememberCoroutineScope()
    val list by remember { repo.dao.collections() }.collectAsState(emptyList())
    var editing by remember { mutableStateOf<Collection?>(null) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Collection?>(null) }
    if (adding) NameDialog("Thêm nhóm", "", { adding = false }) { n -> adding = false; scope.launch { repo.addCollection(n, list.size) } }
    editing?.let { c -> NameDialog("Đổi tên nhóm", c.name, { editing = null }) { n -> editing = null; scope.launch { repo.dao.update(c.copy(name = n.trim())) } } }
    removing?.let { c -> AlertDialog(onDismissRequest = { removing = null }, title = { Text("Xóa nhóm ${c.name}?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Ghi nhớ bên trong không bị xóa. Chuyển chúng sang:")
            (listOf<Pair<String?, String>>(null to "Hộp đến") + list.filter { it.id != c.id }.map { it.id to it.name }).forEach { (id, n) ->
                TextButton({ removing = null; scope.launch { repo.removeCollection(c.id, id) } }) { Text(n) }
            }
        } }, confirmButton = { TextButton({ removing = null }) { Text("Không xóa") } }) }
    Page("Nhóm", back) {
        if (list.isNotEmpty()) Panel { list.forEachIndexed { i, c ->
            var menu by remember { mutableStateOf(false) }
            val (icon, hue) = faceOf(c.name)
            if (i > 0) Split()
            Line(icon, hue, c.name, if (c.hidden) "Đang ẩn" else null) {
                Box {
                    IconBtn(Ic.more, "Tùy chọn nhóm ${c.name}", MaterialTheme.colorScheme.onSurfaceVariant) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Đổi tên") }, { menu = false; editing = c })
                        DropdownMenuItem({ Text(if (c.hidden) "Hiện lại" else "Ẩn") }, { menu = false; scope.launch { repo.dao.update(c.copy(hidden = !c.hidden)) } })
                        DropdownMenuItem({ Text("Xóa hoặc gộp") }, { menu = false; removing = c })
                    }
                }
            }
        } }
        Button({ adding = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Thêm nhóm") }
    }
}

@Composable
fun NameDialog(title: String, start: String, close: () -> Unit, ok: (String) -> Unit) {
    var n by remember { mutableStateOf(start) }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { OutlinedTextField(n, { n = it.take(40) }, singleLine = true, label = { Text("Tên nhóm") }) },
        confirmButton = { TextButton({ ok(n) }, enabled = n.isNotBlank()) { Text("Lưu") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
