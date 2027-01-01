package com.pengingatabsen.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Menguji otak pengecek dengan tiruan perilaku SiAdin yang nyata (diamati dari screenshot & laporan):
 * - halaman presensi TANPA login tampil kosong "Belum Ada Presensi" tanpa form login;
 * - daftar kartu termuat belakangan, kadang didahului tulisan "Belum Ada Presensi";
 * - halaman depan menampilkan form login bila belum login (kecuali sesi rusak).
 */
class CheckerBrainTest {

    private class FakeSiadin(
        var sessionValid: Boolean,
        /** Halaman depan menampilkan form login saat sesi habis (false = sesi rusak, perlu dihapus). */
        val rootShowsForm: Boolean = true,
        val passwordOk: Boolean = true,
        /** Isi kartu matkul setelah termuat. */
        val cards: Probe = Probe.BUTTON,
        /** Lama kartu termuat (detik) setelah halaman presensi terbuka. */
        val cardsDelay: Int = 3,
        /** Selama kartu dimuat, tampil tulisan "Belum Ada Presensi" (menipu). */
        val placeholder: Boolean = true,
        /** Halaman presensi selalu dialihkan ke dashboard. */
        val redirectsAway: Boolean = false,
    ) {
        var onTarget = true
        var loadedAt = 0
        var cleared = false

        fun observe(tick: Int): Pair<PageKind, Probe> {
            val age = tick - loadedAt
            if (!onTarget) {
                if (age < 1) return PageKind.OTHER to Probe.LOADING
                val showForm = !sessionValid && (rootShowsForm || cleared)
                return PageKind.OTHER to if (showForm) Probe.LOGIN_FORM else Probe.NO_TEXT
            }
            if (age < 1) return PageKind.TARGET to Probe.LOADING
            if (!sessionValid) return PageKind.TARGET to Probe.NOT_LOGGED_EMPTY
            if (age < 1 + cardsDelay) return PageKind.TARGET to if (placeholder) Probe.EMPTY else Probe.LOADING
            return PageKind.TARGET to cards
        }

        fun apply(step: Step, tick: Int) {
            when (step) {
                Step.LoadTarget -> if (redirectsAway) { onTarget = false; loadedAt = tick } else { onTarget = true; loadedAt = tick }
                Step.LoadRoot -> { onTarget = false; loadedAt = tick }
                Step.ClearSessionAndLoadRoot -> { cleared = true; sessionValid = false; onTarget = false; loadedAt = tick }
                Step.FillLogin -> if (passwordOk) { sessionValid = true; onTarget = false; loadedAt = tick + 2 }
                else -> Unit
            }
        }
    }

    private data class Run(val outcome: Outcome, val reason: String, val tick: Int, val steps: List<Step>, val suspect: Boolean)

    private fun run(site: FakeSiadin, hasCredentials: Boolean = true): Run {
        val brain = CheckerBrain(hasCredentials)
        val steps = mutableListOf<Step>()
        for (tick in 0..200) {
            val (page, probe) = site.observe(tick)
            val step = brain.next(tick, page, probe)
            if (step != Step.Wait) steps += step
            if (step is Step.Finish) return Run(step.outcome, step.reason, tick, steps, step.layoutSuspect)
            site.apply(step, tick)
        }
        error("tidak selesai")
    }

    @Test
    fun validSession_presensiOpen_detectedQuickly() {
        val r = run(FakeSiadin(sessionValid = true))
        assertEquals(Outcome.OPEN, r.outcome)
        assertTrue("terlalu lama: ${r.tick}", r.tick <= 10)
    }

    @Test
    fun placeholderBeforeCards_isNotMistakenForWaiting() {
        // "Belum Ada Presensi" tampil 6 detik sebelum kartu "Presensi Sekarang" muncul.
        val r = run(FakeSiadin(sessionValid = true, cardsDelay = 6, placeholder = true))
        assertEquals(Outcome.OPEN, r.outcome)
    }

