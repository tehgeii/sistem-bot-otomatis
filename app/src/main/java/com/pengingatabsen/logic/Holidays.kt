package com.pengingatabsen.logic

import java.time.LocalDate

/** Hari libur nasional, atau cuti bersama ([collective]; kampus belum tentu ikut libur). */
data class Holiday(val date: LocalDate, val name: String, val collective: Boolean = false) {
    fun label(): String = if (collective) "🏖 Hari ini cuti bersama: $name" else "🏖 Hari ini libur nasional: $name"
}

/**
 * Libur nasional Indonesia (murni, teruji di HolidaysTest). Dipakai HANYA sebagai keterangan dan supaya HP tidak
 * bergetar karena SiAdin tidak terbaca di hari libur. Pengecekan tetap berjalan: dosen bisa saja membuka presensi.
 *
 * 2027: SKB 3 Menteri No. 1205/2026, 3/2026, 2/2026 (18 libur nasional, 8 cuti bersama). Idulfitri & Iduladha masih
 * menunggu keputusan Menteri Agama. Tahun yang belum terdaftar hanya mengenal libur bertanggal tetap.
 */
object Holidays {
    private val FIXED = mapOf(
        (1 to 1) to "Tahun Baru Masehi",
        (5 to 1) to "Hari Buruh Internasional",
        (6 to 1) to "Hari Lahir Pancasila",
        (8 to 17) to "Proklamasi Kemerdekaan",
        (12 to 25) to "Hari Raya Natal",
    )

    private val LISTED: Map<LocalDate, Holiday> = listOf(
        national(2027, 1, 5, "Isra Mikraj 1448 H"),
        national(2027, 2, 6, "Tahun Baru Imlek 2578"),
        national(2027, 3, 8, "Hari Suci Nyepi"),
        national(2027, 3, 10, "Idulfitri 1448 H"),
        national(2027, 3, 11, "Idulfitri 1448 H"),
        national(2027, 3, 26, "Wafat Yesus Kristus"),
        national(2027, 3, 28, "Paskah"),
        national(2027, 5, 6, "Kenaikan Yesus Kristus"),
        national(2027, 5, 17, "Iduladha 1448 H"),
        national(2027, 5, 20, "Hari Raya Waisak"),
        national(2027, 6, 6, "Tahun Baru Islam 1449 H"),
        national(2027, 8, 15, "Maulid Nabi Muhammad"),
        national(2027, 12, 26, "Isra Mikraj 1449 H"),
        collective(2027, 2, 5, "Tahun Baru Imlek"),
        collective(2027, 3, 9, "Idulfitri"),
        collective(2027, 3, 12, "Idulfitri"),
        collective(2027, 3, 15, "Idulfitri"),
        collective(2027, 3, 25, "Wafat Yesus Kristus"),
        collective(2027, 5, 18, "Iduladha"),
        collective(2027, 5, 19, "Hari Raya Waisak"),
        collective(2027, 12, 24, "Hari Raya Natal"),
    ).associateBy { it.date }

    fun on(date: LocalDate): Holiday? =
        LISTED[date] ?: FIXED[date.monthValue to date.dayOfMonth]?.let { Holiday(date, it) }

    /** Libur nasional saja (bukan cuti bersama). */
    fun national(date: LocalDate): Holiday? = on(date)?.takeIf { !it.collective }

    private fun national(y: Int, m: Int, d: Int, name: String) = Holiday(LocalDate.of(y, m, d), name)
    private fun collective(y: Int, m: Int, d: Int, name: String) = Holiday(LocalDate.of(y, m, d), name, collective = true)
}
