package com.example.budgettracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceTagTest {
    @Test fun identifiesPriceTagWithoutTreatingPackageWeightAsPrice() {
        assertTrue(hasPriceTagEvidence("Whole Milk 1 L\n₱99.50"))
        assertTrue(hasPriceTagEvidence("Bananas\n240.00/kg"))
        assertTrue(hasPriceTagEvidence("Whole Milk\n99.50"))
        org.junit.Assert.assertFalse(hasPriceTagEvidence("Whole Milk 1 L\nNet weight 500 g\n4800123456789"))
    }
    @Test fun suggestsProductNameAfterSkippingTagMetadata() {
        assertEquals("Whole Milk 1 L", tagProductName("SALE PRICE\nWhole Milk 1 L\nPHP 99.50\nSKU 1245"))
    }

    @Test fun separatesProductNameFromInlinePrice() {
        assertEquals("Bananas", tagProductName("Bananas ₱85.00/kg"))
    }

    @Test fun priceOnlyTagHasNoNameSuggestion() {
        assertEquals(null, tagProductName("PHP 99.50\n250 g\nSKU 1245"))
        assertEquals(null, tagProductName("99.50/kg"))
    }
    @Test fun keepsRegularAndSalePrices() {
        assertEquals(listOf("129.99", "99.5"), tagPrices("Regular ₱129.99\nSale ₱99.50").map { it.value.toPlainString() })
    }

    @Test fun recognizesPricePerKilogram() {
        val price = tagPrices("₱240.00/kg").single()
        assertEquals("240", price.value.toPlainString())
        assertTrue(price.perKg)
    }

    @Test fun excludesWeightBarcodeAndPercentage() {
        assertEquals(listOf("1250.5"), tagPrices("1.50 kg\n4800123456789\n20% off\nPHP 1,250.50")
            .map { it.value.toPlainString() })
    }
}