    @Test
    fun expiredSessionWithoutLoginForm_relogsInViaRoot() {
        // Kasus 7 Okt: cookie lama ada, sesi habis, halaman presensi kosong TANPA form login.
        val r = run(FakeSiadin(sessionValid = false, rootShowsForm = true))
        assertEquals(Outcome.OPEN, r.outcome)
        assertTrue(r.steps.contains(Step.LoadRoot))
        assertTrue(r.steps.contains(Step.FillLogin))
        assertTrue("terlalu lama: ${r.tick}", r.tick < CheckerBrain.DEADLINE_SECONDS)
    }

    @Test
    fun brokenSession_rootWithoutForm_clearsSessionThenLogsIn() {
        val r = run(FakeSiadin(sessionValid = false, rootShowsForm = false))
        assertEquals(Outcome.OPEN, r.outcome)
        assertTrue(r.steps.contains(Step.ClearSessionAndLoadRoot))
        assertTrue("terlalu lama: ${r.tick}", r.tick < CheckerBrain.DEADLINE_SECONDS)
    }

    @Test
    fun wrongPassword_reportsLoginFailed() {
        val r = run(FakeSiadin(sessionValid = false, passwordOk = false))
        assertEquals(Outcome.LOGIN_FAILED, r.outcome)
        assertEquals(CheckerBrain.MAX_SUBMITS, r.steps.count { it == Step.FillLogin })
    }

    @Test
    fun noCredentials_loginFormMeansUnknown() {
        val site = FakeSiadin(sessionValid = false).apply { onTarget = false }
        val r = run(site, hasCredentials = false)
        assertEquals(Outcome.UNKNOWN, r.outcome)
    }

    @Test
    fun notLoggedNeverBecomesWaiting() {
        // Sesi tak pernah bisa dipulihkan (form tak pernah muncul): harus UNKNOWN (terasa), bukan WAITING (diam).
        val site = object {
            val brain = CheckerBrain(hasCredentials = true)
        }
        var last: Step = Step.Wait
        for (tick in 0..200) {
            last = site.brain.next(tick, PageKind.TARGET, Probe.NOT_LOGGED_EMPTY)
            if (last is Step.Finish) break
        }
        assertEquals(Outcome.UNKNOWN, (last as Step.Finish).outcome)
    }

    @Test
    fun waitingCard_and_emptyDay_and_done() {
        assertEquals(Outcome.WAITING, run(FakeSiadin(sessionValid = true, cards = Probe.WAITING)).outcome)
        assertEquals(Outcome.WAITING, run(FakeSiadin(sessionValid = true, cards = Probe.EMPTY)).outcome)
        assertEquals(Outcome.DONE, run(FakeSiadin(sessionValid = true, cards = Probe.DONE)).outcome)
        assertEquals(Outcome.WAITING, run(FakeSiadin(sessionValid = true, cards = Probe.NO_CARD)).outcome)
    }

    @Test
    fun flickeringButton_needsThreeInARow() {
        val brain = CheckerBrain(hasCredentials = true)
        val seq = listOf(Probe.BUTTON, Probe.LOADING, Probe.BUTTON, Probe.BUTTON)
        seq.forEachIndexed { i, p -> assertEquals(Step.Wait, brain.next(i, PageKind.TARGET, p)) }
        val step = brain.next(seq.size, PageKind.TARGET, Probe.BUTTON)
        assertEquals(Outcome.OPEN, (step as Step.Finish).outcome)
    }

    @Test
    fun endlessLoading_hitsDeadlineAsUnknown() {
        val brain = CheckerBrain(hasCredentials = true)
        var step: Step = Step.Wait
        var tick = 0
        while (step !is Step.Finish) step = brain.next(tick++, PageKind.TARGET, Probe.LOADING)
        assertEquals(Outcome.UNKNOWN, (step as Step.Finish).outcome)
        assertEquals(CheckerBrain.DEADLINE_SECONDS + 1, tick)
    }

    @Test
    fun targetAlwaysRedirected_givesUpAsUnknown() {
        val site = FakeSiadin(sessionValid = true, redirectsAway = true).apply { onTarget = false }
        val r = run(site)
        assertEquals(Outcome.UNKNOWN, r.outcome)
        assertEquals(CheckerBrain.MAX_TARGET_LOADS, r.steps.count { it == Step.LoadTarget })
    }

