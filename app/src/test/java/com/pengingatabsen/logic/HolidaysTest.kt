package com.pengingatabsen.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class HolidaysTest {
    private val year2027 = generateSequence(LocalDate.of(2027, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == 2027 }.toList()

    @Test
    fun matchesSkb2027() {
        // SKB 3 Menteri: 18 libur nasional + 8 cuti bersama.
        assertEquals(18, year2027.count { Holidays.national(it) != null })
        assertEquals(8, year2027.count { Holidays.on(it)?.collective == true })
        // Hari di SKB (mendeteksi salah ketik tanggal).
        assertEquals(DayOfWeek.FRIDAY, LocalDate.of(2027, 1, 1).dayOfWeek)
        assertEquals(DayOfWeek.TUESDAY, LocalDate.of(2027, 1, 5).dayOfWeek)
        assertEquals(DayOfWeek.MONDAY, LocalDate.of(2027, 3, 8).dayOfWeek)
        assertEquals(DayOfWeek.WEDNESDAY, LocalDate.of(2027, 3, 10).dayOfWeek)
        assertEquals(DayOfWeek.MONDAY, LocalDate.of(2027, 5, 17).dayOfWeek)
        // Cuti bersama jatuh di hari kerja.
        assertTrue(year2027.filter { Holidays.on(it)?.collective == true }.all { it.dayOfWeek.value <= 5 })
    }

    @Test
    fun labelsAndOrdinaryDays() {
        assertEquals("🏖 Hari ini libur nasional: Tahun Baru Masehi", Holidays.on(LocalDate.of(2027, 1, 1))!!.label())
        assertEquals("🏖 Hari ini libur nasional: Isra Mikraj 1448 H", Holidays.on(LocalDate.of(2027, 1, 5))!!.label())
        val collective = LocalDate.of(2027, 2, 5)
        assertTrue(Holidays.on(collective)!!.label().contains("cuti bersama"))
        assertNull("cuti bersama bukan libur nasional", Holidays.national(collective))
        assertNull(Holidays.on(LocalDate.of(2026, 12, 31)))
        assertNull(Holidays.on(LocalDate.of(2027, 1, 4)))
        // Libur bertanggal tetap berlaku di tahun lain juga.
        assertEquals("Hari Lahir Pancasila", Holidays.national(LocalDate.of(2031, 6, 1))!!.name)
    }
}
