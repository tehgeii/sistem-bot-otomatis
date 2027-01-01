package com.pengingatabsen.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiadinStatusTest {
    @Test
    fun survivesSaveAndLoad() {
        val ok = SiadinStatus(1_798_770_000_000, "Kriptografi 4502", ok = true, result = "belum dibuka dosen")
        val failed = SiadinStatus(1_798_770_000_000, "MPTI \"4515\" | A", false, "gagal", FailReason.SERVER_DOWN, "HTTP 503")
        for (s in listOf(ok, failed)) assertEquals(s, SiadinStatus.decode(s.encode()))
    }

    @Test
    fun brokenDataIsIgnored() {
        for (t in listOf(null, "", "rusak", "{}")) assertNull(SiadinStatus.decode(t))
        // Alasan dari versi lain yang tidak dikenal: tetap terbaca, tanpa alasan.
        assertNull(SiadinStatus.decode("""{"at":1,"course":"X","ok":false,"result":"g","reason":"BARU"}""")!!.reason)
    }
}
