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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.App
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
fun Due(app: App, go: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val all by remember { app.repo.dao.active() }.collectAsState(null)
    var plan by remember { mutableStateOf<Full?>(null) }
    plan?.let { f -> PlanDialog(app, f) { plan = null } }
    var later by remember { mutableStateOf<Full?>(null) }
    later?.let { f -> LaterDialog(app, f) { later = null } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
        Text("Nhắc lại", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        NotifyBanner(app)
        val list = all ?: return@Column
        val due = list.filter { it.reminder?.due == true }.sortedBy { it.reminder!!.dueAt }
        val soon = list.filter { it.reminder?.plan?.next != null && !it.reminder.due }.sortedBy { it.reminder!!.plan.next }
        if (due.isNotEmpty()) Text("Đến hạn", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        due.forEach { f ->
            Panel {
                Row2(app, f, "Hẹn lúc " + moment(f.reminder!!.dueAt!!), Modifier.clickable { go("note:${f.note.id}") })
                Row(Modifier.padding(start = 14.dp, end = 14.dp), Arrangement.spacedBy(8.dp)) {
                    Button({ scope.launch { app.remind.seen(f.note.id) } }, Modifier.weight(1f)) { Text("Đã xem") }
                    FilledTonalButton({ later = f }, Modifier.weight(1f)) { Text("Nhắc sau") }
                }
                TextButton({ plan = f }, Modifier.padding(horizontal = 6.dp)) { Text("Đổi lịch") }
            }
        }
        if (soon.isNotEmpty()) Text("Sắp tới", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (soon.isNotEmpty()) Panel { soon.forEachIndexed { i, f ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row2(app, f, whenText(f.reminder!!.plan), Modifier.clickable { go("note:${f.note.id}") })
        } }
        if (due.isEmpty() && soon.isEmpty()) Empty("Chưa có lời nhắc", "Mở một ghi nhớ rồi bấm Nhắc lại để hẹn ngày xem lại.", Ic.bell, Hue.AMBER)
        // Ghi nhớ cũ hiện trong app thôi, không gửi thông báo.
        val old = System.currentTimeMillis() - 90 * 86_400_000L
        val cold = list.filter { (it.note.viewedAt ?: it.note.createdAt) < old && it.reminder == null }.sortedBy { it.note.viewedAt ?: it.note.createdAt }.take(5)
        if (cold.isNotEmpty()) {
            Text("Đã lưu lâu chưa xem", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Panel { cold.forEach { f -> Row2(app, f, "Lưu ngày " + day(f.note.createdAt), Modifier.clickable { go("note:${f.note.id}") }) } }
        }
    }
}

fun whenText(p: Plan) = (p.next?.let { moment(it) } ?: "Đã nhắc xong") + if (p.repeat != Repeat.NONE) ", lặp " + p.repeat.label.lowercase() else ""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanDialog(app: App, f: Full, start: Long? = null, close: () -> Unit) {
    val ctx = LocalContext.current
    val old = f.reminder?.plan
    var at by remember { mutableStateOf(start ?: old?.at) }
    var rep by remember { mutableStateOf(old?.repeat ?: Repeat.NONE) }
    fun put(d: LocalDate, h: Int, m: Int = 0) { at = d.atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    AlertDialog(onDismissRequest = close, title = { Text(if (old?.at != null) "Đổi lịch nhắc" else "Nhắc xem lại") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            NotifyBanner(app)
            Text(at?.let { moment(it) } ?: "Chọn lúc cần xem lại", style = MaterialTheme.typography.titleMedium)
            val today = LocalDate.now()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SuggestionChip({ at = System.currentTimeMillis() + 3_600_000 }, { Text("Sau 1 giờ") })
                if (LocalTime.now().hour < 20) SuggestionChip({ put(today, 20) }, { Text("Tối nay 20:00") })
                SuggestionChip({ put(today.plusDays(1), 9) }, { Text("Sáng mai 9:00") })
                SuggestionChip({ put(today.plusWeeks(1), 9) }, { Text("Tuần sau") })
                SuggestionChip({ put(today.plusMonths(1), 9) }, { Text("Tháng sau") })
                SuggestionChip({ pick(ctx) { at = it } }, { Text("Chọn ngày giờ") })
            }
            Text("Lặp lại", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Repeat.entries.forEach { r -> FilterChip(rep == r, { rep = r }, { Text(r.label) }) } }
            Text("Để tiết kiệm pin, máy có thể báo trễ vài phút. Việc cần đúng giờ nên đặt trong Lịch Việt.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = {
        TextButton({
            val t = at!!
            if (t <= System.currentTimeMillis()) toast(ctx, "Thời điểm này đã qua, hãy chọn lúc khác")
            else {
                // Mở ra rồi lưu mà không đổi gì thì giữ nguyên giờ gốc của chuỗi lặp.
                app.scope.launch { app.repo.remind(f.note.id, if (old != null && t == old.at && rep == old.repeat) old.seen() else Plan(t, rep, t)) }; close()
            }
        }, enabled = at != null) { Text("Lưu nhắc") }
    }, dismissButton = {
        Row {
            if (old != null) TextButton({ app.scope.launch { app.repo.remind(f.note.id, null) }; close() }) { Text("Tắt nhắc") }
            TextButton(close) { Text("Đóng") }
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
