package vn.tomtom.nhonhanh.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Hint
import vn.tomtom.nhonhanh.core.Plan
import vn.tomtom.nhonhanh.core.Repeat
import vn.tomtom.nhonhanh.data.Full
import java.time.*

/** Báo rõ khi máy đang chặn thông báo, vì lúc đó lời nhắc chỉ hiện trong app. */
@Composable
fun NotifyBanner(app: App) {
    val ctx = LocalContext.current
    var n by remember { mutableIntStateOf(0) }
    val ok = onResume { app.remind.allowed() }
    val settings = { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> n++; if (!granted) settings() }
    if (!ok && !(n > 0 && app.remind.allowed())) Notice("Thông báo đang tắt. Lời nhắc chỉ hiện trong app, máy sẽ không báo.", action = "Bật") {
        if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else settings()
    }
}

@Composable
fun Due(app: App, go: (String) -> Unit, say: (Say) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by remember { app.repo.dao.active() }.collectAsState(null)
    var plan by remember { mutableStateOf<Full?>(null) }
    plan?.let { f -> PlanDialog(app, f) { plan = null } }
    // Gợi ý nhắc hết hạn. Chỉ hiện trong app; lời nhắc thật chỉ có khi người dùng bấm Lưu nhắc.
    var turn by remember { mutableIntStateOf(0) }   // vừa xác nhận xong thì tính lại, để cảnh báo không nằm lại
    val ends by produceState(emptyList<vn.tomtom.nhonhanh.data.Repo.Expiring>(), all, turn) { if (all != null) value = runCatching { app.repo.expiring() }.getOrDefault(emptyList()) }
    var ending by remember { mutableStateOf<vn.tomtom.nhonhanh.data.Repo.Expiring?>(null) }
    // Ngày chưa xác nhận, hoặc đã xác nhận nhưng nguồn đổi hay mất, thì phải kiểm trước, rồi mới tới lúc đặt nhắc.
    var checking by remember { mutableStateOf<vn.tomtom.nhonhanh.data.Repo.Expiring?>(null) }
    checking?.let { x -> CheckDialog(app, x.fact.label, x.fact.kind, x.fact.value, x.fact.raw, null, x.spot, "tạo nhắc", { checking = null }) { v ->
        checking = null; val d = vn.tomtom.nhonhanh.core.Facts.day(v)
        app.scope.launch { app.repo.checked(x, v); turn++ }
        if (d != null && d.isAfter(LocalDate.now())) ending = x.copy(day = d, sure = true) else toast(ctx, "Ngày này đã qua nên không tạo nhắc")
    } }
    ending?.let { x -> PlanDialog(app, x.full, x.day!! to true) { ending = null } }
    var later by remember { mutableStateOf<Full?>(null) }
    later?.let { f -> LaterDialog(app, f) { later = null } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
        Title("Nhắc lại", Modifier.padding(top = 16.dp))
        /** Hủy nhắc ngay, có Hoàn tác trả lại đúng lịch cũ. */
        fun stop(f: Full) { val old = f.reminder!!.plan; app.scope.launch { app.repo.remind(f.note.id, null) }; say(Say("Đã hủy nhắc", "Hoàn tác" to { app.scope.launch { app.repo.remind(f.note.id, old) } })) }
        NotifyBanner(app)
        val list = all ?: return@Column
        val due = list.filter { it.reminder?.due == true }.sortedBy { it.reminder!!.dueAt }
        val soon = list.filter { it.reminder?.plan?.next != null && !it.reminder.due }.sortedBy { it.reminder!!.plan.next }
        if (due.isNotEmpty()) Head("Đến hạn")
        due.forEach { f ->
            Panel {
                Row2(app, f, dots(if (f.note.temp) "Cần hoàn thành" else "Đến giờ xem lại", moment(f.reminder!!.dueAt!!)), Modifier.clickable { go("note:${f.note.id}") })
                if (f.note.temp) Todo("Nhắc sau", { finishNote(app, ctx, f.note.id, go, say) }, { later = f }, "Đã xem" to { scope.launch { app.remind.seen(f.note.id) }; Unit }, "Đổi lịch" to { plan = f }, "Hủy nhắc" to { stop(f) }, KEEP to { keepNote(app, ctx, f.note.id, go, say); Unit })
                else { Row(Modifier.padding(start = 16.dp, end = 16.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                    Button({ scope.launch { app.remind.seen(f.note.id) } }, Modifier.weight(1f).fillMaxHeight()) { Text("Đã xem") }
                    FilledTonalButton({ later = f }, Modifier.weight(1f).fillMaxHeight()) { Text("Nhắc sau") }
                }
                Row(Modifier.padding(horizontal = 8.dp)) { TextButton({ plan = f }) { Text("Đổi lịch") }; TextButton({ stop(f) }) { Text("Hủy nhắc") } } }
            }
        }
        // Đã xem hay hết lượt nhắc không có nghĩa là đã xong: ghi nhớ tạm nằm lại đây cho tới khi người dùng xác nhận.
        val todo = list.filter { it.note.temp && it.reminder?.due != true && it.reminder?.plan?.next == null }
        if (todo.isNotEmpty()) Head("Cần hoàn thành")
        todo.forEach { f -> key(f.note.id) { Panel {
            Row2(app, f, if (f.reminder == null) "Chưa đặt nhắc" else "Đã nhắc xong, chưa hoàn thành", Modifier.clickable { go("note:${f.note.id}") })
            Todo("Nhắc lại", { finishNote(app, ctx, f.note.id, go, say) }, { plan = f }, KEEP to { keepNote(app, ctx, f.note.id, go, say); Unit })
        } } }
        if (soon.isNotEmpty()) Head("Sắp tới")
        if (soon.isNotEmpty()) Panel { soon.forEachIndexed { i, f ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row2(app, f, whenText(f.reminder!!.plan), Modifier.clickable { go("note:${f.note.id}") }) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconBtn(Ic.more, "Tùy chọn nhắc của ${nameOf(app, f)}", MaterialTheme.colorScheme.onSurfaceVariant) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        if (f.note.temp) DropdownMenuItem({ Text("Đã hoàn thành") }, { menu = false; finishNote(app, ctx, f.note.id, go, say) })
                        DropdownMenuItem({ Text("Đổi lịch") }, { menu = false; plan = f }); DropdownMenuItem({ Text("Hủy nhắc") }, { menu = false; stop(f) })
                        if (f.note.temp) DropdownMenuItem({ Text(KEEP) }, { menu = false; keepNote(app, ctx, f.note.id, go, say) })
                    }
                }
            }
        } }
        if (due.isEmpty() && soon.isEmpty() && todo.isEmpty() && ends.isEmpty()) Empty("Chưa có lời nhắc", "Mở một ghi nhớ rồi bấm Nhắc lại để hẹn ngày xem lại.", Ic.bell, Hue.INDIGO)
        // Ghi nhớ cũ hiện trong app thôi, không gửi thông báo.
        val old = System.currentTimeMillis() - 90 * 86_400_000L
        val cold = list.filter { (it.note.viewedAt ?: it.note.createdAt) < old && it.reminder == null && !it.note.temp }.sortedBy { it.note.viewedAt ?: it.note.createdAt }.take(5)
        val skip by app.prefs.skipped.collectAsState()
        val hints = ends.filter { it.key !in skip }
        if (cold.isNotEmpty() || hints.isNotEmpty()) Head("Nên xem lại")
        hints.forEach { x -> key(x.key) {
            Panel {
                Row2(app, x.full, "Hết hạn ${x.fact.value}" + (if (x.sure) "" else ", chưa xác nhận") + (if (x.day == null) ", cần kiểm lại năm" else ""), Modifier.clickable { go("note:${x.full.note.id}") })
                lostText(x.spot)?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium) }
                Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                    val m = Modifier.weight(1f).fillMaxHeight()
                    if (x.day != null) Button({ if (x.fit) ending = x else checking = x }, m) { Text("Tạo nhắc") } else Button({ go("note:${x.full.note.id}") }, m) { Text("Kiểm lại") }
                    FilledTonalButton({ app.prefs.skip(x.key) }, m) { Text("Bỏ qua") }
                }
            }
        } }
        if (cold.isNotEmpty()) {
            Text("Hơn 90 ngày chưa mở lại", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Panel { cold.forEach { f -> Row2(app, f, "Lưu ngày " + day(f.note.createdAt), Modifier.clickable { go("note:${f.note.id}") }) } }
        }
    }
}

