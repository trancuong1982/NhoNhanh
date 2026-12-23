package vn.tomtom.nhonhanh

import android.app.UiAutomation
import android.view.accessibility.AccessibilityNodeInfo

/** Cửa sổ trên cùng. Đóng hộp báo trình khởi chạy của máy ảo bị treo; hộp báo về chính Nhớ Nhanh thì là lỗi, không bao giờ bỏ qua. */
fun UiAutomation.tren(): AccessibilityNodeInfo? {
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
