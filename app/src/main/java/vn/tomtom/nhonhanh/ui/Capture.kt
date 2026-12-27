package vn.tomtom.nhonhanh.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import vn.tomtom.nhonhanh.*

private const val MIC = Manifest.permission.RECORD_AUDIO

@Composable
fun RecordScreen(app: App, id: String, done: () -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val s by app.rec.collectAsState()
    val mine = s.noteId == id
    var asked by rememberSaveable { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[MIC] == true) RecordService.send(ctx, RecordService.START, id) else denied = true
    }
    val busy = !mine && s.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING)
    val hold = !mine && s.phase == RecPhase.SAVING          // bản trước đang được cất, chỉ mất chốc lát
    val back0 = remember { asked }                          // màn này được dựng lại, không phải vừa bấm Ghi âm
    var idle by remember { mutableStateOf(false) }
    fun begin() {
        asked = true; idle = false
        if (ctx.checkSelfPermission(MIC) == PackageManager.PERMISSION_GRANTED) RecordService.send(ctx, RecordService.START, id)
        else ask.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(MIC, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(MIC))
    }
    var refused by remember { mutableStateOf(false) }       // lúc vào đang có bản khác ghi dở: đợi người dùng bấm, không tự ghi về sau
    LaunchedEffect(hold) { if (asked || mine || refused) return@LaunchedEffect; if (!busy) begin() else if (!hold) refused = true }
    // Phiên này đã xong trong lúc người dùng ở màn khác, hoặc lệnh ghi không được nhận: không để màn đứng mãi ở "Đang mở micro".
    LaunchedEffect(mine, busy) {
        idle = false
        if (mine || busy || !asked) return@LaunchedEffect
        repeat(15) { if (back0 && app.repo.dao.session(id) != null) { done(); return@LaunchedEffect }; kotlinx.coroutines.delay(200) }
        idle = true
    }
    LaunchedEffect(s.phase, mine) { if (mine && s.phase == RecPhase.DONE) { s.message?.let { toast(ctx, it) }; done() } }
    val live = mine && s.phase in setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING)
    // Rời màn hình lúc đang ghi thì vẫn ghi tiếp và có thông báo; không âm thầm hủy.
    BackHandler { if (live) toast(ctx, "Vẫn đang ghi âm. Quay lại từ dải Đang ghi âm ở Tổng quan."); back() }
    val notify = onResume { androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled() }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Title("Ghi âm", Modifier.weight(1f))
            if (!live) IconBtn(Ic.close, "Đóng") { back() }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            when {
                denied -> {
                    Text("Cần quyền micro để ghi âm. Quyền này chỉ dùng khi bấm Ghi âm hoặc Nói.", textAlign = TextAlign.Center)
                    Button({ ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Mở cài đặt quyền") }
                }
                hold -> Text("Đang cất bản ghi trước. Xong là ghi được ngay.", textAlign = TextAlign.Center)
                busy -> Text("Đang có một bản ghi âm khác. Dừng bản đó trong thông báo rồi ghi tiếp.", textAlign = TextAlign.Center)
                mine && s.phase == RecPhase.FAILED -> {
                    Text(s.message ?: "Không ghi âm được", textAlign = TextAlign.Center)
                    Button({ app.retryRaw { ok -> if (ok) done() else if (!app.failedAgain(id)) RecordService.send(ctx, RecordService.START, id) } }) { Text("Thử lại") }
                }
                !mine && (idle || refused && !asked) -> {
                    Text("Chưa ghi âm.", textAlign = TextAlign.Center)
                    Button({ begin() }) { Text("Bắt đầu ghi") }
                }
                else -> {
                    val on = mine && s.phase == RecPhase.RECORDING
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (on) { Box(Modifier.size(16.dp).background(MaterialTheme.colorScheme.error, CircleShape)); Spacer(Modifier.width(12.dp)) }
                        Text(when { on -> "Đang ghi âm"; mine && s.phase == RecPhase.PAUSED -> "Đã tạm dừng"; mine && s.phase == RecPhase.SAVING -> "Đang lưu bản ghi"; else -> "Đang mở micro" },
                            style = MaterialTheme.typography.titleMedium, color = if (on) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                    Text(clock(if (mine) s.ms else 0), fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toSp() }, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.height(84.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        (if (mine) s.levels.takeLast(28) else emptyList()).forEach { v -> Box(Modifier.width(5.dp).height((6 + 78 * kotlin.math.sqrt(v / 32767f)).dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))) }
                    }
                    Text(s.message?.takeIf { mine } ?: (if (notify) "Tắt màn hình vẫn ghi tiếp. Thông báo có nút Dừng." else "Tắt màn hình vẫn ghi tiếp. Thông báo đang tắt, muốn dừng phải mở lại app.") + " Bấm Dừng rồi Lưu để cất bản ghi. App chỉ giữ file âm thanh, không tự chép lời; muốn ra chữ thì dùng Nói thành chữ.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (live) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            val m = Modifier.weight(1f).heightIn(min = 60.dp)
            val on = s.phase == RecPhase.RECORDING
            FilledTonalButton({ RecordService.send(ctx, if (on) RecordService.PAUSE else RecordService.RESUME, id) }, m, enabled = s.phase != RecPhase.SAVING, shape = RoundedCornerShape(12.dp)) {
                Icon(if (on) Ic.pause else Ic.mic, null); Spacer(Modifier.width(8.dp)); Text(if (on) "Tạm dừng" else "Ghi tiếp")
            }
            Button({ RecordService.send(ctx, RecordService.STOP, id) }, m, enabled = s.phase != RecPhase.SAVING, shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) {
                Icon(Ic.stop, null); Spacer(Modifier.width(8.dp)); Text("Dừng")
            }
        }
    }
}

/** Nói để ghi chú: chữ hiện ra để xem lại, chỉ đưa vào ghi chú khi bấm Dùng. */
@Composable
fun Talk(close: () -> Unit, use: (String) -> Unit) {
    val ctx = LocalContext.current
    var st by remember { mutableStateOf<Dictate.State>(Dictate.State.Preparing) }
    val d = remember { Dictate(ctx) { st = it } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) d.start() else st = Dictate.State.No("Cần quyền micro để nói. Quyền này chỉ dùng khi bấm Nói hoặc Ghi âm.") }
    LaunchedEffect(Unit) { if (ctx.checkSelfPermission(MIC) == PackageManager.PERMISSION_GRANTED) d.start() else ask.launch(MIC) }
    DisposableEffect(Unit) { onDispose { d.close() } }
    val s = st
    var heard by remember(s) { mutableStateOf((s as? Dictate.State.Result)?.text.orEmpty()) }
    AlertDialog(onDismissRequest = close,
        title = { Text(when (s) { is Dictate.State.Listening -> "Đang nghe"; is Dictate.State.Result -> "Máy nghe được"; is Dictate.State.No -> "Chưa nói được"; else -> "Đang chuẩn bị" }) },
        text = { if (s is Dictate.State.Result) Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(heard, { heard = it }, Modifier.fillMaxWidth(), minLines = 3, label = { Text("Sửa nếu máy nghe nhầm") })
        } else Text(when (s) { is Dictate.State.Listening -> s.partial.ifEmpty { "Nói đi, chữ sẽ hiện ở đây. Máy chỉ lấy chữ, không giữ âm thanh." }; is Dictate.State.No -> s.why; else -> "Đang kiểm tra bộ nhận dạng trong máy." }) },
        confirmButton = { when (s) {
            is Dictate.State.Result -> TextButton({ use(heard) }, enabled = heard.isNotBlank()) { Text("Dùng") }
            is Dictate.State.Listening -> TextButton({ d.stop() }) { Text("Xong") }
            is Dictate.State.No -> if (s.canDownload) TextButton({ d.download(); toast(ctx, "Đã nhờ máy tải gói tiếng Việt"); close() }) { Text("Tải gói") }
            else -> {}
        } },
        dismissButton = { TextButton(close) { Text("Đóng") } })
}
