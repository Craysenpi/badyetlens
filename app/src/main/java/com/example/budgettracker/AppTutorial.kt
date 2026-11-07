package com.example.budgettracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class GuideStep(val icon: Int, val title: String, val instruction: String) {
    AddBalance(
        R.drawable.ic_wallet, "Add your first money source",
        "Tap Add beside Money sources. Enter a name and balance, then tap Save."
    ),
    BalanceReady(
        R.drawable.ic_wallet, "Your balance is ready",
        "Tap ⋮ to manage a source, or open Spend to record a purchase. Tap your profile for settings."
    ),
    Spend(
        R.drawable.ic_checklist, "Choose how to shop",
        "Use Single item for one purchase, Grocery trip to shop with a budget, or Plan Grocery to write a list first."
    ),
    Plan(
        R.drawable.ic_checklist, "Write your shopping list",
        "Tap Add item to list what you need. When your list is ready, tap Start shopping."
    ),
    Trip(
        R.drawable.ic_cart, "Shop within your trip budget",
        "Tap a planned item to buy it, or tap Add item to capture another purchase. Use Finish Shopping when done."
    ),
    SinglePurchase(
        R.drawable.ic_camera, "Record an item",
        "Tap Capture tag or item, or enter the details manually. Choose a payment source and check the total before tapping Purchase."
    ),
    GroceryPurchase(
        R.drawable.ic_camera, "Review this grocery item",
        "Capture the tag or enter the price. Adjust quantity or measurement if needed, then check the source and trip balance before tapping Purchase."
    ),
    History(
        R.drawable.ic_item, "Find your purchases",
        "Tap a grocery trip to expand it or tap an item to see the purchase and balance breakdown."
    )
}

@Composable
internal fun AppTutorialHint(step: GuideStep, onClose: () -> Unit, onNavigate: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(step.icon), null, Modifier.size(20.dp))
                Text("Quick guide", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onClose) {
                    Text(if (step == GuideStep.History) "Done" else "Hide")
                }
            }
            Text(step.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(step.instruction, Modifier.padding(top = 4.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall)
            when (step) {
                GuideStep.BalanceReady -> TextButton(onClick = { onNavigate("Spend") }) { Text("Open Spend") }
                GuideStep.Spend -> TextButton(onClick = { onNavigate("History") }) { Text("View History") }
                else -> Unit
            }
        }
    }
}
