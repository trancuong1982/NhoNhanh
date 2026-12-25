package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.Ver

class VerTest {
    @Test fun soSanhPhienBan() {
        listOf("0.4.2" to "0.4.1", "0.4.10" to "0.4.9", "0.5.0" to "0.4.99", "1.0.0" to "0.9.9", "v0.4.2" to "0.4.1-thu.107", "0.4.1.1" to "0.4.1").forEach { (a, b) -> assertTrue("$a > $b", Ver.newer(a, b)); assertFalse("$b > $a", Ver.newer(b, a)) }
        listOf("0.4.1" to "0.4.1", "v0.4.1" to "0.4.1-thu.108", "0.4" to "0.4.0").forEach { (a, b) -> assertFalse(Ver.newer(a, b)); assertFalse(Ver.newer(b, a)) }
        listOf("", "thu/0.9.0", "latest", "0.x.1", "9", "1.-2.3").forEach { assertFalse("'$it' không phải số phiên bản", Ver.newer(it, "0.4.1")) }
    }
}
