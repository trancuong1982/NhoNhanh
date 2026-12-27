package vn.tomtom.nhonhanh

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.ui.Gate
import vn.tomtom.nhonhanh.ui.FilterChip
import vn.tomtom.nhonhanh.ui.NhoTheme

class WidgetSetup : ComponentActivity() {
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val kind = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className
        val app = application as App
        if (kind == null || app.broken != null || app.changing.value) { finish(); return }
        val f = WidgetConf(this, id)
        val list = kind != QuickWidget::class.java.name && kind != BarWidget::class.java.name
        setContent { NhoTheme { Gate(app) { Surface(Modifier.fillMaxSize()) {
            var act by remember { mutableStateOf(f.act) }
            var theme by remember { mutableIntStateOf(f.theme) }
            var big by remember { mutableStateOf(f.big) }
            var show by remember { mutableStateOf(f.show) }
            var group by remember { mutableStateOf(f.group) }
            val groups by remember { app.repo.dao.collections() }.collectAsState(emptyList())
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Text("Cài đặt widget", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (kind == QuickWidget::class.java.name) {
                    Text("Khi chạm vào")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Widgets.actions.forEach { (k, l, _) -> FilterChip(act == k, { act = k }, { Text(l) }) } }
                } else {
                    Text("Màu nền")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Theo máy", "Sáng", "Tối").forEachIndexed { i, l -> FilterChip(theme == i, { theme = i }, { Text(l) }) } }
                }
                if (list) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Chữ lớn", Modifier.weight(1f)); Switch(big, { big = it }) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hiện tên ghi nhớ trên widget")
                            Text(if (app.lock.on) "Đang bật khóa app nên widget luôn ẩn nội dung." else "Ai cầm máy cũng đọc được. Ghi nhớ đã đặt riêng tư vẫn ẩn.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(show, { show = it }, enabled = !app.lock.on)
                    }
                }
                if (kind == PinWidget::class.java.name) {
                    Text("Chỉ lấy từ nhóm")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(group == null, { group = null }, { Text("Tất cả") })
                        groups.filter { !it.hidden }.forEach { g -> FilterChip(group == g.id, { group = g.id }, { Text(g.name) }) }
                    }
                }
                Button({
                    f.act = act; f.theme = theme; f.big = big; f.show = show; f.group = group
                    app.scope.launch { Widgets.draw(app, id) }
                    setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Xong") }
            }
        } }; vn.tomtom.nhonhanh.ui.Changing(app) } }
    }
}
