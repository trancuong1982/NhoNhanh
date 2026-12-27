package vn.tomtom.nhonhanh

import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Icon ngoài màn hình chính phải là tia sét trắng nền indigo, nằm trọn trong mọi kiểu cắt của launcher, và có lớp một màu. */
@RunWith(AndroidJUnit4::class)
class IconAppTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext
    private fun ve(d: Drawable, n: Int = 432) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, n, n); d.draw(Canvas(it)) }
    @Test fun iconLaTiaSetTrangNenIndigo() {
        val i = c.packageManager.getApplicationIcon(c.packageName) as AdaptiveIconDrawable
        val nen = ve(i.background); listOf(0 to 0, 216 to 216, 431 to 431).forEach { (x, y) -> assertEquals(0xFF5146C9.toInt(), nen.getPixel(x, y)) }
        val net = ve(i.foreground); var xa = 0.0; var l = 432; var t = 432; var r = 0; var b = 0
        for (y in 0 until 432) for (x in 0 until 432) { val p = net.getPixel(x, y); if (Color.alpha(p) > 40) { if (Color.alpha(p) == 255) assertEquals(Color.WHITE, p); xa = maxOf(xa, Math.hypot(x - 215.5, y - 215.5)); l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y) } }
        assertTrue("nét ra ngoài vùng an toàn 66dp: $xa", xa < 33 * 4); assertEquals("lệch tâm ngang", 216.0, (l + r) / 2.0, 6.0); assertEquals("lệch tâm dọc", 216.0, (t + b) / 2.0, 6.0); assertTrue("hình quá nhỏ", b - t > 120)
        // Đặc ở giữa, trống ở bốn góc: là tia sét, không còn hình dấu trang cũ.
        assertEquals(255, Color.alpha(net.getPixel(216, 216))); listOf(150 to 150, 282 to 282).forEach { (x, y) -> assertEquals(0, Color.alpha(net.getPixel(x, y))) }
        val tam = Bitmap.createBitmap(1080, 700, Bitmap.Config.ARGB_8888); val k = Canvas(tam).apply { drawColor(0xFF8FA3B8.toInt()) }
        fun dat(x: Float, y: Float, s: Int, mat: Path, nenMau: Drawable, tren: Drawable) { k.save(); k.translate(x, y); k.clipPath(mat); val e = s / 4; listOf(nenMau, tren).forEach { it.setBounds(-e, -e, s + e, s + e); it.draw(k) }; k.restore() }
        fun tron(s: Float) = Path().apply { addOval(0f, 0f, s, s, Path.Direction.CW) }
        fun vuong(s: Float, g: Float) = Path().apply { addRoundRect(0f, 0f, s, s, s * g, s * g, Path.Direction.CW) }
        dat(40f, 40f, 280, tron(280f), i.background, i.foreground); dat(370f, 40f, 280, vuong(280f, .28f), i.background, i.foreground); dat(700f, 40f, 280, vuong(280f, .1f), i.background, i.foreground)
        listOf(48, 72, 96, 144).fold(40f) { x, s -> dat(x, 380f, s, vuong(s.toFloat(), .28f), i.background, i.foreground); x + s + 30 }
        if (Build.VERSION.SDK_INT >= 33) { val m = i.monochrome; assertNotNull("thiếu lớp một màu", m); dat(520f, 380f, 240, tron(240f), ColorDrawable(0xFFDCE1FF.toInt()), m!!.mutate().apply { setTint(0xFF2A3678.toInt()) }); dat(790f, 380f, 240, tron(240f), ColorDrawable(0xFF2A3678.toInt()), m.apply { setTint(0xFFDCE1FF.toInt()) }) }
        val f = java.io.File(c.getExternalFilesDir(null), "74-icon.png"); f.outputStream().use { tam.compress(Bitmap.CompressFormat.PNG, 100, it) }
        listOf("mkdir -p /sdcard/nnshot", "cp ${f.path} /sdcard/nnshot/74-icon.png").forEach { s -> ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(s)).use { it.readBytes() } }
    }
}
