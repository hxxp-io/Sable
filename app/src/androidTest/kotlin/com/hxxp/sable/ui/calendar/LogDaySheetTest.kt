package com.hxxp.sable.ui.calendar

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.ProductType
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The optional PBAC-style detail in the log sheet (decision A / Phase 2.4 substrate): offered only when
 * a flow intensity exists, collapsed by default, auto-expanded when detail already exists, and every
 * change writes the FULL detail set (one field can never clobber another).
 *
 * EVERY interaction goes through performScrollTo() first. The sheet became scrollable (its content
 * overflows a phone once the detail section is expanded, and was previously CLIPPED with no way to
 * reach it), so a node can be composed and in the semantics tree while sitting outside the viewport -
 * where performClick() lands nothing. That is exactly what a real user hits, and it is what CI caught
 * on a smaller emulator than the one used locally.
 *
 * This matters most for the negative assertions: stepper_decrementAtTheFloor_writesNothing asserts
 * that NO write happened, so an un-landed click made it pass for entirely the wrong reason - a test
 * that could no longer fail. Scrolling first is what restores its meaning.
 */
@RunWith(AndroidJUnit4::class)
class LogDaySheetTest {

    @get:Rule
    val rule = createComposeRule()

    private data class Captured(
        var clot: ClotSize? = null,
        var product: ProductType? = null,
        var products: Int? = null,
        var flooding: Int? = null,
        var calls: Int = 0,
    )

    private fun show(detail: DayDetail, captured: Captured) {
        rule.setContent {
            SableTheme {
                LogDaySheet(
                    detail = detail,
                    onDismiss = {},
                    onStartPeriod = {},
                    onRemovePeriodStart = {},
                    onEndPeriod = { _, _ -> },
                    onSetFlow = { _, _ -> },
                    onClearFlow = {},
                    onSetFlowDetail = { _, clot, product, products, flooding ->
                        captured.clot = clot
                        captured.product = product
                        captured.products = products
                        captured.flooding = flooding
                        captured.calls++
                    },
                    onEditPeriodDates = { _, _, _ -> com.hxxp.sable.data.repository.UpdatePeriodResult.Updated },
                )
            }
        }
    }

    private fun detail(
        flow: FlowIntensity? = FlowIntensity.MEDIUM,
        clot: ClotSize? = null,
        product: ProductType? = null,
        products: Int? = null,
        flooding: Int? = null,
    ) = DayDetail(
        epochDay = 100L, isPeriodStart = true, flow = flow, endablePeriodId = null,
        clotSize = clot, productType = product, productCount = products, floodingCount = flooding,
    )

    @Test
    fun noFlowLogged_offersNoDetailToggle() {
        show(detail(flow = null), Captured())
        rule.onNodeWithText("Add detail (optional)").assertDoesNotExist()
    }

    @Test
    fun detailIsCollapsedByDefault_andExpandsOnDemand() {
        show(detail(), Captured())
        rule.onNodeWithText("Product used").assertDoesNotExist() // hidden until asked for
        rule.onNodeWithText("Add detail (optional)").performScrollTo().performClick()
        rule.onNodeWithText("Product used").assertExists()
        rule.onNodeWithText("Clots").assertExists()
    }

    @Test
    fun selectingAProduct_writesTheFullDetailSet_preservingOtherFields() {
        val captured = Captured()
        show(detail(clot = ClotSize.SMALL, products = 4), captured) // existing detail → auto-expands
        rule.onNodeWithText("Tampon").performScrollTo().performClick()
        assertEquals(ProductType.TAMPON, captured.product)
        assertEquals("existing clot preserved", ClotSize.SMALL, captured.clot)
        assertEquals("existing count preserved", 4, captured.products)
    }

    @Test
    fun stepper_incrementsFromNotRecorded_toOne() {
        val captured = Captured()
        show(detail(product = ProductType.PAD), captured) // auto-expanded via existing product
        rule.onNodeWithContentDescription("Increase Products used this day")
            .performScrollTo()
            .performClick()
        assertEquals(1, captured.products)
        assertEquals("product preserved", ProductType.PAD, captured.product)
    }

    @Test
    fun stepper_decrementAtTheFloor_writesNothing() {
        val captured = Captured()
        show(detail(product = ProductType.PAD), captured) // auto-expanded; counts start not-recorded (0)
        rule.onNodeWithContentDescription("Decrease Products used this day")
            .performScrollTo()
            .performClick()
        assertEquals("no write at the floor", 0, captured.calls)
    }

    @Test
    fun tappingTheSelectedProduct_clearsIt() {
        val captured = Captured()
        show(detail(product = ProductType.CUP), captured)
        rule.onNodeWithText("Cup").performScrollTo().performClick()
        assertEquals(1, captured.calls)
        assertEquals(null, captured.product)
    }
}
