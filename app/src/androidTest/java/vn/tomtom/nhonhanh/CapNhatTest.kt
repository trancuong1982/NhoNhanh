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

    @Test fun coBanMoiThiNhoLaiVaTuHet() {
        assertEquals(dung, hoi { tra("v9.9.9", "https://github.com/trancuong1982/NhoNhanh/releases/download/v9.9.9/NhoNhanh-9.9.9.json", dung) }.found.value!!.url)
        assertEquals("mở lại app vẫn nhớ", "9.9.9", Update(app, app.scope) { "" }.found.value!!.name)
        hoi { tra("v${BuildConfig.VERSION_NAME.substringBefore('-')}", dung) }.let { assertEquals(Update.State.Latest, it.state.value); assertNull(it.found.value) }
        assertNull(Update(app, app.scope) { "" }.found.value)
        app.getSharedPreferences("cap_nhat", Context.MODE_PRIVATE).edit().putString("name", "0.4.0").putString("url", dung).commit()
        assertNull("đã cài bản mới hơn thì hết mời", Update(app, app.scope) { "" }.found.value)
    }
    @Test fun traLoiLaThiKhongMoi() {
        listOf<() -> String>({ "" }, { "<html>" }, { "{}" }, { tra("v9.9.9") }, { tra("v9.9.9", "https://example.com/NhoNhanh.apk") }, { tra("v9.9.9", "http://github.com/trancuong1982/NhoNhanh/releases/download/x.apk") },
            { tra("v9.9.9", "https://github.com/nguoi-khac/NhoNhanh/releases/download/x.apk") }, { throw IOException("mất mạng") }).forEach { f -> val u = hoi(f); assertTrue(u.state.value is Update.State.Failed); assertNull(u.found.value) }
    }
    @Test fun loiMangKhongLamMatBanDaBiet() { hoi { tra("v9.9.9", dung) }; val u = hoi { throw IOException() }; assertEquals("9.9.9", u.found.value!!.name) }

    @Test fun theCapNhatVaTrangNhomOMoiCo() {
        val moi = listOf(360, 412).flatMap { w -> listOf(1f, 2f).flatMap { f -> listOf(false, true).map { Triple(w, f, it) } } }
        var co by mutableStateOf(moi[0]); var man by mutableStateOf(0)
        ui.moManThat { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(co.first.dp, 640.dp)) then DeviceConfigurationOverride.FontScale(co.second) then DeviceConfigurationOverride.DarkMode(co.third)) { NhoTheme {
            if (man == 0) Column(Modifier.padding(16.dp)) { UpdateCard(Update.New("9.9.9", dung, 33_000_000)) } else Main(app, remember { mutableStateOf("groups") }) } } }
        for (m in 0..1) { man = m; moi.forEach { co = it; ui.waitForIdle(); val t = if (m == 0) "Tải bản chính" else "Thêm nhóm"
            ui.waitUntil(10_000) { ui.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
            if (m == 1) ui.onNodeWithText(t).performScrollTo(); ui.onNodeWithText(t).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            if (it.first == 412 && it.second == 1f) chup("5$m-${if (m == 0) "the-cap-nhat" else "nhom"}-${if (it.third) "toi" else "sang"}") } }
    }
    @Test fun caiDatDuMucVaMoDuocNhom() {
        ui.moManThat { NhoTheme { Main(app, remember { mutableStateOf("settings") }) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithText("8 nhóm", substring = true).fetchSemanticsNodes().isNotEmpty() }; chup("52-cai-dat-tren")
        listOf("Sao lưu và khôi phục", "Khóa app", "Mở trang tải").forEach { ui.onNodeWithText(it).performScrollTo().assertIsDisplayed() }; chup("53-cai-dat-duoi")
        ui.onNodeWithText("Nhóm").performScrollTo().performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Thêm nhóm").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Quay lại").performClick(); ui.waitUntil(5000) { ui.onAllNodesWithText("Kiểm tra bản mới").fetchSemanticsNodes().isNotEmpty() }
    }
}