    @Test
    fun slowCards_over10Seconds_stillDetected() {
        // 7 Okt 15:07: dulu menyerah setelah 10 dtk "tanpa kartu/tulisan". Kartu yang muncul di detik ke-14 harus terbaca.
        val brain = CheckerBrain(hasCredentials = true)
        var step: Step = Step.Wait
        var tick = 0
        while (step !is Step.Finish) {
            val probe = if (tick < 14) Probe.NO_TEXT else Probe.BUTTON
            step = brain.next(tick++, PageKind.TARGET, probe)
        }
        assertEquals(Outcome.OPEN, (step as Step.Finish).outcome)
    }

    @Test
    fun emptyPageForever_reloadsOnceThenUnknown() {
        val site = FakeSiadin(sessionValid = true, cards = Probe.NO_TEXT, placeholder = false)
        val r = run(site)
        assertEquals(Outcome.UNKNOWN, r.outcome)
        assertEquals(1, r.steps.count { it == Step.LoadTarget })
        assertTrue("terlalu lama: ${r.tick}", r.tick < CheckerBrain.DEADLINE_SECONDS)
    }

    @Test
    fun layoutSuspect_onlyWhenSiadinLoadedButUnreadable() {
        // Terbaca normal → bukan tanda tampilan berubah.
        assertFalse(run(FakeSiadin(sessionValid = true, cards = Probe.BUTTON)).suspect)
        assertFalse(run(FakeSiadin(sessionValid = true, cards = Probe.NO_CARD)).suspect)
        assertFalse(run(FakeSiadin(sessionValid = false)).suspect)
        // Login ditolak / tanpa data login / halaman di luar SiAdin → masalah lain, bukan tampilan.
        assertFalse(run(FakeSiadin(sessionValid = false, passwordOk = false)).suspect)
        assertFalse(run(FakeSiadin(sessionValid = false).apply { onTarget = false }, hasCredentials = false).suspect)
        assertFalse((CheckerBrain(true).next(0, PageKind.UNTRUSTED, Probe.LOADING) as Step.Finish).layoutSuspect)
        // Internet lambat: halaman depan tak kunjung termuat → bukan.
        var step: Step = Step.Wait
        var tick = 0
        var brain = CheckerBrain(true)
        while (step !is Step.Finish) step = brain.next(tick++, PageKind.OTHER, Probe.LOADING).let { if (it == Step.LoadTarget) Step.Wait else it }
        assertFalse((step as Step.Finish).layoutSuspect)
        // Halaman presensi tak kunjung selesai "memuat" (internet lambat) → bukan.
        step = Step.Wait
        tick = 0
        brain = CheckerBrain(true)
        while (step !is Step.Finish) step = brain.next(tick++, PageKind.TARGET, Probe.LOADING)
        assertFalse((step as Step.Finish).layoutSuspect)
        // Halaman presensi termuat tapi kosong / status berganti-ganti terus / data akun tak pernah tampil /
        // dialihkan terus → curiga.
        assertTrue(run(FakeSiadin(sessionValid = true, cards = Probe.NO_TEXT, placeholder = false)).suspect)
        assertTrue(run(FakeSiadin(sessionValid = true, redirectsAway = true).apply { onTarget = false }).suspect)
        step = Step.Wait
        tick = 0
        brain = CheckerBrain(true)
        while (step !is Step.Finish) {
            step = brain.next(tick, PageKind.TARGET, if (tick % 2 == 0) Probe.BUTTON else Probe.WAITING)
            tick++
        }
        assertTrue((step as Step.Finish).layoutSuspect)
        step = Step.Wait
        tick = 0
        brain = CheckerBrain(true)
        while (step !is Step.Finish) step = brain.next(tick++, PageKind.TARGET, Probe.NOT_LOGGED_EMPTY)
        assertTrue((step as Step.Finish).layoutSuspect)
    }

    @Test
    fun untrustedPage_stopsImmediately() {
        val step = CheckerBrain(true).next(0, PageKind.UNTRUSTED, Probe.LOADING)
        assertEquals(Outcome.UNKNOWN, (step as Step.Finish).outcome)
    }

