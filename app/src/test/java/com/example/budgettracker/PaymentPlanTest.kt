package com.example.budgettracker

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentPlanTest {
    @Test fun purchaseWithinBudgetUsesPrimarySource() {
        assertEquals(PaymentPlan(500, 0), paymentPlan(500, 1000, 2000))
    }

    @Test fun overBudgetAmountRequiresAnotherSourceEvenWithEnoughPrimaryFunds() {
        assertEquals(PaymentPlan(1000, 500), paymentPlan(1500, 1000, 3000))
    }

    @Test fun primaryBalanceShortfallAlsoRequiresAnotherSource() {
        assertEquals(PaymentPlan(400, 1100), paymentPlan(1500, 1000, 400))
    }

    @Test fun alreadyOverBudgetRequiresFullPriceFromAnotherSource() {
        assertEquals(PaymentPlan(0, 1500), paymentPlan(1500, -500, 3000))
    }

    @Test fun exactBudgetAndSourceBalanceNeedNoAdditionalFunds() {
        assertEquals(PaymentPlan(1000, 0), paymentPlan(1000, 1000, 1000))
    }
}
