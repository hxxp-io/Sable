package com.hxxp.sable.ui.calendar

import com.hxxp.sable.data.repository.UpdatePeriodResult
import com.hxxp.sable.domain.cycle.PeriodDateRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every way a date edit can end must reach the user - a crash or a silent no-op is a bug. */
class RunPeriodEditTest {

    @Test
    fun saved_meansNoMessage() = runTest {
        assertNull(runPeriodEdit { UpdatePeriodResult.Updated })
    }

    @Test
    fun aRefusal_carriesItsReason() = runTest {
        assertEquals(
            PeriodDateRules.Verdict.OVERLAPS_NEXT.name,
            runPeriodEdit { UpdatePeriodResult.Rejected(PeriodDateRules.Verdict.OVERLAPS_NEXT) },
        )
        assertEquals(REFUSAL_NOT_FOUND, runPeriodEdit { UpdatePeriodResult.NotFound })
    }

    @Test
    fun anException_becomesAMessage_notACrash() = runTest {
        assertEquals(REFUSAL_FAILED, runPeriodEdit { throw IllegalStateException("db closed") })
    }

    @Test(expected = CancellationException::class)
    fun cancellation_stillPropagates() = runTest {
        runPeriodEdit { throw CancellationException("left the screen") }
    }
}
