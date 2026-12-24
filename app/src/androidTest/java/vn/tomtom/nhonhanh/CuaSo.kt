package vn.tomtom.nhonhanh

import android.app.UiAutomation
import android.view.accessibility.AccessibilityNodeInfo

/** Cửa sổ trên cùng. Đóng hộp báo trình khởi chạy của máy ảo bị treo; hộp báo về chính Nhớ Nhanh thì là lỗi, không bao giờ bỏ qua. */
private var donLuc = 0L
fun UiAutomation.tren(): AccessibilityNodeInfo? {
    // UiAutomation giữ bộ đệm cây trợ năng và có lúc không nhận tin đổi màn: 11 lần chụp màn hình đúng lúc "không thấy chữ" đều cho thấy app đã ở đúng màn.
    if (android.os.SystemClock.uptimeMillis() - donLuc > 400) { donLuc = android.os.SystemClock.uptimeMillis(); if (android.os.Build.VERSION.SDK_INT >= 34) clearCache() else serviceInfo = serviceInfo }
    val r = rootInActiveWindow ?: return null
    if (r.packageName != "android") return r
    fun all(n: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (n == null) emptyList() else listOf(n) + (0 until n.childCount).flatMap { all(n.getChild(it)) }
    val l = all(r); val t = l.mapNotNull { it.text?.toString() }
    if (t.any { "Nhớ Nhanh" in it && ("responding" in it || "stop" in it) }) throw AssertionError("App bị treo hoặc dừng: $t")
    if (t.none { "Launcher" in it && "responding" in it }) return r
    android.util.Log.i("NNDO", "DONG HOP TRINH KHOI CHAY MAY AO: $t")
    var n: AccessibilityNodeInfo? = l.firstOrNull { it.text?.toString() == "Close app" }
    while (n != null && !n.isClickable) n = n.parent
    n?.performAction(AccessibilityNodeInfo.ACTION_CLICK); Thread.sleep(500)
    return rootInActiveWindow
}

/**
 * Khung thử Compose mặc định cho việc nền chạy tiếp ngay trên luồng nền, nên giao diện bị nhiều luồng cùng đụng vào: có lúc báo lỗi đa luồng, có lúc bỏ sót thay đổi.
 * Bộ điều phối này xếp mọi việc của giao diện vào một hàng và chạy trên luồng chính, đúng như app thật.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun motLuong(): kotlin.coroutines.CoroutineContext = kotlinx.coroutines.test.StandardTestDispatcher()
