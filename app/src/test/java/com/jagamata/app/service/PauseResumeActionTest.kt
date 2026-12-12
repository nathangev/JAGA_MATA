package com.jagamata.app.service

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Keputusan akhir jeda (poin #3): FGS kamera tidak boleh di-start dari latar di
 * Android 11+ (dulu melempar exception di coroutine → app crash) → notifikasi.
 */
class PauseResumeActionTest {
    private fun action(
        desired: Boolean = true,
        paused: Boolean = false,
        running: Boolean = false,
        foreground: Boolean = false,
        sdk: Int = 34,
    ) = PauseResumeWorker.resumeAction(desired, paused, running, foreground, sdk)

    @Test
    fun `aplikasi di depan langsung start service`() {
        assertEquals(ResumeAction.START_SERVICE, action(foreground = true))
    }

    @Test
    fun `di latar pada Android 11 ke atas menampilkan notifikasi bukan start`() {
        assertEquals(ResumeAction.NOTIFY, action(sdk = 30))
        assertEquals(ResumeAction.NOTIFY, action(sdk = 35))
    }

    @Test
    fun `di latar pada Android 10 ke bawah boleh start`() {
        assertEquals(ResumeAction.START_SERVICE, action(sdk = 29))
    }

    @Test
    fun `tidak diinginkan masih jeda atau sudah jalan tidak melakukan apa-apa`() {
        assertEquals(ResumeAction.NONE, action(desired = false, foreground = true))
        assertEquals(ResumeAction.NONE, action(paused = true, foreground = true))
        assertEquals(ResumeAction.NONE, action(running = true, foreground = true))
    }
}
