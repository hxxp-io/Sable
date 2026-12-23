package com.hxxp.sable.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.cycle.PbacCalculator
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** Smoke: the writer produces a real PDF (header magic, non-trivial size) from rich + thin data. */
@RunWith(AndroidJUnit4::class)
class DoctorSummaryPdfWriterTest {

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    private fun write(content: DoctorSummaryContent): ByteArray {
        val out = ByteArrayOutputStream()
        DoctorSummaryPdfWriter(InstrumentationRegistry.getInstrumentation().targetContext)
            .write(content, out)
        return out.toByteArray()
    }

    @Test
    fun richData_producesAValidPdf_withFlagsAndHmb() {
        val periods = listOf(p(0, 9), p(20, 29), p(40, 49), p(60, 69)) // short + prolonged → flags
        val flow = listOf(
            FlowLogEntity(date = 2, intensityCode = FlowIntensity.HEAVY.code, productTypeCode = 1, productCount = 8, createdAt = 0L, updatedAt = 0L),
        )
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 80L, ageYears = 30)
        val content = DoctorSummaryContent.from(
            h, FlowHistoryCalculator.compute(flow, periods),
            flags = CycleFlagEngine.evaluate(h, 0L, 30, maskingActive = false),
            pbacScores = PbacCalculator.compute(flow, periods),
            maskingActive = false, todayEpochDay = 80L,
            birthControl = listOf(
                ContraceptionUse(1, ContraceptionType.INJECTION, null, null, 10L),
                ContraceptionUse(2, ContraceptionType.RING, PackSchedule.DAYS_21_7, 11L, 40L),
                ContraceptionUse(3, ContraceptionType.COPPER_IUD, null, 41L, null),
            ),
        )
        val bytes = write(content)
        assertTrue("PDF magic header", bytes.size > 4 && String(bytes, 0, 4) == "%PDF")
        assertTrue("non-trivial document", bytes.size > 1_000)
    }

    @Test
    fun thinData_stillProducesAValidPdf() {
        val h = CycleHistoryCalculator.compute(listOf(p(0)), todayEpochDay = 5L, ageYears = null)
        val content = DoctorSummaryContent.from(
            h, FlowHistoryCalculator.compute(emptyList(), listOf(p(0))),
            flags = emptyList(), pbacScores = emptyList(), maskingActive = true, todayEpochDay = 5L,
        )
        val bytes = write(content)
        assertTrue(bytes.size > 4 && String(bytes, 0, 4) == "%PDF")
    }
}
