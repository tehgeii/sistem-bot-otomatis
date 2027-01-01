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

    /** Judul & isi notifikasi "SiAdin tidak terbaca" untuk [courseName]. */
    fun notice(reason: FailReason?, code: String?, courseName: String, holiday: Holiday? = null): FailText {
        val kode = code?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val again = "Dicek lagi otomatis tiap 1–2 menit."
        val (title, text) = when (reason) {
            FailReason.NO_INTERNET -> "📡 HP tidak ada internet" to
                "Presensi belum bisa dicek. Nyalakan Wi-Fi atau data seluler. $again"
            FailReason.NO_ACCESS -> "📡 Jaringan tanpa internet" to
                "HP tersambung, tapi jaringannya tidak punya akses internet (mis. Wi-Fi kampus belum login). $again"
            FailReason.SERVER_DOWN -> "🛠 SiAdin sedang gangguan" to
                "Server SiAdin tidak menjawab dengan benar$kode — bukan salah HP atau akunmu. $again"
            FailReason.CERTIFICATE -> "🔒 Koneksi aman SiAdin bermasalah" to
                "Demi keamanan NIM/password tidak dikirim$kode. Pastikan tanggal & jam HP benar. $again"
            FailReason.SLOW -> "🐢 SiAdin lambat" to
                "Halaman presensi tidak selesai dimuat. $again Tap untuk cek manual."
            FailReason.NOT_LOGGED -> "Cek presensi" to
                "Login ulang ke SiAdin belum berhasil. $again Tap untuk login manual."
            FailReason.NO_CREDENTIALS -> "Cek presensi" to
                "SiAdin minta login, tapi NIM/password belum disimpan. Tap untuk login manual."
            FailReason.LOGIN_REJECTED -> "Login SiAdin ditolak" to
                "NIM/password mungkin berubah — perbarui di Pengaturan → SiAdin web. Tap untuk login manual."
            FailReason.UNRECOGNIZED -> "🧩 Tampilan SiAdin berubah" to
                "Halamannya terbuka, tapi isinya tidak dikenali NgiBsen$kode — presensi tidak bisa dipantau otomatis. " +
                "Tap untuk cek manual."
            null -> "Cek presensi" to "SiAdin tidak bisa dicek otomatis (internet/login). Tap untuk cek manual."
        }
        val note = holiday?.let { "\n${it.label()} — kemungkinan memang tidak ada kuliah." }.orEmpty()
        return FailText("$title: $courseName", text + note)
    }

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
