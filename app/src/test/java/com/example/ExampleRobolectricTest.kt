package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CaptureTier
import com.example.data.DimensionSource
import com.example.data.MaterialQualityTier
import com.example.data.ScopeCraftDatabase
import com.example.data.TradeTemplateType
import com.example.domain.OfflineTradeCalculators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ScopeCraft", appName)
    }

    @Test
    fun `offline deterministic calculator computes paint drywall and trim totals accurately`() {
        val catalog = ScopeCraftDatabase.defaultPriceBookCatalog()
        val quote = OfflineTradeCalculators.generateDeterministicQuote(
            title = "Bedroom Skim & Repaint",
            clientName = "Test Client",
            clientPhone = "555-0100",
            jobAddress = "100 Main St",
            tradeType = TradeTemplateType.INTERIOR_PAINT,
            captureTier = CaptureTier.OFFLINE_CALCULATOR,
            lengthFt = 14,
            widthFt = 12,
            ceilingHeightFt = 8,
            dimensionSource = DimensionSource.ROOM_PRESET,
            materialTier = MaterialQualityTier.STANDARD,
            hourlyLaborRate = 75.0,
            materialMarkupPercent = 20.0,
            taxRatePercent = 8.25,
            voiceTranscript = "Skim cracked wall, paint walls and trim, replace baseboards",
            selectedScopeChips = listOf("skim_coat", "paint_walls_2c", "replace_baseboards", "paint_trim"),
            capturedFrames = emptyList(),
            priceBook = catalog
        )

        assertTrue("Expected non-empty line items", quote.parseLineItems().isNotEmpty())
        assertTrue("Expected positive grand total", quote.grandTotal > 500.0)
        assertEquals(52, quote.perimeterLinearFt)

        // Verify tier switch increases price from Budget -> Standard -> Pro
        val budgetQuote = OfflineTradeCalculators.repriceQuoteForMaterialTier(quote, MaterialQualityTier.BUDGET, catalog)
        val proQuote = OfflineTradeCalculators.repriceQuoteForMaterialTier(quote, MaterialQualityTier.PRO_PREMIUM, catalog)
        assertTrue(budgetQuote.materialsSubtotal < quote.materialsSubtotal)
        assertTrue(proQuote.materialsSubtotal > quote.materialsSubtotal)

        // Verify rescaling with identical dimensions preserves exact line items (no rounding drift)
        val unchanged = OfflineTradeCalculators.rescaleQuoteForNewDimensions(
            quote = quote,
            newLengthFt = 14,
            newWidthFt = 12,
            newCeilingFt = 8,
            newSource = DimensionSource.MANUAL_STEPPER
        )
        assertEquals(quote.grandTotal, unchanged.grandTotal, 0.01)
    }
}
