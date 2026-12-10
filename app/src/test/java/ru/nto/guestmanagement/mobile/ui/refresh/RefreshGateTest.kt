package ru.nto.guestmanagement.mobile.ui.refresh

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshGateTest {
    @Test
    fun ignoresLaunchWhileRunning() = runBlocking {
        val gate = RefreshGate()
        val runs = AtomicInteger()
        val release = CompletableDeferred<Unit>()

        val first = gate.launch(this) { runs.incrementAndGet(); release.await() }
        assertNotNull(first)
        assertNull(gate.launch(this) { runs.incrementAndGet() })

        release.complete(Unit)
        first!!.join()

        val next = gate.launch(this) { runs.incrementAndGet() }
        assertNotNull(next)
        next!!.join()
        assertEquals(2, runs.get())
    }

    @Test
    fun cancelStopsCurrentAndAllowsNewLaunch() = runBlocking {
        val gate = RefreshGate()
        val never = CompletableDeferred<Unit>()
        val first = gate.launch(this) { never.await() }!!

        gate.cancel()
        assertTrue(first.isCancelled)

        val next = gate.launch(this) { }
        assertNotNull(next)
        next!!.join()
    }

    @Test
    fun cancelWithoutRunningJobIsNoOp() {
        RefreshGate().cancel()
    }
}
