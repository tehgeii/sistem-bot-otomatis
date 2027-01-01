package com.pengingatabsen.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Teks pada tes ini disalin dari screenshot SiAdin nyata (5 Okt 2026), supaya perubahan aturan
 * deteksi ketahuan langsung di CI, bukan baru saat kuliah.
 */
class SiadinPresensiRulesTest {
    @Test
    fun cardStatus_fromRealButtonTexts() {
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.cardStatus("Belum Jadwalnya"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.cardStatus("Presensi Sekarang"))
        assertEquals(CardStatus.DONE, SiadinPresensiRules.cardStatus("Berhasil Presensi"))
        assertEquals(CardStatus.UNKNOWN, SiadinPresensiRules.cardStatus("Lihat Detail"))
    }

    @Test
    fun matches_courseNameWithClassCode() {
        // Jadwal "Pemrograman Game 4703" harus cocok dengan kartu "PEMROGRAMAN GAME".
        assertTrue(SiadinPresensiRules.matches("PEMROGRAMAN GAME KDMK: A11.64710", "Pemrograman Game 4703"))
        assertTrue(SiadinPresensiRules.matches("TECHNOPRENEURSHIP KDMK: AF201703", "Technopreneurship"))
        assertFalse(SiadinPresensiRules.matches("PEMROGRAMAN GAME", "Technopreneurship"))
    }

    private fun card(name: String, button: String) = PresensiCard("$name KDMK: X KLPK: Y", button)

    @Test
    fun pageStatus_waitingWhenAllBelumJadwalnya() {
        val cards = listOf(card("PEMROGRAMAN GAME", "Belum Jadwalnya"), card("TECHNOPRENEURSHIP", "Belum Jadwalnya"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "Pemrograman Game 4703"))
    }

    @Test
    fun pageStatus_openOnlyForTheMatchingCard() {
        // Game dibuka, Techno masih belum: pengingat Game -> OPEN, pengingat Techno -> WAITING.
        val cards = listOf(card("PEMROGRAMAN GAME", "Presensi Sekarang"), card("TECHNOPRENEURSHIP", "Belum Jadwalnya"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, false, cards, "Pemrograman Game 4703"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "Technopreneurship"))
    }

    @Test
    fun pageStatus_doneAfterBerhasilPresensi() {
        val cards = listOf(card("PEMROGRAMAN GAME", "Berhasil Presensi"), card("TECHNOPRENEURSHIP", "Belum Jadwalnya"))
        assertEquals(CardStatus.DONE, SiadinPresensiRules.pageStatus(true, false, cards, "Pemrograman Game 4703"))
    }