    /** Halaman gagal dimuat; [healAfter] = jumlah muat ulang sampai server pulih (null = tidak pernah). */
    private fun runFailing(failure: LoadFailure, healAfter: Int? = null, probeWhileDown: Probe = Probe.LOADING): Pair<Step.Finish, Int> {
        val brain = CheckerBrain(hasCredentials = true)
        var reloads = 0
        for (tick in 0..200) {
            val healed = healAfter != null && reloads >= healAfter
            val step = brain.next(tick, PageKind.TARGET, if (healed) Probe.BUTTON else probeWhileDown, failure.takeIf { !healed })
            if (step is Step.Finish) return step to tick
            if (step == Step.LoadTarget) reloads++
        }
        error("tidak selesai")
    }

    @Test
    fun serverDown_finishesFastWithCause() {
        // 1 Jan: SiAdin tidak menjawab. Dulu menunggu 80 dtk lalu "waktu habis" tanpa penyebab.
        for (probe in listOf(Probe.LOADING, Probe.NO_TEXT)) {
            val (f, tick) = runFailing(LoadFailure(FailReason.SERVER_DOWN, "HTTP 503"), probeWhileDown = probe)
            assertEquals(Outcome.UNKNOWN, f.outcome)
            assertEquals(FailReason.SERVER_DOWN, f.fail)
            assertEquals("HTTP 503", f.failCode)
            assertFalse("server mati bukan tanda tampilan berubah", f.layoutSuspect)
            assertTrue("terlalu lama: $tick", tick <= 15)
        }
    }

    @Test
    fun serverRecoversDuringCheck_presensiStillFound() {
        assertEquals(Outcome.OPEN, runFailing(LoadFailure(FailReason.SERVER_DOWN, "HTTP 502"), healAfter = 1).first.outcome)
        assertEquals(Outcome.OPEN, runFailing(LoadFailure(FailReason.SERVER_DOWN, "HTTP 502"), healAfter = 2).first.outcome)
    }

    @Test
    fun emptyTextWithFailedData_isNotTrusted() {
        // Halaman menulis "Belum Ada Presensi" padahal data presensinya gagal dimuat (HTTP 500).
        val (f, _) = runFailing(LoadFailure(FailReason.SERVER_DOWN, "HTTP 500"), probeWhileDown = Probe.EMPTY)
        assertEquals(Outcome.UNKNOWN, f.outcome)
        assertEquals(FailReason.SERVER_DOWN, f.fail)
        // Pulih setelah dimuat ulang → kartunya terbaca.
        assertEquals(Outcome.OPEN, runFailing(LoadFailure(FailReason.SERVER_DOWN, "HTTP 500"), healAfter = 1, probeWhileDown = Probe.EMPTY).first.outcome)
    }

    @Test
    fun certificateProblem_stopsImmediately() {
        val (f, tick) = runFailing(LoadFailure(FailReason.CERTIFICATE, "kedaluwarsa"))
        assertEquals(FailReason.CERTIFICATE, f.fail)
        assertEquals(0, tick)
    }

    @Test
    fun readableCardWinsOverFailure() {
        // Server membalas status error tapi kartunya tetap terbaca → percaya kartunya.
        val brain = CheckerBrain(hasCredentials = true)
        val steps = (0..5).map { brain.next(it, PageKind.TARGET, Probe.BUTTON, LoadFailure(FailReason.SERVER_DOWN, "HTTP 500")) }
        assertEquals(Outcome.OPEN, steps.filterIsInstance<Step.Finish>().first().outcome)
    }

    @Test
    fun newSiadinLook_isReportedAsChanged_notSlow() {
        // 1 Jan 2027: SiAdin ganti tampilan. Login berhasil, halaman presensi termuat, tapi penanda lama tidak ada.
        val brain = CheckerBrain(hasCredentials = true)
        var reloads = 0
        var end: Pair<Step.Finish, Int>? = null
        for (tick in 1..200) {
            val step = brain.next(tick, PageKind.TARGET, Probe.UNRECOGNIZED)
            if (step == Step.LoadTarget) reloads++
            if (step is Step.Finish) { end = step to tick; break }
        }
        val (f, tick) = end!!
        assertEquals(Outcome.UNKNOWN, f.outcome)
        assertEquals(FailReason.UNRECOGNIZED, f.fail)
        assertTrue(f.layoutSuspect)
        assertEquals(1, reloads)
        assertTrue("harus selesai sebelum batas waktu: $tick", tick < CheckerBrain.DEADLINE_SECONDS)
    }

