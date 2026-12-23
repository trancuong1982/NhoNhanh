package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.data.Valve
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class VanTest {
    @Test fun dongVanThiKhongViecNaoChayThemVaMoLaiThiDuHet() = repeat(30) {
        val v = Valve(); val chay = AtomicInteger(); val gui = AtomicInteger(); var dung = false
        val t = List(6) { thread { while (!dung) { gui.incrementAndGet(); v.execute { Thread.sleep(0, 200_000); chay.incrementAndGet() }; Thread.sleep(0, 100_000) } } }
        Thread.sleep(15); assertTrue(v.close(5000)); val luc = chay.get(); Thread.sleep(15); assertEquals("còn việc chạy sau khi đóng van", luc, chay.get())
        dung = true; t.forEach { it.join() }; v.open()
        val het = System.currentTimeMillis() + 10_000; while (chay.get() < gui.get() && System.currentTimeMillis() < het) Thread.sleep(2); assertEquals("mất việc", gui.get(), chay.get())
    }
    @Test fun viecDaiQuaGioThiKhongNgatVaMoLai() {
        val v = Valve(); val giu = CountDownLatch(1); val sau = CountDownLatch(1); v.execute { giu.await() }
        assertFalse(v.close(50)); v.execute { sau.countDown() }; assertTrue("van phải tự mở lại", sau.await(5, TimeUnit.SECONDS)); giu.countDown(); assertTrue(v.close(5000))
    }
}