    @Test
    fun pageStatus_belumAdaPresensiText() {
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, true, emptyList(), "Apa saja"))
    }

    @Test
    fun pageStatus_notLoggedInIsUnknown() {
        // Halaman tanpa login juga bisa bertuliskan "Belum Ada Presensi"; jangan dipercaya sebagai WAITING.
        assertEquals(CardStatus.UNKNOWN, SiadinPresensiRules.pageStatus(false, true, emptyList(), "Apa saja"))
    }

    @Test
    fun pageStatus_unmatchedCardsOnlyTriggerOpenNotDone() {
        // Nama jadwal tak cocok kartu mana pun: kartu lain hanya jadi cadangan untuk "dibuka".
        val cards = listOf(card("STATISTIKA", "Berhasil Presensi"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "Kalkulus"))
        val open = listOf(card("STATISTIKA", "Presensi Sekarang"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, false, open, "Kalkulus"))
    }

    @Test
    fun pageStatus_cardsWinOverBelumAdaPresensiText() {
        // 7 Okt 2026: "Pemrograman Sisi Klien" sudah "Presensi Sekarang" sejak 09.30, tapi aplikasi
        // tetap "menunggu". Tulisan "Belum Ada Presensi" (sisa tampilan saat memuat) tak boleh mengalahkan kartu.
        val cards = listOf(
            card("MANAJEMEN PROYEK TEKNOLOGI INFORMASI", "Belum Jadwalnya"),
            card("PEMROGRAMAN SISI KLIEN", "Presensi Sekarang"),
        )
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, true, cards, "Pemrograman Sisi Klien"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, false, cards, "Pemrograman Sisi Klien 4702"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, true, cards, "Manajemen Proyek Teknologi Informasi"))
    }

    // ---------- 7 Okt (teks asli dari screenshot): nama jadwal pakai singkatan + kode kelas ----------

    private val mpti = "MANAJEMEN PROYEK TEKNOLOGI INFORMASI KDMK: A11.64504 KLPK: A11.4515 07 October 2026 28.57 % Belum Jadwalnya"
    private val psk = "PEMROGRAMAN SISI KLIEN KDMK: A11.64706 KLPK: A11.4702 07 October 2026 21.43 % Presensi Sekarang"

    @Test
    fun matches_byClassCode() {
        assertTrue(SiadinPresensiRules.matches(mpti, "MPTI 4515"))
        assertTrue(SiadinPresensiRules.matches(psk, "Pemrograman Sisi Klien 4702"))
        assertFalse(SiadinPresensiRules.matches(psk, "MPTI 4515"))
        assertFalse(SiadinPresensiRules.matches(mpti, "Sistem Terdistribusi 4512"))
        // "4504" hanya bagian dari KDMK A11.64504, bukan angka utuh: tidak boleh cocok.
        assertFalse(SiadinPresensiRules.matches(mpti, "Basis Data 4504"))
    }

    @Test
    fun matches_byAcronymOrWords() {
        assertTrue(SiadinPresensiRules.matches(mpti, "MPTI"))
        assertTrue(SiadinPresensiRules.matches(mpti, "Manajemen Proyek TI"))
        assertTrue(SiadinPresensiRules.matches(psk, "PSK"))
        assertFalse(SiadinPresensiRules.matches(psk, "MPTI"))
        assertTrue(SiadinPresensiRules.matches("KALKULUS II KDMK: X", "Kalkulus II"))
        assertFalse(SiadinPresensiRules.matches("KALKULUS I KDMK: X", "Kalkulus II"))
    }

    @Test
    fun pageStatus_realPage7Oct() {
        val cards = listOf(PresensiCard(mpti, "Belum Jadwalnya"), PresensiCard(psk, "Presensi Sekarang"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, false, cards, "Pemrograman Sisi Klien 4702"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "MPTI 4515"))
        // Matkul lain (kode 4512) belum punya kartu: presensi Sisi Klien yang dibuka BUKAN miliknya.
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "Sistem Terdistribusi 4512"))
    }

    @Test
    fun pick_sameClassCodeOnDifferentCourses() {
        // KLPK 4502 dipakai 3 matkul. Bila dua kartu ber-KLPK sama tampil bersamaan, nama yang menentukan.
        val tekno = "TECHNOPRENEURSHIP KDMK: A11.64601 KLPK: A11.4502 Presensi Sekarang"
        val kripto = "KRIPTOGRAFI KDMK: A11.64602 KLPK: A11.4502 Belum Jadwalnya"
        val cards = listOf(tekno, kripto)
        assertEquals(listOf(1), SiadinPresensiRules.pick(cards, "Kriptografi 4502"))
        assertEquals(listOf(0), SiadinPresensiRules.pick(cards, "Technopreneurship 4502"))
        // Kode saja (nama tak dikenali) & kode tidak unik → tidak menebak.
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(cards, "Kelas Pak X 4502"))
        // Kode saja (nama sama sekali tidak mirip) → TIDAK dipakai, walau hanya satu kartu berkode itu:
        // satu KLPK dipakai beberapa matkul (bug 23 Okt: kartu Kriptografi dikira Penambangan Data & Technopreneurship).
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(listOf(tekno, mpti), "Kelas Pak X 4502"))
        // Kode salah ketik tapi nama cocok → nama yang dipakai.
        assertEquals(listOf(1), SiadinPresensiRules.pick(cards, "Kriptografi 9999"))
        // Nama salah ketik + kode sama → tetap dikenali (5 huruf depan kata panjang cocok).
        assertEquals(listOf(1), SiadinPresensiRules.pick(cards, "Kriptograpi 4502"))
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(cards, "Kriptograpi 4503"))
    }

    @Test
    fun pick_friday23OctOnlyKriptografiCard() {
        // Jumat: hanya kartu Kriptografi (KLPK 4502). Penambangan Data & Technopreneurship (juga 4502) BUKAN pemiliknya.
        val kripto = "KRIPTOGRAFI\nKDMK: A11.64602\nKLPK: A11.4502\n23 October 2026\n35.71 %\nPresensi Sekarang"
        assertEquals(listOf(0), SiadinPresensiRules.pick(listOf(kripto), "Kriptografi 4502"))
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(listOf(kripto), "Penambangan Data 4502"))
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(listOf(kripto), "Technopreneurship 4502"))
        val cards = listOf(PresensiCard(kripto, "Presensi Sekarang"))
        assertEquals(CardStatus.WAITING, SiadinPresensiRules.pageStatus(true, false, cards, "Penambangan Data 4502"))
        assertEquals(CardStatus.OPEN, SiadinPresensiRules.pageStatus(true, false, cards, "Kriptografi 4502"))
    }

    // Halaman dengan SATU kartu (log HP 9 Okt 07:04): pembungkus kartu ikut memuat navbar & footer.
    private val singleCardPage = """
        SiAdin
        Sistem Informasi Akademik
        BUDI DATA PRATAMA
        Masa studi: 4 th 1 bl 9 hr
        Presensi Kuliah Online
        KRIPTOGRAFI
        KDMK: A11.64501
        KLPK: A11.4502
        09 October 2026
        21.43 %
        Berhasil Presensi
        Realisasi RPS: Belum Dikonfirmasi
        SiAdin | Copyright © Udinus 2008 - 2026 All rights reserved
    """.trimIndent()

    @Test
    fun outsideMarkers() {
        listOf("Presensi Kuliah Online", "Masa studi: 4 th 1 bl", "Belum Ada Presensi", "SiAdin | Copyright © Udinus",
            "KHS", "Jadwal Ujian", "KRS KHS Jadwal Ujian Presensi Online", "A11.2023.12345", "contoh@mhs.dinus.ac.id",
            "th", " hr ", "arrow_back", "menu", "Akademik\nth\nbl\nhr\narrow_back").forEach { assertTrue(it, SiadinPresensiRules.isOutsideCard(it)) }
        listOf("KRIPTOGRAFI", "KDMK: A11.64501", "Belum Jadwalnya", "Realisasi RPS: Belum Dikonfirmasi", "09 October 2026",
            "21.43 %", "3 SKS", "SENIN 12.30-14.10 H.5.9", "Presensi Sekarang", "Berhasil Presensi", "TECHNOPRENEURSHIP 2 SKS",
            "• KAMIS 12.30-15.00 Kulino", "person_check", "Menu Digital").forEach { assertFalse(it, SiadinPresensiRules.isOutsideCard(it)) }
    }

    @Test
    fun cleansSingleCardPage() {
        val clean = SiadinPresensiRules.cleanCardText(singleCardPage)
        assertTrue(clean, clean.startsWith("KRIPTOGRAFI\nKDMK"))
        assertTrue(clean, clean.endsWith("Realisasi RPS: Belum Dikonfirmasi"))
        // Sudah bersih → tidak berubah (aman dipanggil berulang).
        assertEquals(clean, SiadinPresensiRules.cleanCardText(clean))
        assertEquals("tanpa kdmk", SiadinPresensiRules.cleanCardText("tanpa kdmk"))
    }

    @Test
    fun singleCardOfAnotherCourseIsNotMatched() {
        // Tanpa dibersihkan, kata "Sistem Informasi" di navbar membuat kartu Kriptografi seolah milik SI.
        assertTrue(SiadinPresensiRules.wordMatches(singleCardPage, "Sistem Informasi 4507"))
        // Dengan aturan baru: bukan kartu SI → presensi Kriptografi yang BERHASIL tidak dicatat sebagai SI.
        assertEquals(emptyList<Int>(), SiadinPresensiRules.pick(listOf(singleCardPage), "Sistem Informasi 4507"))
        assertEquals(
            CardStatus.WAITING,
            SiadinPresensiRules.pageStatus(true, false, listOf(PresensiCard(singleCardPage, "Berhasil Presensi")), "Sistem Informasi 4507"),
        )
        // Kartu sendiri tetap dikenali.
        assertEquals(listOf(0), SiadinPresensiRules.pick(listOf(singleCardPage), "Kriptografi 4502"))
        assertEquals(listOf(0), SiadinPresensiRules.pick(listOf(singleCardPage), "Kriptografi"))
        assertEquals(
            CardStatus.DONE,
            SiadinPresensiRules.pageStatus(true, false, listOf(PresensiCard(singleCardPage, "Berhasil Presensi")), "Kriptografi 4502"),
        )
    }
}
