package com.pengingatabsen.alarm

import android.content.Context
import android.os.PowerManager
import com.pengingatabsen.data.DiagLog

/**
 * Menjaga prosesor HP tetap bangun (layar tetap mati) selama pengecekan SiAdin berlangsung. Tanpa ini HP yang layarnya
 * mati tertidur di tengah pengecekan: pengecekan ±12 detik bisa molor beberapa menit sampai alarm berikutnya
 * membangunkannya, sehingga getar "presensi dibuka" ikut telat (log HP 1 Jan 2027).
 * Dilepas begitu pengecekan selesai; paling lama [MAX_MS] bila ada yang macet.
 */
object CheckWakeLock {
    private const val MAX_MS = 4 * 60_000L
    private var lock: PowerManager.WakeLock? = null

    /** Tahan (atau perpanjang). Aman dipanggil berkali-kali. */
    @Synchronized
    fun hold(context: Context) {
        runCatching {
            val current = lock ?: context.applicationContext.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NgiBsen:cek-siadin")
                .also {
                    it.setReferenceCounted(false)
                    lock = it
                }
            current.acquire(MAX_MS)
        }.onFailure { DiagLog.add("cek: HP tidak bisa dijaga tetap bangun (${it.javaClass.simpleName})") }
    }

    @Synchronized
    fun release() {
        runCatching { lock?.let { if (it.isHeld) it.release() } }
    }
}
