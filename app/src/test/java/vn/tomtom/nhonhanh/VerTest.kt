package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.Ver

class VerTest {
    @Test fun chiNhanTheDungDang() {
        listOf("v0.4.1" to "0.4.1", "v1.0.0" to "1.0.0", "v10.20.30" to "10.20.30").forEach { (t, n) -> assertEquals(n, Ver.ofTag(t)) }
        listOf("", "0.4.2", "v0.4", "v0.4.2.1", "V0.4.2", "vv0.4.2", "v0.4.2-thu", "v0.4.2 ", " v0.4.2", "v0.4.x", "v0.4.02", "v0.4.-1", "thu/0.4.2-thu.110", "v0.1.0-thu", "latest", "v999999.0.0", "v0.4.2\n", "v٠.٤.٢").forEach { assertNull("'$it'", Ver.ofTag(it)) }
    }
    @Test fun soSanhPhienBan() {
        listOf("0.4.2" to "0.4.1", "0.4.10" to "0.4.9", "0.5.0" to "0.4.99", "1.0.0" to "0.9.9", "v0.4.2" to "0.4.1-thu.107", "0.4.1.1" to "0.4.1", "0.5.0" to "0.5.0-rc1", "v0.5.0" to "0.5.0-rc2", "0.5.0-rc1" to "0.4.2", "0.5.1" to "0.5.0-rc1").forEach { (a, b) -> assertTrue("$a > $b", Ver.newer(a, b)); assertFalse("$b > $a", Ver.newer(b, a)) }
        listOf("0.4.1" to "0.4.1", "v0.4.1" to "0.4.1-thu.108", "0.4" to "0.4.0", "0.5.0-rc1" to "0.5.0-rc1", "0.5.0-rc1" to "0.5.0-rc2").forEach { (a, b) -> assertFalse(Ver.newer(a, b)); assertFalse(Ver.newer(b, a)) }
        listOf("", "thu/0.9.0", "latest", "0.x.1", "9", "1.-2.3").forEach { assertFalse("'$it' không phải số phiên bản", Ver.newer(it, "0.4.1")) }
    }
}
