package vn.tomtom.nhonhanh

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import vn.tomtom.nhonhanh.ui.*
import java.io.IOException

/** Hỏi bản mới với câu trả lời giả, và các màn mới của 0.4.1. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CapNhatTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule(order = 1) val dungHinh = DungHinhThat { ui }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as App
    private fun xoa() = app.getSharedPreferences("cap_nhat", Context.MODE_PRIVATE).edit().clear().commit()
    @Before fun dau() { xoa() }
    @After fun cuoi() { xoa() }
    private fun chup(ten: String) { ui.waitForIdle(); Thread.sleep(600); ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p /sdcard/nnshot/$ten.png")).use { it.readBytes() } }
    private fun tra(ban: String, vararg url: String) = """{"tag_name":"$ban","assets":[${url.joinToString(",") { """{"browser_download_url":"$it","size":33000000}""" }}]}"""
    private val dung = "https://github.com/trancuong1982/NhoNhanh/releases/download/v9.9.9/NhoNhanh-9.9.9.apk"
    private fun hoi(f: () -> String): Update = runBlocking { Update(app, app.scope, f).also { u -> u.check(); withTimeout(5000) { while (u.state.value == Update.State.Busy) delay(20) } } }

    private fun tep(ban: String) = "https://github.com/trancuong1982/NhoNhanh/releases/download/v$ban/NhoNhanh-$ban.apk"
    private val nay = BuildConfig.VERSION_NAME.substringBefore('-')

    @Test fun coBanMoiThiNhoLaiVaTuHet() {
        // Có lẫn tệp khác thì vẫn chọn đúng tệp cài chính thức.
        assertEquals(dung, hoi { tra("v9.9.9", dung.replace(".apk", ".json"), dung.replace("9.9.9.apk", "9.9.9-thu.200.apk"), dung) }.found.value!!.url)
        assertEquals("mở lại app vẫn nhớ", "9.9.9", Update(app, app.scope) { "" }.found.value!!.name)
        hoi { tra("v$nay", tep(nay)) }.let { if ("-rc" in BuildConfig.VERSION_NAME) assertEquals("bản ứng viên phải thấy bản chính thức cùng số", nay, it.found.value!!.name) else { assertEquals(Update.State.Latest, it.state.value); assertNull(it.found.value) } }
        hoi { tra("v0.4.2", tep("0.4.2")) }.let { assertEquals(Update.State.Latest, it.state.value); assertNull(it.found.value) }
        assertNull(Update(app, app.scope) { "" }.found.value)
        hoi { tra("v0.4.0", tep("0.4.0")) }.let { assertEquals("bản trên trang cũ hơn máy", Update.State.Latest, it.state.value); assertNull(it.found.value) }
        fun nho(ten: String, url: String) = app.getSharedPreferences("cap_nhat", Context.MODE_PRIVATE).edit().putString("name", ten).putString("url", url).commit()
        nho("0.4.0", tep("0.4.0")); assertNull("đã cài bản mới hơn thì hết mời", Update(app, app.scope) { "" }.found.value)
        nho("9.9.9", "https://example.com/NhoNhanh-9.9.9.apk"); assertNull("liên kết lạ đã lưu cũng không dùng", Update(app, app.scope) { "" }.found.value)
    }
    /** Mọi câu trả lời lạ phải báo lỗi: không mời cập nhật, và cũng không được nói đang dùng bản mới nhất. */
    @Test fun traLoiLaPhaiBaoLoi() {
        val kho = "https://github.com/trancuong1982/NhoNhanh/releases/download"
        val la = linkedMapOf<String, () -> String>("rỗng" to { "" }, "trang web" to { "<html>" }, "không có gì" to { "{}" }, "không có tệp" to { tra("v9.9.9") }, "mất mạng" to { throw IOException("x") },
            "bản nháp" to { tra("v9.9.9", dung).replaceFirst("{", """{"draft":true,""") }, "bản xem trước" to { tra("v9.9.9", dung).replaceFirst("{", """{"prerelease":true,""") },
            "tệp chưa tải lên xong" to { tra("v9.9.9", dung).replace("\"size\"", "\"state\":\"starter\",\"size\"") })
        listOf("", "9.9.9", "v9.9", "v9.9.9-thu.200", "thu/9.9.9-thu.200", "v9.9.9.9", "v9.x.9", "latest", "v$nay-thu.1").forEach { la["thẻ '$it'"] = { tra(it, "$kho/$it/NhoNhanh-9.9.9.apk", dung) } }
        listOf("https://example.com/NhoNhanh-9.9.9.apk", dung.replace("https", "http"), dung.replace("trancuong1982", "nguoi-khac"), dung.replace("/NhoNhanh/", "/KhoKhac/"), "$kho/thu%2F9.9.9-thu.200/NhoNhanh-9.9.9-thu.200.apk",
            "$kho/v9.9.9/NhoNhanh-9.9.9-thu.200.apk", "$kho/v9.9.8/NhoNhanh-9.9.9.apk", "$kho/v9.9.9/NhoNhanh-9.9.8.apk", "$kho/v9.9.9/../../../../../ai/do.apk", "$dung?x=1", "$dung.exe", " $dung", "https://github.com.example.com/trancuong1982/NhoNhanh/releases/download/v9.9.9/NhoNhanh-9.9.9.apk").forEach { la["tệp $it"] = { tra("v9.9.9", it) } }
        la.forEach { (ten, f) -> val u = hoi(f); assertTrue("$ten: ${u.state.value}", u.state.value is Update.State.Failed); assertNull(ten, u.found.value) }
    }
    @Test fun loiMangKhongLamMatBanDaBiet() { hoi { tra("v9.9.9", dung) }; val u = hoi { throw IOException() }; assertEquals("9.9.9", u.found.value!!.name) }

    @Test fun theCapNhatVaTrangNhomOMoiCo() {
        val moi = listOf(360, 412).flatMap { w -> listOf(1f, 2f).flatMap { f -> listOf(false, true).map { Triple(w, f, it) } } }
        var co by mutableStateOf(moi[0]); var man by mutableStateOf(0)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.first.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.second) then DeviceConfigurationOverride.DarkMode(co.third)) { NhoTheme {
            if (man == 0) Column(Modifier.padding(16.dp)) { UpdateCard(Update.New("9.9.9", dung, 33_000_000)) } else Main(app, remember { mutableStateOf("groups") }) } } }
        for (m in 0..1) { man = m; moi.forEach { co = it; ui.waitForIdle(); val t = if (m == 0) "Tải bản chính" else "Thêm nhóm"
            ui.waitUntil(10_000) { ui.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
            if (m == 1) ui.onNodeWithText(t).performScrollTo()
            // Vừa đổi cỡ màn thì bố cục cần một nhịp mới xong; quá 5 giây chưa thấy là lỗi thật.
            try { ui.waitUntil(5000) { runCatching { ui.onNodeWithText(t).assertIsDisplayed() }.isSuccess } } catch (e: Throwable) { chup("99-loi-the"); throw AssertionError("$t không thấy ở $it, vị trí ${ui.onNodeWithText(t).fetchSemanticsNode().boundsInRoot}", e) }
            ui.onNodeWithText(t).assertHeightIsAtLeast(48.dp)
            if (it.first == 412 && it.second == 1f) chup("5$m-${if (m == 0) "the-cap-nhat" else "nhom"}-${if (it.third) "toi" else "sang"}") } }
    }
    @Test fun caiDatDuMucVaMoDuocNhom() {
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("settings") }) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithText("8 nhóm", substring = true).fetchSemanticsNodes().isNotEmpty() }; chup("52-cai-dat-tren")
        listOf("Sao lưu và khôi phục", "Khóa app", "Thêm widget ra màn hình chính", "Kiểm tra bản mới", "Nhớ Nhanh ${BuildConfig.VERSION_NAME}").forEach { ui.onNodeWithText(it).performScrollTo().assertIsDisplayed() }; chup("53-cai-dat-duoi"); assertEquals("đã bỏ mục Mở trang tải", 0, ui.onAllNodesWithText("Mở trang tải", substring = true).fetchSemanticsNodes().size); ui.onNodeWithText("Nhớ Nhanh ${BuildConfig.VERSION_NAME}").assertHasClickAction()
        val y = listOf("Sao lưu, khôi phục", "Nhắc lại", "Bảo mật", "Cập nhật", "Giao diện", "Ghi nhanh", "Tìm kiếm", "Widget", "Hướng dẫn", "Giới thiệu").map { t -> ui.onAllNodes(hasText(t) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading)).fetchSemanticsNodes().single().positionInRoot.y }; assertEquals("mười mục đúng thứ tự", y.sorted(), y)
        ui.onNodeWithText("Thêm widget ra màn hình chính").performScrollTo().performClick(); ui.onNodeWithText("Đóng").assertIsDisplayed(); chup("77-them-widget"); ui.onNodeWithText("Đóng").performClick()
        ui.onNodeWithText("Nhóm").performScrollTo().performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Thêm nhóm").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Quay lại").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Kiểm tra bản mới").fetchSemanticsNodes().isNotEmpty() }
    }
}
