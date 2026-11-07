package com.example.budgettracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ItemPricingTest {
    @Test fun perItemPriceMultipliesByQuantity() {
        assertEquals(15000L, itemTotal(5000, 3, "each", null, MeasureUnit.KG))
    }

    @Test fun calculatesHalfAndThreeQuarterKilo() {
        assertEquals(2500L, itemTotal(5000, 1, "KG", measurement("½"), MeasureUnit.KG))
        assertEquals(3750L, itemTotal(5000, 1, "KG", measurement("3/4"), MeasureUnit.KG))
    }

    @Test fun missingMeasurementDefaultsToOneRateUnit() {
        assertEquals(5000L, itemTotal(5000, 1, "KG", null, MeasureUnit.G))
        assertEquals(10000L, itemTotal(5000, 1, "KG", measurement("2"), MeasureUnit.KG))
    }

    @Test fun convertsWeightAndVolumeUnits() {
        assertEquals(2500L, itemTotal(5000, 1, "KG", measurement("500"), MeasureUnit.G))
        assertEquals(5000L, itemTotal(5000, 2, "L", measurement("500"), MeasureUnit.ML))
        assertNull(itemTotal(5000, 1, "KG", measurement("500"), MeasureUnit.ML))
    }

    @Test fun fixedTotalRetainsPreviouslyEnteredAmount() {
        assertEquals(5000L, itemTotal(5000, 3, "total", measurement("1 1/2"), MeasureUnit.KG))
    }
}
