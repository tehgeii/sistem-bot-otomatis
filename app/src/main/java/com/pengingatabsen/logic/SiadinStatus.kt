package com.pengingatabsen.logic

import org.json.JSONObject

/**
 * Hasil pengecekan SiAdin terakhir untuk layar Hari ini (murni, teruji di SiadinStatusTest).
 * [ok] = halaman terbaca; [result] = bunyi hasilnya, mis. "belum dibuka dosen". Gagal → [reason] & [code].
 */
data class SiadinStatus(
    val atMillis: Long,
    val course: String,
    val ok: Boolean,
    val result: String,
    val reason: FailReason? = null,
    val code: String? = null,
) {
    fun encode(): String = JSONObject()
        .put("at", atMillis).put("course", course).put("ok", ok).put("result", result)
        .putOpt("reason", reason?.name).putOpt("code", code)
        .toString()

    companion object {
        /** Null bila belum ada atau datanya rusak. */
        fun decode(text: String?): SiadinStatus? = runCatching {
            val o = JSONObject(text ?: return null)
            SiadinStatus(
                atMillis = o.getLong("at"),
                course = o.getString("course"),
                ok = o.getBoolean("ok"),
                result = o.getString("result"),
                reason = o.optString("reason").let { name -> FailReason.entries.firstOrNull { it.name == name } },
                code = o.optString("code").ifBlank { null },
            )
        }.getOrNull()
    }
}
