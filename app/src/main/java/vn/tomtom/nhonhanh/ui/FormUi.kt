package vn.tomtom.nhonhanh.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.time.LocalDate

fun iconOf(f: Form): Pair<ImageVector, Hue> = when (f) { Form.CONTACT -> Ic.person to Hue.PURPLE; Form.PURCHASE -> Ic.cart to Hue.ORANGE; Form.WARRANTY -> Ic.done to Hue.GREEN; Form.MEETING -> Ic.work to Hue.BLUE; Form.PAPER -> Ic.doc to Hue.INDIGO; Form.TRIP -> Ic.flight to Hue.TEAL }

/** Chọn mẫu. Ghi nhớ thường là mặc định, mẫu chỉ thêm vài ô gợi sẵn. */
@Composable
fun FormChip(now: Form?, enabled: Boolean, pick: (Form?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        FilterChip(now != null, { menu = true }, { Text(if (now == null) "Mẫu ▾" else "Mẫu: ${now.label} ▾") }, enabled = enabled, leadingIcon = { val (i, h) = now?.let { iconOf(it) } ?: (Ic.note to Hue.SLATE); Icon(i, null, Modifier.size(18.dp), tint = if (enabled) h.ink() else LocalContentColor.current) })
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Ghi nhớ thường") }, { menu = false; pick(null) }, leadingIcon = { Icon(Ic.note, null, tint = Hue.SLATE.ink()) })
            Form.entries.forEach { f -> DropdownMenuItem({ Text(f.label) }, { menu = false; pick(f) }, leadingIcon = { val (i, h) = iconOf(f); Icon(i, null, tint = h.ink()) }) }
        }
    }
}

/** Các ô của mẫu trên màn soạn, cộng những ô đã điền từ mẫu trước. */
@Composable
fun FormFields(app: App, note: Full, form: Form?, body: String, values: Map<String, String>, lock: Boolean, set: (String, String) -> Unit) {
    val rest = note.fields.filter { form?.slot(it.key) == null && !values[it.key].isNullOrEmpty() }
    if (form == null && rest.isEmpty()) return
    val pieces by remember(note.note.id) { app.repo.dao.watchPieces(note.note.id) }.collectAsState(emptyList())
    var hints by remember { mutableStateOf(emptyMap<String, Fact>()) }
    LaunchedEffect(form, body, pieces, values) { delay(300); hints = if (form == null) emptyMap() else withContext(Dispatchers.Default) { Form.fill(form, values, Facts.of(listOf(Part(body)) + pieces.map { Part(it.text.take(20_000), it.attachmentId, it.page) })) } }
    Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Text(form?.let { "${it.label}: điền ô nào cũng được" } ?: "Thông tin đã điền", fontWeight = FontWeight.SemiBold)
        form?.slots?.forEach { s -> key(s.key) { One(s, values[s.key].orEmpty(), lock) { set(s.key, it) }
            // Ô vừa có chữ thì gợi ý của nó tắt ngay, không đợi lượt tính sau.
            hints[s.key]?.takeIf { values[s.key].isNullOrBlank() }?.let { h -> SuggestionChip({ set(s.key, h.value) }, { Text("Gợi ý: ${h.value}") }, enabled = !lock) } } }
        if (form != null && rest.isNotEmpty()) Text("Giữ lại từ mẫu trước", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        rest.forEach { f -> key(f.key) { One(Slot(f.key, f.label, long = f.value.length > 60), values[f.key].orEmpty(), lock) { set(f.key, it) } } }
    } }
}

@Composable
private fun One(s: Slot, v: String, lock: Boolean, set: (String) -> Unit) {
    val ctx = LocalContext.current
    val date = s.kind == FactKind.DATE
    val vague = date && v.isNotBlank() && Facts.day(v) == null
    OutlinedTextField(v, { if (!lock) set(it) }, Modifier.fillMaxWidth(), readOnly = lock, label = { Text(s.label) }, singleLine = !s.long && s.kind != FactKind.ADDRESS, minLines = if (s.long) 2 else 1, shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = when (s.kind) { FactKind.PHONE -> KeyboardType.Phone; FactKind.EMAIL -> KeyboardType.Email; FactKind.URL -> KeyboardType.Uri; else -> KeyboardType.Text }),
        supportingText = if (vague) { { Text("Chưa đủ ngày/tháng/năm nên chưa tạo nhắc được") } } else null,
        trailingIcon = if (date) { { IconBtn(Ic.event, "Chọn ngày cho ${s.label}") { if (!lock) { val d = Facts.day(v) ?: LocalDate.now(); DatePickerDialog(ctx, { _, y, m, x -> set("%02d/%02d/%04d".format(x, m + 1, y)) }, d.year, d.monthValue - 1, d.dayOfMonth).show() } } } } else null)
}

/** Các ô đã điền trên màn chi tiết, có thao tác đúng với từng loại. */
@Composable
fun FieldsPanel(full: Full, locked: Boolean, remind: (LocalDate, Boolean) -> Unit) {
    val l = full.fields; if (l.isEmpty()) return
    val form = Form.of(full.note.template); val ctx = LocalContext.current
    val big = LocalDensity.current.fontScale > 1.3f
    Column {
        Head(form?.label ?: "Thông tin đã điền")
        Panel(Modifier.fillMaxWidth()) { l.forEachIndexed { i, f ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val k = form?.slot(f.key)?.kind; val day = if (k == FactKind.DATE) Facts.day(f.value) else null
            val act: Pair<String, () -> Unit>? = when {
                k == FactKind.PHONE && Facts.clean(k, f.value) != null -> "Gọi" to { launch(ctx, k, Facts.clean(k, f.value)!!) }
                k == FactKind.EMAIL && Facts.clean(k, f.value) != null -> "Soạn thư" to { launch(ctx, k, f.value.trim()) }
                k == FactKind.URL && Facts.safeUrl(f.value) != null -> "Mở link" to { launch(ctx, k, f.value) }
                k == FactKind.ADDRESS -> "Bản đồ" to { launch(ctx, k, f.value) }
                day != null && day.isAfter(LocalDate.now()) && !locked -> "Tạo nhắc" to { remind(day, f.key == "expires") }
                else -> null
            }
            @Composable fun words(m: Modifier) = Column(m) { Text(f.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(f.value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold) }
            @Composable fun button() = act?.let { (t, run) -> FilledTonalButton(run, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t) } }
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (big) Column(Modifier.weight(1f)) { words(Modifier); button() } else { words(Modifier.weight(1f)); button() }
                IconBtn(Ic.copy, "Sao chép ${f.label}", MaterialTheme.colorScheme.onSurfaceVariant) { copyText(ctx, f.value) }
            }
        } }
    }
}