const val KEEP = "Giữ ghi nhớ & tắt nhắc"

/** Các nút của một ghi nhớ tạm chưa xong. "Đã hoàn thành" là nút chính; "Đã xem" chỉ tắt lần nhắc này nên nằm ở hàng phụ. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Todo(second: String, done: () -> Unit, next: () -> Unit, vararg more: Pair<String, () -> Unit>) {
    Row(Modifier.padding(horizontal = 16.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        Button(done, Modifier.weight(1f).fillMaxHeight()) { Text("Đã hoàn thành", textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        FilledTonalButton(next, Modifier.weight(1f).fillMaxHeight()) { Text(second, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    }
    FlowRow(Modifier.padding(horizontal = 8.dp)) { more.forEach { (l, f) -> TextButton(f) { Text(l) } } }
}

fun whenText(p: Plan) = (p.next?.let { moment(it) } ?: "Đã nhắc xong") + if (p.repeat != Repeat.NONE) ", lặp " + p.repeat.label.lowercase() else ""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanDialog(app: App, f: Full, day: Pair<LocalDate, Boolean>? = null, save: ((Plan, Boolean) -> Unit)? = null, skip: (() -> Unit)? = null, chosen: () -> Unit = {}, close: () -> Unit) {
    val ctx = LocalContext.current
    val old = f.reminder?.plan
    fun nine(d: LocalDate) = d.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    // Ngày lấy từ ghi nhớ: hạn thì mời nhắc trước 7 ngày cho kịp, ngày hẹn thì đúng ngày. Đây mới là gợi ý, chưa lưu gì.
    val near = day?.let { Hint.before(it.first, LocalDate.now()) }.orEmpty()
    val first = day?.let { (d, end) -> if (end) (near.firstOrNull { it.first == "Trước 7 ngày" } ?: near.lastOrNull())?.second else d }?.let { nine(it) }
    // Giờ đang chọn giữ được khi màn hình bị dựng lại. Giờ cũ đã qua thì để trống, buộc chọn lại.
    fun at0() = mutableStateOf(first ?: old?.at?.takeIf { save == null || it > System.currentTimeMillis() })
    fun rep0() = mutableStateOf(old?.repeat ?: Repeat.NONE)
    // Chỉ hộp của màn soạn được dựng lại cùng màn hình. Hộp ở nơi khác tự đóng, nên không giữ, kẻo lần mở sau hiện giờ cũ.
    var at by if (save != null) rememberSaveable { at0() } else remember { at0() }
    var rep by if (save != null) rememberSaveable { rep0() } else remember { rep0() }
    // Chế độ lưu: mặc định lâu dài, nên ai không cần lưu tạm thì không phải chạm thêm gì.
    var temp by if (save != null) rememberSaveable { mutableStateOf(f.note.temp) } else remember { mutableStateOf(f.note.temp) }
    var hour by if (save != null) rememberSaveable { mutableStateOf<Long?>(null) } else remember { mutableStateOf<Long?>(null) }   // mốc của nút Sau 1 giờ
    AlertDialog(onDismissRequest = close, title = { Text(if (save != null) "Nhắc lúc nào?" else if (old?.at != null) "Đổi lịch nhắc" else "Nhắc xem lại") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            NotifyBanner(app)
            if (skip != null) Text("Giờ nhắc đã chọn trước đó đã qua. Hãy chọn giờ khác, hoặc lưu mà không nhắc.", color = MaterialTheme.colorScheme.error)
            Text(at?.let { moment(it) } ?: "Chọn lúc cần xem lại", style = MaterialTheme.typography.titleMedium)
            val today = LocalDate.now()
            if (day != null) Text((if (day.second) "Hết hạn ngày " else "Ngày trong ghi nhớ: ") + "%02d/%02d/%04d".format(day.first.dayOfMonth, day.first.monthValue, day.first.year), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (near.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { near.forEach { (l, d) -> FilterChip(at == nine(d), { at = nine(d) }, { Text(l) }) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Giờ đang chọn sáng lên ngay trên nút vừa bấm. Không trùng nút nào thì là giờ tự chọn.
                fun time(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val quick = listOfNotNull(if (LocalTime.now().hour < 20) "Tối nay 20:00" to time(today, 20) else null, "Sáng mai 9:00" to time(today.plusDays(1), 9), "Tuần sau" to time(today.plusWeeks(1), 9), "Tháng sau" to time(today.plusMonths(1), 9))
                FilterChip(at != null && at == hour, { at = System.currentTimeMillis() + 3_600_000; hour = at }, { Text("Sau 1 giờ") })
                quick.forEach { (l, t) -> FilterChip(at == t, { at = t }, { Text(l) }) }
                FilterChip(at != null && at != hour && quick.none { it.second == at } && near.none { nine(it.second) == at }, { pick(ctx) { at = it } }, { Text("Chọn ngày giờ") })
            }
            Text("Chế độ lưu", style = MaterialTheme.typography.titleSmall)
            ModeRows(temp) { temp = it }
            Text("Lặp lại", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Repeat.entries.forEach { r -> FilterChip(rep == r, { rep = r }, { Text(r.label) }) } }
            Text("Để tiết kiệm pin, máy có thể báo trễ vài phút. Việc cần đúng giờ nên đặt trong Lịch Việt.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = {
        TextButton({
            val t = at!!
            if (t <= System.currentTimeMillis()) toast(ctx, "Thời điểm này đã qua, hãy chọn lúc khác")
            else if (save != null) { close(); save(if (old != null && t == old.at && rep == old.repeat) old else Plan(t, rep, t), temp) }
            else {
                // Mở ra rồi lưu mà không đổi gì thì giữ nguyên giờ gốc của chuỗi lặp.
                app.scope.launch { app.repo.remind(f.note.id, if (old != null && t == old.at && rep == old.repeat) old.seen() else Plan(t, rep, t), temp) }; chosen(); close()
            }
        }, enabled = at != null) { Text(if (save != null) "Lưu & nhắc" else "Lưu nhắc") }
    }, dismissButton = {
        Row {
            if (old != null && save == null) TextButton({ app.scope.launch { app.repo.remind(f.note.id, null) }; chosen(); close() }) { Text("Tắt nhắc") }
            if (skip != null) TextButton({ close(); skip() }) { Text("Lưu, không nhắc") }
            TextButton(close) { Text(if (save != null) "Quay lại" else "Đóng") }
        }
    })
}

/** Nhắc sau: chỉ hoãn lần này, lịch lặp giữ nguyên. */
@Composable
fun LaterDialog(app: App, f: Full, close: () -> Unit) {
    val ctx = LocalContext.current
    fun put(t: Long) { if (t <= System.currentTimeMillis()) toast(ctx, "Thời điểm này đã qua, hãy chọn lúc khác") else { app.scope.launch { app.remind.later(f.note.id, t) }; close() } }
    fun at(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val p = f.reminder?.plan
    AlertDialog(onDismissRequest = close, title = { Text("Nhắc sau") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (p != null && p.repeat != Repeat.NONE) Text("Chỉ hoãn lần này. Lịch lặp ${p.repeat.label.lowercase()} không đổi.")
            TextButton({ put(System.currentTimeMillis() + 3_600_000) }) { Text("Sau 1 giờ") }
            if (LocalTime.now().hour < 20) TextButton({ put(at(LocalDate.now(), 20)) }) { Text("Tối nay 20:00") }
            TextButton({ put(at(LocalDate.now().plusDays(1), 9)) }) { Text("Sáng mai 9:00") }
            TextButton({ pick(ctx) { put(it) } }) { Text("Chọn ngày giờ") }
        }
    }, confirmButton = { TextButton(close) { Text("Đóng") } })
}

private fun pick(c: Context, ok: (Long) -> Unit) {
    val n = LocalDateTime.now().plusHours(1)
    DatePickerDialog(c, { _, y, m, d ->
        TimePickerDialog(c, { _, h, mi -> ok(LocalDateTime.of(y, m + 1, d, h, mi).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }, n.hour, 0, true).show()
    }, n.year, n.monthValue - 1, n.dayOfMonth).show()
}
