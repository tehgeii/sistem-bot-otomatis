package com.pengingatabsen.logic

/** Kenapa halaman presensi SiAdin tidak bisa dibaca (menentukan isi notifikasi, bukan jalannya pengecekan). */
enum class FailReason {
    /** HP tidak tersambung jaringan apa pun. */
    NO_INTERNET,
    /** Tersambung ke jaringan, tapi jaringannya tanpa akses internet (mis. Wi-Fi kampus belum login). */
    NO_ACCESS,
    /** Server SiAdin tidak menjawab / menjawab error (HTTP 5xx). */
    SERVER_DOWN,
    /** Koneksi aman (sertifikat) SiAdin tidak bisa dipercaya: NIM/password tidak dikirim. */
    CERTIFICATE,
    /** Halaman tidak selesai dimuat sampai batas waktu. */
    SLOW,
    NOT_LOGGED,
    NO_CREDENTIALS,
    LOGIN_REJECTED,
    /** Halaman termuat tapi isinya tidak dikenali, atau alamatnya tidak ada lagi: SiAdin berganti tampilan. */
    UNRECOGNIZED,
}

/** Kegagalan memuat halaman utama, mis. SERVER_DOWN + "HTTP 503". [code] untuk notifikasi & log diagnosis. */
data class LoadFailure(val reason: FailReason, val code: String)

data class FailText(val title: String, val text: String)

/** Aturan MURNI membaca penyebab gagal & menyusun penjelasannya (teruji di SiadinFailureTest). */
object SiadinFailure {
    /** Sama dengan android.webkit.WebViewClient.ERROR_FAILED_SSL_HANDSHAKE. */
    const val WEB_ERROR_SSL = -11
    /** Jeda minimal antar-getar "SiAdin tidak terbaca" (semua matkul digabung). */
    const val BUZZ_GAP_MINUTES = 15L

    /**
     * Error WebView saat memuat halaman utama. [online] = ada jaringan; [validated] = Android memastikan jaringannya
     * benar-benar punya internet. Jaringan tanpa internet didahulukan: di sana semua situs gagal, bukan hanya SiAdin.
     */
    fun fromWebError(errorCode: Int, description: String, online: Boolean, validated: Boolean): LoadFailure {
        val code = description.removePrefix("net::").trim().take(60).ifBlank { "kode $errorCode" }
        return when {
            !online -> LoadFailure(FailReason.NO_INTERNET, code)
            !validated -> LoadFailure(FailReason.NO_ACCESS, code)
            errorCode == WEB_ERROR_SSL -> LoadFailure(FailReason.CERTIFICATE, code)
            else -> LoadFailure(FailReason.SERVER_DOWN, code)
        }
    }

    /**
     * Error dari sisi server (5xx) atau "terlalu banyak permintaan" → gangguan; halaman tidak ada lagi (404/410) →
     * SiAdin berubah. Status lain diserahkan ke isi halaman.
     */
    fun fromHttpStatus(status: Int): LoadFailure? = when {
        status >= 500 || status == 429 -> LoadFailure(FailReason.SERVER_DOWN, "HTTP $status")
        status == 404 || status == 410 -> LoadFailure(FailReason.UNRECOGNIZED, "HTTP $status")
        else -> null
    }

    /**
     * Permintaan data presensi yang dikirim halaman SiAdin sendiri (1 Jan 2027: `get-krs-online`; versi `-matr` & `-sa`
     * untuk matrikulasi/semester antara tidak dihitung). Bila ini gagal, tulisan "Belum Ada Presensi" tidak
     * bisa dipercaya. Berkas tampilan & pemuatan awal Next.js (`_rsc`) tidak dihitung.
     */
    fun isPresensiData(url: String?): Boolean {
        if (!SiadinUrls.isCampusUrl(url)) return false
        val u = url.orEmpty().lowercase()
        val path = u.substringAfter("://").substringAfter('/', "").substringBefore('?')
        return !path.startsWith("_next/") && "_rsc=" !in u && Regex("presensi|absen|krs-online/?$").containsMatchIn(path)
    }

    /** Sertifikat ditolak. Wi-Fi yang minta login sering "menyamar" dengan sertifikatnya sendiri → bukan salah SiAdin. */
    fun fromCertificate(detail: String, validated: Boolean): LoadFailure =
        LoadFailure(if (validated) FailReason.CERTIFICATE else FailReason.NO_ACCESS, "sertifikat: $detail")

    fun describe(reason: FailReason?, code: String? = null): String {
        val suffix = code?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        return when (reason) {
            FailReason.NO_INTERNET -> "HP tidak tersambung internet"
            FailReason.NO_ACCESS -> "jaringan HP tanpa akses internet$suffix"
            FailReason.SERVER_DOWN -> "server SiAdin sedang gangguan$suffix"
            FailReason.CERTIFICATE -> "koneksi aman SiAdin bermasalah$suffix"
            FailReason.SLOW -> "SiAdin lambat, halaman tidak selesai dimuat"
            FailReason.NOT_LOGGED -> "belum berhasil login ulang ke SiAdin"
            FailReason.NO_CREDENTIALS -> "NIM/password SiAdin belum disimpan"
            FailReason.LOGIN_REJECTED -> "login SiAdin ditolak"
            FailReason.UNRECOGNIZED -> "halaman SiAdin tidak dikenali, mungkin tampilannya berubah$suffix"
            null -> "SiAdin tidak bisa dicek (internet/login)"
        }
    }