    @Test
    fun partlyLoadedPage_thenCards_isStillRead() {
        // Kerangka halaman tampil lebih dulu, kartunya baru muncul 15 detik kemudian.
        val brain = CheckerBrain(hasCredentials = true)
        val end = (1..200).firstNotNullOf { t ->
            brain.next(t, PageKind.TARGET, if (t <= 15) Probe.UNRECOGNIZED else Probe.BUTTON) as? Step.Finish
        }
        assertEquals(Outcome.OPEN, end.outcome)
    }

    @Test
    fun slowLogin_isNotSentTwiceOrCalledRejected() {
        // Server butuh 30 detik memproses login: tidak dikirim ulang, tidak dibilang "ditolak".
        val brain = CheckerBrain(hasCredentials = true)
        val steps = mutableListOf<Step>()
        for (t in 1..200) {
            val (page, probe) = when {
                t == 1 -> PageKind.OTHER to Probe.LOGIN_FORM
                t <= 30 -> PageKind.OTHER to Probe.LOGGING_IN
                steps.contains(Step.LoadTarget) -> PageKind.TARGET to Probe.WAITING
                else -> PageKind.OTHER to Probe.UNRECOGNIZED
            }
            steps += brain.next(t, page, probe)
            if (steps.last() is Step.Finish) break
        }
        assertEquals(1, steps.count { it == Step.FillLogin })
        assertEquals(Outcome.WAITING, (steps.last() as Step.Finish).outcome)
    }

    @Test
    fun missingPage404_isLayoutChange() {
        val (f, _) = runFailing(LoadFailure(FailReason.UNRECOGNIZED, "HTTP 404"))
        assertEquals(FailReason.UNRECOGNIZED, f.fail)
        assertTrue(f.layoutSuspect)
    }

    @Test
    fun everyUnreadableEndingHasACause() {
        fun end(page: PageKind, probe: Probe, creds: Boolean = true): Step.Finish {
            val brain = CheckerBrain(creds)
            return (0..200).firstNotNullOf { brain.next(it, page, probe) as? Step.Finish }
        }
        assertEquals(FailReason.SLOW, end(PageKind.TARGET, Probe.LOADING).fail)
        assertEquals(FailReason.SLOW, end(PageKind.OTHER, Probe.LOADING).fail)
        assertEquals(FailReason.SLOW, end(PageKind.OTHER, Probe.LOGGING_IN).fail)
        assertEquals(FailReason.UNRECOGNIZED, end(PageKind.OTHER, Probe.UNRECOGNIZED).fail)
        assertEquals(FailReason.UNRECOGNIZED, end(PageKind.OTHER, Probe.NO_TEXT).fail)
        assertEquals(FailReason.UNRECOGNIZED, end(PageKind.TARGET, Probe.NO_TEXT).fail)
        assertEquals(FailReason.UNRECOGNIZED, end(PageKind.UNTRUSTED, Probe.LOADING).fail)
        assertEquals(FailReason.NOT_LOGGED, end(PageKind.TARGET, Probe.NOT_LOGGED).fail)
        assertEquals(FailReason.LOGIN_REJECTED, end(PageKind.TARGET, Probe.LOGIN_FORM).fail)
        assertEquals(FailReason.NO_CREDENTIALS, end(PageKind.TARGET, Probe.LOGIN_FORM, creds = false).fail)
        for (ok in listOf(Probe.WAITING, Probe.NO_CARD, Probe.EMPTY, Probe.BUTTON, Probe.DONE)) {
            assertEquals(null, end(PageKind.TARGET, ok).fail)
            // "Belum Ada Presensi" bukan bukti bahwa kartu bisa dibaca.
            assertEquals(ok != Probe.EMPTY, end(PageKind.TARGET, ok).sawCard)
        }
    }
}
