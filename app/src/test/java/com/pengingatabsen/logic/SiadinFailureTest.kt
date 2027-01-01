package com.pengingatabsen.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SiadinFailureTest {
    private fun web(code: Int, text: String, online: Boolean = true, validated: Boolean = true) =
        SiadinFailure.fromWebError(code, text, online, validated)

    @Test
    fun webErrorsAreExplained() {
        // Jaringan sehat tapi SiAdin tidak menjawab → server, bukan HP.
        assertEquals(LoadFailure(FailReason.SERVER_DOWN, "ERR_CONNECTION_REFUSED"), web(-6, "net::ERR_CONNECTION_REFUSED"))
        assertEquals(FailReason.SERVER_DOWN, web(-2, "net::ERR_NAME_NOT_RESOLVED").reason)
        assertEquals(FailReason.SERVER_DOWN, web(-8, "net::ERR_CONNECTION_TIMED_OUT").reason)
        assertEquals(FailReason.CERTIFICATE, web(-11, "net::ERR_SSL_PROTOCOL_ERROR").reason)
        // Masalah jaringan HP didahulukan: error yang sama tidak boleh menyalahkan SiAdin.
        assertEquals(FailReason.NO_INTERNET, web(-2, "net::ERR_INTERNET_DISCONNECTED", online = false, validated = false).reason)
        assertEquals(FailReason.NO_ACCESS, web(-2, "net::ERR_NAME_NOT_RESOLVED", validated = false).reason)
        assertEquals(FailReason.NO_ACCESS, web(-11, "net::ERR_SSL_PROTOCOL_ERROR", validated = false).reason)
        assertEquals("kode -1", web(-1, " ").code)
    }

    @Test
    fun httpStatusOnlyServerErrors() {
        assertEquals(LoadFailure(FailReason.SERVER_DOWN, "HTTP 503"), SiadinFailure.fromHttpStatus(503))
        assertEquals(FailReason.SERVER_DOWN, SiadinFailure.fromHttpStatus(429)!!.reason)
        assertEquals(LoadFailure(FailReason.UNRECOGNIZED, "HTTP 404"), SiadinFailure.fromHttpStatus(404))
        for (s in listOf(200, 302, 401, 403, 419)) assertNull(SiadinFailure.fromHttpStatus(s))
    }

    @Test
    fun onlyPresensiDataOfThePageCounts() {
        for (u in listOf("https://api.dinus.ac.id/api/v1/siadin/get-krs-online", "https://api.dinus.ac.id/api/v1/siadin/get-presensi?x=1", "https://mhs.dinus.ac.id/api/backend/absensi/hari-ini")) {
            assertTrue(u, SiadinFailure.isPresensiData(u))
        }
        for (u in listOf(
            null, "https://api.dinus.ac.id/api/v1/siadin/get-krs", "https://api.dinus.ac.id/api/v1/siadin/get-krs-online-sa",
            "https://api.dinus.ac.id/api/v1/siadin/get-sisa-masa-studi", "https://mhs.dinus.ac.id/_next/static/chunks/app/akademik/presensiOnline/page-1.js",
            "https://mhs.dinus.ac.id/akademik/presensiOnline?_rsc=abc", "https://contoh.com/presensi", "https://api.dinus.ac.id/foto?nama=presensi",
        )) assertFalse(u.orEmpty(), SiadinFailure.isPresensiData(u))
    }

    @Test
    fun certificateBehindLoginWifiIsNotSiadinsFault() {
        assertEquals(FailReason.CERTIFICATE, SiadinFailure.fromCertificate("kedaluwarsa", validated = true).reason)
        assertEquals(FailReason.NO_ACCESS, SiadinFailure.fromCertificate("nama berbeda", validated = false).reason)
    }

    @Test
    fun noticeTellsCauseAndHoliday() {
        val down = SiadinFailure.notice(FailReason.SERVER_DOWN, "HTTP 503", "Kriptografi 4502")
        assertEquals("🛠 SiAdin sedang gangguan: Kriptografi 4502", down.title)
        assertTrue(down.text, down.text.contains("(HTTP 503)") && down.text.contains("bukan salah HP"))
        assertFalse(down.text.contains("libur"))
        val newYear = Holidays.on(LocalDate.of(2027, 1, 1))
        assertTrue(SiadinFailure.notice(FailReason.SLOW, null, "X", newYear).text.contains("libur nasional: Tahun Baru Masehi"))
        // Setiap penyebab selalu disertai solusinya.
        for (r in FailReason.entries + null) {
            assertTrue(SiadinFailure.notice(r, null, "X").text.contains("Solusi: ${SiadinFailure.solution(r)}"))
        }
        assertEquals(FailReason.entries.size, FailReason.entries.map { SiadinFailure.solution(it) }.toSet().size)
        // Setiap penyebab (dan tanpa penyebab) punya judul & penjelasan sendiri yang tidak kosong.
        val all = FailReason.entries.map { SiadinFailure.notice(it, null, "X") } + SiadinFailure.notice(null, null, "X")
        assertEquals(all.size, all.map { it.text }.toSet().size)
        assertTrue(all.all { it.title.endsWith(": X") && it.text.length > 20 })
        assertTrue(FailReason.entries.all { SiadinFailure.describe(it).isNotBlank() })
    }

    @Test
    fun buzzIsNotSpammy() {
        val now = 10_000_000_000L
        val min = 60_000L
        fun buzz(holiday: Boolean = false, final: Boolean = false, last: Long? = null) =
            SiadinFailure.shouldBuzz(holiday, final, last, now)
        assertTrue(buzz())
        assertFalse(buzz(last = now - 3 * min))
        assertFalse(buzz(last = now - 14 * min))
        assertTrue(buzz(last = now - 15 * min))
        assertTrue("peringatan terakhir selalu bergetar", buzz(final = true, last = now - min))
        assertFalse(buzz(holiday = true))
        assertFalse(buzz(holiday = true, final = true))
        // Jam HP dimundurkan: catatan di masa depan tidak boleh membungkam selamanya.
        assertTrue(buzz(last = now + 60 * min))
    }
}