    fun title(reason: FailReason?): String = when (reason) {
        FailReason.NO_INTERNET -> "📡 HP tidak ada internet"
        FailReason.NO_ACCESS -> "📡 Jaringan tanpa internet"
        FailReason.SERVER_DOWN -> "🛠 SiAdin sedang gangguan"
        FailReason.CERTIFICATE -> "🔒 Koneksi aman SiAdin bermasalah"
        FailReason.SLOW -> "🐢 SiAdin lambat"
        FailReason.NOT_LOGGED -> "🔑 Login ulang SiAdin belum berhasil"
        FailReason.NO_CREDENTIALS -> "🔑 Login SiAdin belum disimpan"
        FailReason.LOGIN_REJECTED -> "🔑 Login SiAdin ditolak"
        FailReason.UNRECOGNIZED -> "🧩 Tampilan SiAdin berubah"
        null -> "⚠️ SiAdin tidak terbaca"
    }

    /** Apa yang terjadi, dengan [code] teknisnya bila ada. */
    fun cause(reason: FailReason?, code: String? = null): String {
        val kode = code?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        return when (reason) {
            FailReason.NO_INTERNET -> "HP tidak tersambung ke jaringan mana pun."
            FailReason.NO_ACCESS -> "HP tersambung, tapi jaringannya tidak punya akses internet$kode."
            FailReason.SERVER_DOWN -> "Server SiAdin tidak menjawab dengan benar$kode — bukan salah HP atau akunmu."
            FailReason.CERTIFICATE -> "Sertifikat SiAdin tidak bisa dipercaya$kode, jadi NIM/password tidak dikirim."
            FailReason.SLOW -> "Halaman presensi tidak selesai dimuat."
            FailReason.NOT_LOGGED -> "Sesi SiAdin habis dan login ulang otomatis belum berhasil."
            FailReason.NO_CREDENTIALS -> "SiAdin minta login, tapi NIM/password belum disimpan."
            FailReason.LOGIN_REJECTED -> "SiAdin menolak NIM/password yang tersimpan."
            FailReason.UNRECOGNIZED ->
                "Halamannya terbuka, tapi isinya tidak dikenali$kode, jadi presensi tidak bisa dipantau otomatis."
            null -> "Penyebabnya tidak diketahui."
        }
    }

    /** Apa yang bisa dilakukan pengguna. */
    fun solution(reason: FailReason?): String = when (reason) {
        FailReason.NO_INTERNET -> "Nyalakan Wi-Fi atau data seluler."
        FailReason.NO_ACCESS -> "Login dulu ke Wi-Fi-nya lewat browser, atau pindah ke data seluler."
        FailReason.SERVER_DOWN -> "Tunggu sampai SiAdin pulih. Bila dosen sudah membuka presensi, coba lewat Dinusverse atau kabari dosen."
        FailReason.CERTIFICATE -> "Atur tanggal & jam HP ke otomatis, lalu coba jaringan lain."
        FailReason.SLOW -> "Pindah jaringan (Wi-Fi ↔ data seluler), atau buka SiAdin sendiri."
        FailReason.NOT_LOGGED -> "Buka SiAdin dan login sekali. Bila terulang, simpan ulang NIM/password di Pengaturan → SiAdin web."
        FailReason.NO_CREDENTIALS -> "Simpan NIM/password di Pengaturan → SiAdin web."
        FailReason.LOGIN_REJECTED -> "Coba login di SiAdin. Bila password sudah diganti, perbarui di Pengaturan → SiAdin web."
        FailReason.UNRECOGNIZED -> "Buka SiAdin dan presensi sendiri dulu, lalu pasang versi NgiBsen terbaru bila sudah ada."
        null -> "Buka SiAdin untuk cek sendiri."
    }

    /** Judul & isi notifikasi "SiAdin tidak terbaca" untuk [courseName]: penyebab, solusi, lalu keterangan. */
    fun notice(reason: FailReason?, code: String?, courseName: String, holiday: Holiday? = null): FailText {
        val lines = listOfNotNull(
            cause(reason, code),
            "💡 Solusi: ${solution(reason)}",
            holiday?.let { "${it.label()} — kemungkinan memang tidak ada kuliah." },
            "Dicek lagi otomatis. Tap untuk membuka SiAdin.",
        )
        return FailText("${title(reason)}: $courseName", lines.joinToString("\n"))
    }

    /**
     * Pengaman menjelang tutup selama kartu presensi di tampilan SiAdin yang baru belum pernah terbaca: tulisan "Belum
     * Ada Presensi" saja belum cukup untuk memastikan dosen memang tidak membuka presensi.
     */
    fun unprovenNotice(courseName: String): FailText = FailText(
        "👀 Pastikan sendiri: $courseName",
        "SiAdin masih menulis \"Belum Ada Presensi\". SiAdin baru diperbarui kampus dan NgiBsen belum pernah melihat " +
            "kartu presensinya sejak itu.\n💡 Solusi: buka SiAdin sebentar sebelum presensi ditutup.\n" +
            "Pengingat ini berhenti sendiri setelah kartu pertama terbaca.",
    )

    /**
     * Apakah "SiAdin tidak terbaca" pantas menggetarkan HP? Libur nasional: senyap (pengecekan tetap jalan). Selain itu
     * peringatan terakhir selalu bergetar, yang lain paling sering tiap [BUZZ_GAP_MINUTES] menit untuk semua matkul
     * ([lastBuzzMillis] dihapus begitu SiAdin terbaca lagi). Presensi yang sudah terlihat DIBUKA tidak memakai aturan
     * ini: pengingatnya selalu bergetar.
     */
    fun shouldBuzz(holiday: Boolean, final: Boolean, lastBuzzMillis: Long?, nowMillis: Long): Boolean = when {
        holiday -> false
        final -> true
        lastBuzzMillis == null || lastBuzzMillis > nowMillis -> true
        else -> nowMillis - lastBuzzMillis >= BUZZ_GAP_MINUTES * 60_000L
    }
}
