package com.example.budgettracker

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.AudioManager
import android.media.ToneGenerator
import java.io.File
import java.io.Serializable
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import com.example.budgettracker.ui.theme.BudgetTrackerTheme

internal data class MoneySource(val id: String, val name: String, val balance: Long, val icon: String? = null) : Serializable
private fun defaultSourceIcon(name: String) = when {
    name.contains("saving", ignoreCase = true) -> "savings"
    name.contains("bank", ignoreCase = true) || name.contains("card", ignoreCase = true) -> "card"
    else -> "wallet"
}
internal data class Purchase(
    val id: String,
    val name: String,
    val price: Long,
    val source: String,
    val trip: String?,
    val photo: String? = null,
    val purchasedAt: Long? = null,
    val quantity: String? = null,
    val weightKg: String? = null,
    val moneyBefore: Long? = null,
    val budgetBefore: Long? = null,
    val payments: List<SourcePayment> = emptyList(),
    val tripBudget: Long? = null,
    val plannedId: String? = null,
    val measureUnit: String = "KG"
) : Serializable

internal data class SourcePayment(val name: String, val balanceBefore: Long, val amount: Long,
    val sourceId: String? = null) : Serializable

private fun historyDay(timestamp: Long?): String =
    timestamp?.let { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(it)) } ?: ""

private fun historyDayLabel(timestamp: Long?): String =
    timestamp?.let { SimpleDateFormat("M/d/yyyy", Locale.ROOT).format(Date(it)) } ?: "Date unavailable"

// Camera apps can recreate this activity. Keep the financial state with its draft.
private val sourceSaver = listSaver<SnapshotStateList<MoneySource>, MoneySource>(
    save = { it.toList() }, restore = { it.toMutableStateList() }
)
private val purchaseSaver = listSaver<SnapshotStateList<Purchase>, Purchase>(
    save = { it.toList() }, restore = { it.toMutableStateList() }
)
private val LocalCurrency = staticCompositionLocalOf { DisplayCurrency.USD }

@Composable
private fun money(value: Long) = LocalCurrency.current.format(value)
private fun cents(value: String): Long? = try {
    BigDecimal(value.trim()).setScale(2, java.math.RoundingMode.UNNECESSARY)
        .movePointRight(2).longValueExact().takeIf { it > 0 && it <= 100_000_000_000L }
} catch (_: Exception) { null }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsStore = remember { SettingsStore(this) }
            var settings by remember { mutableStateOf(settingsStore.load()) }
            var resetVersion by remember { mutableStateOf(0) }
            BudgetTrackerTheme(settings.theme) {
                key(resetVersion) {
                    val storage = remember { BudgetStorage(this) }
                    val loaded by produceState<Result<BudgetSnapshot>?>(null) {
                        val start = android.os.SystemClock.uptimeMillis()
                        val result = withContext(Dispatchers.IO) { runCatching { storage.load() } }
                        if (savedInstanceState == null && resetVersion == 0) {
                            delay((450L - (android.os.SystemClock.uptimeMillis() - start)).coerceAtLeast(0))
                        }
                        value = result
                    }
                    val snapshot = loaded
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = snapshot == null || settings.theme != "Dark"
                            isAppearanceLightNavigationBars = snapshot == null || settings.theme != "Dark"
                        }
                    }
                    if (snapshot == null) {
                        Box(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding(),
                            contentAlignment = Alignment.Center) {
                            Image(painterResource(R.drawable.badyetlens_wordmark),
                                contentDescription = "badyetlens", modifier = Modifier.fillMaxWidth(.72f).widthIn(max = 420.dp),
                                contentScale = ContentScale.FillWidth)
                        }
                    } else BudgetMenu(settings, onSettingsChange = {
                        if (!settingsStore.save(it)) false
                        else { settings = it; true }
                    }, onReset = {
                        if (!settingsStore.reset()) false
                        else {
                            settings = settingsStore.load()
                            resetVersion++
                            true
                        }
                    }) { openMenu, guideVisible, closeGuide ->
                        CompositionLocalProvider(LocalCurrency provides settings.currency) {
                            BudgetApp(settings, openMenu, storage, snapshot, guideVisible, closeGuide)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetApp(settings: AppSettings, openMenu: () -> Unit, storage: BudgetStorage,
    loaded: Result<BudgetSnapshot>, guideVisible: Boolean, closeGuide: () -> Unit) {
    val context = LocalContext.current
    val tone = remember(settings.sound) {
        if (settings.sound) runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull()
        else null
    }
    DisposableEffect(tone) { onDispose { tone?.release() } }
    if (loaded.isFailure) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Unable to open your saved data. Restart the app and try again.")
            }
        }
        return
    }
    val initial = loaded.getOrThrow()
    val sources = rememberSaveable(saver = sourceSaver) { initial.sources.toMutableStateList() }
    val purchases = rememberSaveable(saver = purchaseSaver) { initial.purchases.toMutableStateList() }
    var budget by rememberSaveable { mutableStateOf(initial.budget) }
    var tab by rememberSaveable { mutableStateOf("Dashboard") }
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    var spendOptions by rememberSaveable { mutableStateOf(false) }
    var parkedDraft by rememberSaveable { mutableStateOf(initial.parkedDraft) }
    var plannedId by rememberSaveable { mutableStateOf(initial.plannedId) }
    val checklist = rememberSaveable(saver = listSaver<SnapshotStateList<PlannedItem>, PlannedItem>(
        save = { it.toList() }, restore = { it.toMutableStateList() }
    )) { initial.checklist.toMutableStateList() }
    var editingPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var trip by rememberSaveable { mutableStateOf(initial.trip) }
    var photo by rememberSaveable { mutableStateOf(initial.photo) }
    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    var tagToRead by rememberSaveable { mutableStateOf<String?>(null) }
    var recognizedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var scannedPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var captureNotice by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var price by rememberSaveable { mutableStateOf(initial.price) }
    var quantity by rememberSaveable { mutableStateOf(initial.quantity) }
    var weightKg by rememberSaveable { mutableStateOf(initial.weightKg) }
    var pricing by rememberSaveable { mutableStateOf(initial.pricing.takeIf { initial.price.isNotBlank() } ?: "each") }
    var measureUnitKey by rememberSaveable { mutableStateOf(initial.measureUnit) }
    var selectedPurchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceId by rememberSaveable { mutableStateOf(initial.sourceId) }
    var finishShopping by rememberSaveable { mutableStateOf(false) }
    var cancelShopping by rememberSaveable { mutableStateOf(false) }
    var groceryReview by rememberSaveable { mutableStateOf(false) }
    var planningList by rememberSaveable { mutableStateOf(false) }
    var shoppingStarted by rememberSaveable { mutableStateOf(initial.shoppingStarted) }
    var showCart by rememberSaveable { mutableStateOf(false) }
    var removeItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var cartError by rememberSaveable { mutableStateOf("") }
    var saveFailed by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    var dialog by remember { mutableStateOf("") }
    var editingSource by remember { mutableStateOf<MoneySource?>(null) }
    var deleteSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var fieldName by remember { mutableStateOf("") }
    var fieldAmount by remember { mutableStateOf("") }
    var fieldIcon by remember { mutableStateOf("wallet") }
    var confirmOverBudget by rememberSaveable { mutableStateOf(false) }
    var additionalSourceId by rememberSaveable { mutableStateOf("") }
    var paymentError by rememberSaveable { mutableStateOf("") }
    var dialogError by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(1000) } }
    val spent = purchases.sumOf { it.price }
    val cartItems = trip?.let { activeTrip -> purchases.filter { it.trip == activeTrip } }.orEmpty()
    val cartTotal = cartItems.sumOf { it.price }
    val purchasedPlanIds = cartItems.mapNotNull { it.plannedId }.toSet()
    val uncheckedCount = checklist.count { it.id !in purchasedPlanIds }
    val remaining = budget - cartTotal
    val groceryMode = mode == "Grocery trip"
    val tripPage = tab == "Spend" && groceryMode && !spendOptions && !groceryReview
    val reviewPage = tab == "Spend" && mode.isNotEmpty() && !spendOptions && (!groceryMode || groceryReview)
    val showCartShortcut = trip != null && !tripPage && !reviewPage
    val total = sources.sumOf { it.balance }
    val count = quantity.toLongOrNull()?.coerceAtLeast(1) ?: 1L
    val measureUnit = MeasureUnit.from(measureUnitKey) ?: MeasureUnit.KG
    val measured = measurement(weightKg)
    val effectivePricing = when {
        pricing == "total" || MeasureUnit.from(pricing) != null -> pricing
        weightKg.isBlank() -> "each"
        measureUnit == MeasureUnit.G -> "KG"
        measureUnit == MeasureUnit.ML -> "L"
        measureUnit == MeasureUnit.OZ -> "LB"
        else -> measureUnit.name
    }
    val amountDue = cents(price)?.takeIf { weightKg.isBlank() || measured != null }
        ?.let { itemTotal(it, count, effectivePricing, measured, measureUnit) }
    fun snapshot() = BudgetSnapshot(
            sources.toList(), purchases.toList(), budget, mode, trip, photo, null,
            name, price, sourceId, quantity, weightKg, parkedDraft, checklist.toList(), plannedId,
            pricing, measureUnitKey, shoppingStarted
    )
    fun saveState() {
        saveFailed = !runCatching { storage.save(snapshot()) }.getOrDefault(false)
    }
    SideEffect { saveState() }
    BackHandler(enabled = tab != "Dashboard") {
        when {
            reviewPage && groceryMode -> groceryReview = false
            reviewPage || tripPage -> spendOptions = true
            else -> tab = "Dashboard"
        }
    }

    fun clearItem() {
        photo?.let { File(it).delete() }
        photo = null
        name = ""
        price = ""
        quantity = ""
        weightKg = ""
        pricing = "each"
        measureUnitKey = "KG"
        plannedId = null
        captureNotice = ""
        error = ""
        confirmOverBudget = false
        additionalSourceId = ""
        paymentError = ""
    }
    fun openSpendMode(nextMode: String) {
        if (mode != nextMode) {
            val restored = parkedDraft?.takeIf { it.mode == nextMode }
            if (mode.isNotEmpty()) {
                parkedDraft = ItemDraft(mode, photo, name, price, sourceId, quantity, weightKg, plannedId,
                    pricing, measureUnitKey)
            } else if (restored != null) {
                parkedDraft = null
            }
            photo = null
            clearItem()
            photo = restored?.photo
            name = restored?.name.orEmpty()
            price = restored?.price.orEmpty()
            quantity = restored?.quantity.orEmpty()
            weightKg = restored?.weightKg.orEmpty()
            pricing = restored?.pricing ?: "each"
            measureUnitKey = restored?.measureUnit ?: "KG"
            plannedId = restored?.plannedId
            sourceId = restored?.sourceId?.takeIf { id -> sources.any { it.id == id } }
                ?: sources.firstOrNull()?.id.orEmpty()
            mode = nextMode
        }
        spendOptions = false
        tab = "Spend"
    }
    fun buyPlannedItem(item: PlannedItem) {
        openSpendMode("Grocery trip")
        val hasDraft = photo != null || name.isNotBlank() || price.isNotBlank() ||
            quantity.isNotBlank() || weightKg.isNotBlank()
        if (hasDraft && plannedId != item.id) {
            cartError = "Finish or cancel your current item before opening another."
            return
        }
        if (plannedId != item.id) {
            clearItem()
            plannedId = item.id
            name = item.name
            quantity = item.quantity
            weightKg = item.weightKg
        }
        cartError = ""
        planningList = false
        groceryReview = true
        shoppingStarted = true
    }
    fun captureGroceryItem() {
        openSpendMode("Grocery trip")
        planningList = false
        groceryReview = true
        shoppingStarted = true
        cartError = ""
        if (photo == null && name.isBlank() && price.isBlank() && plannedId == null) cameraOpen = true
    }
    fun removePlannedItem(item: PlannedItem) {
        if (plannedId == item.id) plannedId = null
        if (parkedDraft?.plannedId == item.id) parkedDraft = parkedDraft?.copy(plannedId = null)
        checklist.remove(item)
    }
    fun closeGroceryTrip() {
        val activeTrip = trip ?: return
        purchases.indices.forEach { index ->
            val purchase = purchases[index]
            if (purchase.trip == activeTrip) purchases[index] = purchase.copy(tripBudget = budget)
        }
        if (mode == "Grocery trip") {
            clearItem()
            mode = ""
        } else if (parkedDraft?.mode == "Grocery trip") {
            parkedDraft?.photo?.let { File(it).delete() }
            parkedDraft = null
        }
        checklist.clear()
        trip = null
        budget = 0
        groceryReview = false
        planningList = false
        shoppingStarted = false
        showCart = false
        finishShopping = false
        cancelShopping = false
        tab = "Dashboard"
    }
    fun attachCapture(path: String) {
        if (File(path).length() == 0L) {
            error = "The captured photo is unavailable. Capture it again or enter the details manually."
            return
        }
        if (photo != path) photo?.let { File(it).delete() }
        photo = path
        captureNotice = "Photo attached. Enter the item details below."
        error = ""
        saveState()
    }
    fun dismissTagReview(keepPhoto: Boolean = false) {
        scannedPhoto?.let { if (keepPhoto) attachCapture(it) else File(it).delete() }
        scannedPhoto = null
        recognizedTag = null
    }
    LaunchedEffect(tagToRead) {
        val tag = tagToRead ?: return@LaunchedEffect
        try {
            val recognized = readPriceTag(context.applicationContext, tag)
            if (tagToRead != tag) return@LaunchedEffect
            if (hasPriceTagEvidence(recognized)) {
                val candidate = tagPrices(recognized).singleOrNull()
                if (candidate != null && !candidate.perKg && price.isBlank()) {
                    price = candidate.value.setScale(2).toPlainString()
                    pricing = "each"
                    if (name.isBlank()) name = tagProductName(recognized).orEmpty()
                    captureNotice = "Price tag read. Check the item name and total before purchasing."
                    error = ""
                    File(tag).delete()
                } else {
                    scannedPhoto = tag
                    recognizedTag = recognized
                    error = ""
                }
            } else {
                attachCapture(tag)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (tagToRead != tag) return@LaunchedEffect
            attachCapture(tag)
        }
        tagToRead = null
    }
    fun openDialog(kind: String, source: MoneySource? = null) {
        editingSource = source
        fieldName = source?.name ?: ""
        fieldIcon = source?.icon ?: defaultSourceIcon(source?.name ?: "")
        val currentAmount = if (kind == "budget") budget.takeIf { it > 0 } else source?.balance
        fieldAmount = currentAmount?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()
        dialogError = ""
        dialog = kind
    }
    fun purchaseItem(allowOverBudget: Boolean = false) {
        val amount = amountDue
        val source = sources.find { it.id == sourceId }
        error = when {
            name.isBlank() -> "Enter an item name."
            cents(price) == null -> "Enter a positive price with up to two decimal places."
            quantity.isNotBlank() && (quantity.trim().toLongOrNull() ?: 0L) <= 0 ->
                "Quantity must be a positive whole number, or leave it empty."
            weightKg.isNotBlank() && measured == null ->
                "Enter a positive weight or volume, such as 0.5 or 3/4."
            amount == null -> "Check the measurement unit and calculated total."
            source == null -> "Choose a payment source."
            !groceryMode && amount > source.balance -> "This source has insufficient funds. Choose another source."
            else -> ""
        }
        if (error.isNotEmpty() || amount == null || source == null) return
        val plan = if (groceryMode) paymentPlan(amount, remaining, source.balance) else PaymentPlan(amount, 0)
        if (plan.additionalAmount > 0 && !allowOverBudget) {
            additionalSourceId = ""
            paymentError = ""
            confirmOverBudget = true
            return
        }
        val additionalSource = sources.find { it.id == additionalSourceId && it.id != source.id }
        if (plan.additionalAmount > 0 &&
            (additionalSource == null || additionalSource.balance < plan.additionalAmount)) {
            paymentError = "Choose another source with enough money to cover the shortfall."
            confirmOverBudget = true
            return
        }
        val paymentLabel = if (plan.additionalAmount > 0 && additionalSource != null) {
            "${source.name} + ${additionalSource.name}"
        } else source.name
        val payments = mutableListOf<SourcePayment>()
        if (plan.primaryAmount > 0) payments.add(SourcePayment(source.name, source.balance, plan.primaryAmount, source.id))
        if (plan.additionalAmount > 0 && additionalSource != null) {
            payments.add(SourcePayment(additionalSource.name, additionalSource.balance, plan.additionalAmount, additionalSource.id))
        }
        purchases.add(Purchase(UUID.randomUUID().toString(), name.trim(), amount, paymentLabel,
            if (groceryMode) trip else null, photo,
            purchasedAt = System.currentTimeMillis(),
            quantity = quantity.trim().takeIf { it.isNotEmpty() },
            weightKg = weightKg.trim().takeIf { it.isNotEmpty() },
            moneyBefore = sources.sumOf { it.balance },
            budgetBefore = remaining.takeIf { groceryMode },
            payments = payments,
            tripBudget = budget.takeIf { groceryMode },
            plannedId = plannedId?.takeIf { groceryMode && it !in purchasedPlanIds },
            measureUnit = measureUnit.name))
        sources[sources.indexOf(source)] = source.copy(balance = source.balance - plan.primaryAmount)
        if (plan.additionalAmount > 0 && additionalSource != null) {
            sources[sources.indexOf(additionalSource)] = additionalSource.copy(
                balance = additionalSource.balance - plan.additionalAmount
            )
        }
        photo = null // Ownership transfers to the confirmed purchase.
        clearItem()
        tone?.startTone(ToneGenerator.TONE_PROP_ACK, 120)
        if (mode == "Single item") { mode = ""; tab = "Dashboard" }
        else groceryReview = false
    }

    fun removeCartItem(item: Purchase) {
        if (trip == null || item.trip != trip || purchases.none { it.id == item.id }) return
        val refunds = mutableMapOf<String, Long>()
        for (payment in item.payments) {
            val source = if (payment.sourceId != null) sources.find { it.id == payment.sourceId }
            else sources.singleOrNull { it.name == payment.name }
            if (source == null) {
                cartError = "The original payment source is unavailable. This item could not be removed."
                return
            }
            refunds[source.id] = (refunds[source.id] ?: 0L) + payment.amount
        }
        if (refunds.values.sum() != item.price) {
            cartError = "Payment details are unavailable for this item. This item could not be removed."
            return
        }
        val updatedSources = sources.map { it.copy(balance = it.balance + (refunds[it.id] ?: 0L)) }
        val updatedPurchases = purchases.filterNot { it.id == item.id }
        val saved = runCatching {
            storage.save(snapshot().copy(sources = updatedSources, purchases = updatedPurchases))
        }.getOrDefault(false)
        if (!saved) {
            cartError = "Unable to save the removal. Please try again."
            return
        }
        sources.clear()
        sources.addAll(updatedSources)
        purchases.remove(item)
        item.photo?.let { File(it).delete() }
    }

    Scaffold(
        floatingActionButton = {
            if (showCartShortcut) {
                FloatingActionButton(onClick = {
                    cartError = ""
                    showCart = true
                }) {
                    BadgedBox(badge = { Badge { Text(cartItems.size.toString()) } }) {
                        Icon(painterResource(R.drawable.ic_cart), "Active grocery trip, ${cartItems.size} purchased items")
                    }
                }
            }
        },
        bottomBar = {
            Column(Modifier.imePadding()) {
                if (reviewPage || tripPage) {
                    val source = sources.find { it.id == sourceId }
                    val after = if (tripPage) remaining else amountDue?.let {
                        if (groceryMode) remaining - it else source?.balance?.minus(it)
                    }
                    val balanceLabel = when {
                        tripPage && remaining < 0 -> "Over trip budget"
                        tripPage -> "Trip budget left"
                        groceryMode && after != null && after < 0 -> "Over trip budget after purchase"
                        groceryMode -> "Trip budget after purchase"
                        after != null && after < 0 -> "Payment shortfall"
                        else -> "Source balance after purchase"
                    }
                    Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                        PurchaseFooter(
                            total = if (tripPage) cartTotal else amountDue,
                            balanceLabel = balanceLabel, balance = after,
                            error = if (reviewPage) error else "",
                            cancelLabel = "Cancel",
                            confirmLabel = if (tripPage) "Finish Shopping" else "Purchase",
                            confirmEnabled = !tripPage || shoppingStarted,
                            onCancel = {
                                if (tripPage) cancelShopping = true
                                else {
                                    clearItem()
                                    if (groceryMode) groceryReview = false else mode = ""
                                }
                            },
                            onConfirm = { if (tripPage) finishShopping = true else purchaseItem() },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }
            NavigationBar {
                listOf("Dashboard" to "⌂", "Spend" to "+", "History" to "◷").forEach { (label, symbol) ->
                    NavigationBarItem(
                        selected = tab == label,
                        onClick = { tab = label },
                        icon = { Text(symbol, style = MaterialTheme.typography.headlineSmall) },
                        label = { Text(label) }
                    )
                }
            }
            }
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 20.dp).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Open settings menu", onClick = openMenu)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    val profilePhoto = settings.photo
                    if (profilePhoto == null) Text(settings.name.take(1).uppercase(), fontWeight = FontWeight.Bold)
                    else ItemPhoto(profilePhoto, Modifier.fillMaxSize().clip(CircleShape), thumbnail = true)
                }
                Column(Modifier.weight(1f)) {
                    Text("Hello ${settings.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(SimpleDateFormat("EEE, d MMM · h:mm a", Locale.getDefault()).format(now), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (saveFailed) Text("Unable to save changes on this device. Free up storage and try again.",
                color = MaterialTheme.colorScheme.error)
            if (tripPage) {
                Text(if (planningList) "Plan Grocery" else "Active Grocery Trip",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(if (remaining < 0) "Over trip budget" else "Trip budget left")
                                Text(money(kotlin.math.abs(remaining)), style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(onClick = { openDialog("budget") }) { Text("Edit budget") }
                        }
                        Text("${money(cartTotal)} spent of ${money(budget)}", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(
                            progress = { if (budget == 0L) 0f else (cartTotal.toFloat() / budget).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.onPrimary,
                            trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .25f)
                        )
                    }
                }
            }
            key(tab, tripPage, reviewPage) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(bottom = if (showCartShortcut) 80.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            if (guideVisible) {
                val guide = when {
                    tab == "Dashboard" -> if (sources.isEmpty()) GuideStep.AddBalance else GuideStep.BalanceReady
                    tab == "History" -> GuideStep.History
                    reviewPage -> if (groceryMode) GuideStep.GroceryPurchase else GuideStep.SinglePurchase
                    tripPage && planningList -> GuideStep.Plan
                    tripPage -> GuideStep.Trip
                    else -> GuideStep.Spend
                }
                AppTutorialHint(guide, onClose = closeGuide, onNavigate = { tab = it })
            }
            when (tab) {
                "Dashboard" -> {
                    Text("Balance", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Total money", style = MaterialTheme.typography.titleMedium)
                            Text(money(total), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                            Text("Across ${sources.size} money sources")
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Money sources", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { openDialog("source") }) { Text("+ Add") }
                    }
                    if (sources.isEmpty()) Text("Add Cash, Bank, Savings, or another money source to begin.")
                    sources.forEach { source ->
                        key(source.id) {
                            MoneySourceCard(
                                source,
                                onEdit = { openDialog("source", source) },
                                onDelete = { deleteSourceId = source.id }
                            )
                        }
                    }
                }
                "Spend" -> {
                    val choosingMode = mode.isEmpty() || spendOptions
                    if (!tripPage) Text(if (choosingMode) "Spend" else "Review Purchase",
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    if (!choosingMode) {
                        TextButton(onClick = { spendOptions = true }) { Text("Spend options") }
                    }
                    if (choosingMode) {
                        listOf("Single item" to "Pay directly from a money source",
                            "Grocery trip" to if (trip == null) "Set a budget for this trip" else "Continue your active trip",
                            "Plan Grocery" to "List items and estimate your spending"
                        ).forEach { (title, subtitle) ->
                            OutlinedCard(onClick = {
                                when {
                                    title == "Single item" -> openSpendMode(title)
                                    else -> {
                                        planningList = title == "Plan Grocery"
                                        cartError = ""
                                        groceryReview = false
                                        if (trip == null) openDialog("budget")
                                        else openSpendMode("Grocery trip")
                                    }
                                }
                            }) {
                                Row(Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center) {
                                        val icon = when (title) {
                                            "Plan Grocery" -> R.drawable.ic_checklist
                                            "Grocery trip" -> R.drawable.ic_cart
                                            else -> R.drawable.ic_item
                                        }
                                        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp).rotate(-90f))
                                }
                            }
                        }
                    } else if (tripPage) {
                        if (cartError.isNotEmpty()) Text(cartError, color = MaterialTheme.colorScheme.error)
                        if (checklist.isEmpty() && cartItems.isEmpty()) Text(
                            if (planningList) "Add items you plan to buy." else "Capture an item to add it to your trip."
                        )
                        val estimates = checklist.mapNotNull { it.estimate }
                        if (estimates.isNotEmpty()) Summary("Estimated cost", money(estimates.sum()))
                            GroceryNotepad(checklist, purchasedPlanIds, if (planningList) "Tap to edit" else "Tap to buy",
                                onItemClick = { item -> if (planningList) editingPlanId = item.id else buyPlannedItem(item) },
                                onAdd = { if (planningList) editingPlanId = "" else captureGroceryItem() }) { item ->
                                ItemActions("Actions for ${item.name}", "Remove from plan",
                                    onRemove = { removePlannedItem(item) },
                                    onEdit = if (item.id in purchasedPlanIds) null else { { editingPlanId = item.id } })
                            }
                        if (planningList && checklist.isNotEmpty()) {
                            Button(onClick = { planningList = false; shoppingStarted = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (shoppingStarted) "Continue shopping" else "Start shopping")
                            }
                        }
                        if (!planningList) {
                            val directItems = cartItems.filter { purchase -> checklist.none { it.id == purchase.plannedId } }
                            if (directItems.isNotEmpty()) Text("Purchased items", fontWeight = FontWeight.Bold)
                            directItems.asReversed().forEach { item ->
                                key(item.id) {
                                    OutlinedCard(Modifier.fillMaxWidth()) {
                                        PurchaseMediaRow(item, onClick = { selectedPurchaseId = item.id },
                                            onRemove = { cartError = ""; removeItemId = item.id })
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Card {
                                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    photo?.let { ItemPhoto(it, Modifier.fillMaxWidth().height(180.dp)) }
                                    val cameraReady = !cameraOpen && tagToRead == null
                                    Spacer(Modifier.height(12.dp))
                                    Button(onClick = { cameraOpen = true }, enabled = cameraReady,
                                        modifier = Modifier.fillMaxWidth()) {
                                        Icon(painterResource(R.drawable.ic_camera), null)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Capture tag or item")
                                    }
                                    if (captureNotice.isNotEmpty()) Text(captureNotice,
                                        modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                                    if (photo != null) TextButton(onClick = {
                                        photo?.let { File(it).delete() }
                                        photo = null
                                        captureNotice = ""
                                    }) {
                                        Text("Remove product photo")
                                    }
                                }
                            }
                            OutlinedTextField(name, { name = it; error = "" }, label = { Text("Item name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(price, { price = it; error = "" },
                                label = { Text("Price") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true)
                            QuantityStepper(count, onChange = {
                                quantity = it.takeIf { it > 1 }?.toString().orEmpty()
                                if (pricing == "total") pricing = "each"
                                error = ""
                            })
                            MeasurementInput(weightKg, measureUnit, MeasureUnit.from(effectivePricing), count,
                                onValue = {
                                    weightKg = it
                                    if (pricing == "total") pricing = "each"
                                    error = ""
                                },
                                onUnit = { unit ->
                                    measureUnitKey = unit.name
                                    MeasureUnit.from(pricing)?.let { if (it.volume != unit.volume) pricing = "each" }
                                    error = ""
                                })
                            PaymentSourcePicker(sources, sourceId, onSelect = { sourceId = it; error = "" })
                        }
                    }
                }
                "History" -> {
                    Text("Purchase history", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Summary("Total spent", money(spent))
                    if (purchases.isEmpty()) Text("Your confirmed purchases will appear here.")
                    purchases.reversed().sortedByDescending { it.purchasedAt ?: Long.MIN_VALUE }
                        .groupBy { historyDay(it.purchasedAt) }.forEach { (day, dailyItems) ->
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(historyDayLabel(dailyItems.first().purchasedAt),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold)
                                Text("${dailyItems.size} purchases · ${money(dailyItems.sumOf { it.price })} spent",
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Balance after purchases", style = MaterialTheme.typography.labelSmall)
                                val lastPurchase = dailyItems.first()
                                Text(lastPurchase.moneyBefore?.let { money(it - lastPurchase.price) } ?: "Unavailable",
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        dailyItems.groupBy { it.trip ?: it.id }.forEach { (groupId, items) ->
                            key(day, groupId) {
                                if (items.first().trip == null) {
                                    OutlinedCard(Modifier.fillMaxWidth()) {
                                        PurchaseMediaRow(items.first(), onClick = { selectedPurchaseId = items.first().id })
                                    }
                                } else {
                                    GroceryHistoryCard(
                                        items = items,
                                        active = items.first().trip == trip,
                                        tripId = day + groupId,
                                        onPurchaseClick = { selectedPurchaseId = it.id },
                                        completedBudget = items.first().tripBudget.takeIf { groupId != trip },
                                        spansDays = purchases.filter { it.trip == groupId }
                                            .map { historyDay(it.purchasedAt) }.distinct().size > 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
            }
            }
    if (cameraOpen) {
        GuidedCamera(onDismiss = { cameraOpen = false }) { path ->
            cameraOpen = false
            tagToRead = path
        }
    }
    if (tagToRead != null) AlertDialog(
        onDismissRequest = {},
        title = { Text("Checking capture") },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(onClick = {
                tagToRead?.let { File(it).delete() }
                tagToRead = null
            }) { Text("Cancel") }
        }
    )
    recognizedTag?.let { recognized ->
        PriceTagReview(recognized, name, weightKg.takeIf { measureUnit == MeasureUnit.KG }.orEmpty(),
            onDismiss = { dismissTagReview() },
            onUsePhoto = { dismissTagReview(keepPhoto = true) }) { itemName, total, weight ->
            if (itemName.isNotBlank()) name = itemName
            if (total != null) {
                price = total
                pricing = if (weight != null) "KG" else "each"
            }
            if (weight != null) { weightKg = weight; measureUnitKey = "KG" }
            dismissTagReview()
        }
    }
    if (showCart && trip != null) AlertDialog(
        onDismissRequest = { showCart = false },
        title = { Text("Shopping cart") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Summary("Spent", money(cartTotal))
                if (cartError.isNotEmpty()) Text(cartError, color = MaterialTheme.colorScheme.error)
                if (cartItems.isEmpty()) Text("Purchased items will appear here.")
                cartItems.asReversed().forEach { item ->
                    key(item.id) {
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            PurchaseMediaRow(item, onClick = { selectedPurchaseId = item.id },
                                onRemove = { cartError = ""; removeItemId = item.id })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                showCart = false
                openSpendMode("Grocery trip")
                planningList = false
                groceryReview = false
            }) { Text("Continue shopping") }
        },
        dismissButton = { TextButton(onClick = { showCart = false }) { Text("Close") } }
    )
    if (cancelShopping && trip != null) AlertDialog(
        onDismissRequest = { cancelShopping = false },
        title = { Text("Cancel shopping?") },
        text = { Text("This ends the trip and discards the grocery list and any unfinished grocery item. Confirmed purchases stay in History.") },
        confirmButton = {
            TextButton(onClick = { closeGroceryTrip() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("Cancel shopping")
            }
        },
        dismissButton = { TextButton(onClick = { cancelShopping = false }) { Text("Keep shopping") } }
    )
    editingPlanId?.let { id ->
        val item = checklist.find { it.id == id }
        PlannedItemEditor(item, onDismiss = { editingPlanId = null }, onSave = { updated ->
            if (item == null) checklist.add(updated)
            else checklist[checklist.indexOf(item)] = updated
            editingPlanId = null
        })
    }
    cartItems.find { it.id == removeItemId }?.let { item ->
        AlertDialog(
            onDismissRequest = { removeItemId = null },
            title = { Text("Remove purchased item?") },
            text = { Text("Remove ${item.name} and return ${money(item.price)} to its payment sources?") },
            confirmButton = {
                TextButton(onClick = { removeCartItem(item); removeItemId = null }) { Text("Remove item") }
            },
            dismissButton = { TextButton(onClick = { removeItemId = null }) { Text("Cancel") } }
        )
    }
    purchases.find { it.id == selectedPurchaseId }?.let { purchase ->
        AlertDialog(
            onDismissRequest = { selectedPurchaseId = null },
            title = { Text(purchase.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    purchase.photo?.let { ItemPhoto(it, Modifier.fillMaxWidth().height(200.dp)) }
                    Text(purchase.purchasedAt?.let {
                        SimpleDateFormat("EEE, d MMM yyyy · h:mm a", Locale.getDefault()).format(Date(it))
                    } ?: "Purchase date unavailable")
                    Text(if (purchase.trip != null) "Grocery purchase" else "Single purchase",
                        style = MaterialTheme.typography.labelMedium)
                    purchase.quantity?.let { Text("Quantity · $it pieces") }
                    purchase.weightKg?.let { Text("Measurement · $it ${MeasureUnit.from(purchase.measureUnit)?.label ?: "kg"}") }
                    Summary("Purchase total", money(purchase.price))
                    HorizontalDivider()
                    Text("Total money", fontWeight = FontWeight.Bold)
                    if (purchase.moneyBefore != null) {
                        Text("${money(purchase.moneyBefore)} − ${money(purchase.price)} = ${money(purchase.moneyBefore - purchase.price)}")
                    } else Text("Balance breakdown was not recorded for this older purchase.")
                    purchase.budgetBefore?.let {
                        Text("Budget", fontWeight = FontWeight.Bold)
                        Text("${money(it)} − ${money(purchase.price)} = ${money(it - purchase.price)}")
                    }
                    Text("Payment sources", fontWeight = FontWeight.Bold)
                    if (purchase.payments.isEmpty()) Text(purchase.source)
                    purchase.payments.forEach {
                        Text(it.name, fontWeight = FontWeight.SemiBold)
                        Text("${money(it.balanceBefore)} − ${money(it.amount)} = ${money(it.balanceBefore - it.amount)}")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedPurchaseId = null }) { Text("Close") } }
        )
    }
    sources.find { it.id == deleteSourceId }?.let { source ->
        AlertDialog(
            onDismissRequest = { deleteSourceId = null },
            title = { Text("Delete money source?") },
            text = { Text("Remove ${source.name} and its ${money(source.balance)} balance from your money sources? Past purchases will stay in History.") },
            confirmButton = {
                TextButton(onClick = {
                    sources.remove(source)
                    if (sourceId == source.id) sourceId = sources.firstOrNull()?.id.orEmpty()
                    if (additionalSourceId == source.id) additionalSourceId = ""
                    deleteSourceId = null
                    saveState()
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Delete source")
                }
            },
            dismissButton = { TextButton(onClick = { deleteSourceId = null }) { Text("Cancel") } }
        )
    }
    if (finishShopping) AlertDialog(
        onDismissRequest = { finishShopping = false },
        title = { Text("Finish Shopping?") },
        text = {
            Text("Is your shopping complete? Confirmed purchases are already saved." +
                (if (uncheckedCount > 0) " $uncheckedCount planned items are still unchecked." else "") +
                if (photo != null || name.isNotBlank() || price.isNotBlank())
                    " Your current unpurchased item will be discarded when you complete this trip." else "")
        },
        confirmButton = {
            TextButton(onClick = { closeGroceryTrip() }) { Text("Complete shopping") }
        },
        dismissButton = {
            TextButton(onClick = {
                finishShopping = false
            }) { Text(if (uncheckedCount > 0) "Back to list" else "Not yet") }
        }
    )
    if (confirmOverBudget) {
        val amount = amountDue ?: 0L
        val primary = sources.find { it.id == sourceId }
        val plan = paymentPlan(amount, remaining, primary?.balance ?: 0L)
        val eligible = sources.filter { it.id != sourceId && it.balance >= plan.additionalAmount }
        AlertDialog(
        onDismissRequest = { confirmOverBudget = false },
        title = { Text("Confirm payment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Purchase price ${money(amount)}", fontWeight = FontWeight.Bold)
                if (amount > remaining) {
                    Text("Over budget after purchase ${money(amount - remaining)}",
                        color = MaterialTheme.colorScheme.error)
                }
                Text("${primary?.name ?: "Selected source"} will pay ${money(plan.primaryAmount)}.")
                Text("Choose another source to pay the remaining ${money(plan.additionalAmount)}. Do you want to continue?")
                sources.filter { it.id != sourceId }.forEach { source ->
                    val enough = source.balance >= plan.additionalAmount
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = additionalSourceId == source.id,
                            enabled = enough,
                            onClick = { additionalSourceId = source.id; paymentError = "" }
                        )
                        SourceIcon(source.icon ?: defaultSourceIcon(source.name))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("${source.name} · ${money(source.balance)}")
                            if (!enough) Text("Insufficient funds", color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (eligible.isEmpty()) Text(
                    "No other source can cover this payment. Cancel and update your money sources.",
                    color = MaterialTheme.colorScheme.error
                )
                if (paymentError.isNotEmpty()) Text(paymentError, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = eligible.any { it.id == additionalSourceId }, onClick = {
                purchaseItem(allowOverBudget = true)
            }) { Text("Continue purchase") }
        },
        dismissButton = { TextButton(onClick = { confirmOverBudget = false }) { Text("Cancel") } }
    )
    }
    if (dialog.isNotEmpty()) AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text(if (dialog == "budget") {
            if (trip == null) "Set grocery trip budget" else "Edit trip budget"
        } else "Money source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (dialog == "source") OutlinedTextField(fieldName, { fieldName = it }, label = { Text("Name") }, singleLine = true)
                if (dialog == "source") {
                    Text("Source icon")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("wallet", "card", "savings").forEach { icon ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                FilterChip(
                                    selected = fieldIcon == icon,
                                    onClick = { fieldIcon = icon },
                                    label = { SourceIcon(icon) }
                                )
                                Text(icon.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (dialog == "budget") Text("Maximum trip budget ${money(cartTotal + total)}")
                OutlinedTextField(fieldAmount, { fieldAmount = it }, label = { Text(if (dialog == "budget") "Budget limit" else "Current balance") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                if (dialogError.isNotEmpty()) Text(dialogError, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = if (fieldAmount.trim() == "0" || fieldAmount.trim() == "0.00") 0L else cents(fieldAmount)
                dialogError = when {
                    amount == null -> "Enter a valid amount with up to two decimal places."
                    dialog == "budget" && (amount <= 0 || amount < cartTotal || amount > cartTotal + total) -> "Trip budget must cover this trip’s spending and fit your available funds."
                    dialog == "source" && fieldName.isBlank() -> "Enter a source name."
                    else -> ""
                }
                if (dialogError.isEmpty() && amount != null) {
                    if (dialog == "budget") {
                        budget = amount
                        val newTrip = trip == null
                        if (newTrip) trip = UUID.randomUUID().toString()
                        if (newTrip && !planningList) captureGroceryItem()
                        else openSpendMode("Grocery trip")
                    } else {
                        val source = editingSource
                        if (source == null) sources.add(MoneySource(UUID.randomUUID().toString(), fieldName.trim(), amount, fieldIcon))
                        else sources[sources.indexOf(source)] = source.copy(name = fieldName.trim(), balance = amount, icon = fieldIcon)
                    }
                    dialog = ""
                }
            }) { Text(if (dialog == "budget" && trip == null && !planningList) "Start shopping" else "Save") }
        },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancel") } }
    )
}

@Composable
private fun PurchaseFooter(
    total: Long?, balanceLabel: String, balance: Long?, cancelLabel: String, confirmLabel: String,
    onCancel: () -> Unit, onConfirm: () -> Unit, modifier: Modifier = Modifier, error: String = "",
    confirmEnabled: Boolean = true
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Purchase total", fontWeight = FontWeight.SemiBold)
            Text(total?.let { money(it) } ?: "—", fontWeight = FontWeight.Bold)
        }
        if (balance != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(balanceLabel, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(money(kotlin.math.abs(balance)), color = if (balance < 0) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text(cancelLabel, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.weight(1f)) {
                Text(confirmLabel, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}


@Composable
private fun QuantityStepper(quantity: Long, onChange: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Quantity", fontWeight = FontWeight.SemiBold)
            Text("Optional · defaults to 1", style = MaterialTheme.typography.bodySmall)
        }
        FilledTonalIconButton(onClick = { onChange(quantity - 1) }, enabled = quantity > 1) {
            Text("−", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { contentDescription = "Decrease quantity" })
        }
        Text(quantity.toString(), Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.Bold)
        FilledTonalIconButton(onClick = { onChange(quantity + 1) }, enabled = quantity < Long.MAX_VALUE) {
            Text("+", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { contentDescription = "Increase quantity" })
        }
    }
}

@Composable
private fun MeasurementInput(
    value: String, unit: MeasureUnit, rate: MeasureUnit?, quantity: Long,
    onValue: (String) -> Unit, onUnit: (MeasureUnit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value, onValue,
            label = { Text(if (quantity > 1) "Weight or volume per item" else "Weight or volume") },
            placeholder = { Text("1") }, singleLine = true, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(unit.label) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                MeasureUnit.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; onUnit(option) })
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("¼", "½", "¾").forEach { fraction ->
            FilterChip(selected = value == fraction, onClick = { onValue(fraction) }, label = { Text(fraction) })
        }
    }
    Text(if (rate != null) "Defaults to 1. Entered measurements use the price per ${rate.label}."
        else "Defaults to 1. Enter a measurement like 0.5 or 3/4 to adjust the total.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PaymentSourcePicker(sources: List<MoneySource>, selectedId: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = sources.find { it.id == selectedId }
    Text("Payment source", fontWeight = FontWeight.SemiBold)
    Box {
        OutlinedCard(onClick = { expanded = true }, enabled = sources.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selected != null) SourceIcon(selected.icon ?: defaultSourceIcon(selected.name))
                Column(Modifier.weight(1f)) {
                    Text(selected?.name ?: if (sources.isEmpty()) "Add a money source on Dashboard" else "Choose a source")
                    selected?.let { Text("${money(it.balance)} available", style = MaterialTheme.typography.bodySmall) }
                }
                Icon(painterResource(R.drawable.ic_expand), null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sources.forEach { source ->
                DropdownMenuItem(
                    text = { Text("${source.name} · ${money(source.balance)}") },
                    leadingIcon = { SourceIcon(source.icon ?: defaultSourceIcon(source.name)) },
                    onClick = { expanded = false; onSelect(source.id) }
                )
            }
        }
    }
}

@Composable
private fun PriceTagReview(
    recognized: String, initialName: String, initialWeight: String,
    onDismiss: () -> Unit, onUsePhoto: () -> Unit, onApply: (String, String?, String?) -> Unit
) {
    val prices = remember(recognized) { tagPrices(recognized) }
    var itemName by rememberSaveable(recognized) {
        mutableStateOf(initialName.ifBlank { tagProductName(recognized).orEmpty() })
    }
    var selected by rememberSaveable(recognized) { mutableStateOf(if (prices.size == 1) 0 else -1) }
    var perKg by rememberSaveable(recognized) { mutableStateOf(prices.singleOrNull()?.perKg == true) }
    var weight by rememberSaveable(recognized) { mutableStateOf(initialWeight) }
    val candidate = prices.getOrNull(selected)
    val total = candidate?.let {
        if (perKg) (if (weight.isBlank()) BigDecimal.ONE else measurement(weight))?.let { kilograms ->
            it.value.multiply(kilograms).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
        } else it.value.setScale(2).toPlainString()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review scanned tag") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(itemName, { itemName = it }, label = { Text("Item name") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text(if (prices.isEmpty()) "Enter the price manually after applying the name."
                    else "Choose the price that applies to your item.")
                TextButton(onClick = onUsePhoto) { Text("Use as product photo") }
                prices.forEachIndexed { index, item ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                            selected = index
                            perKg = item.perKg
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = selected == index, onClick = null)
                        Column {
                            Text(money(item.value.movePointRight(2).longValueExact()) + if (item.perKg) " / kg" else "",
                                fontWeight = FontWeight.SemiBold)
                            Text(item.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (candidate != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = perKg, onCheckedChange = { perKg = it })
                        Text("Price per kilogram")
                    }
                    if (perKg) OutlinedTextField(weight, { weight = it }, label = { Text("Weight (kg)") },
                        placeholder = { Text("1") }, singleLine = true)
                    total?.let { cents(it) }?.let { Text("Total ${money(it)}", fontWeight = FontWeight.SemiBold) }
                }
            }
        },
        confirmButton = {
            val validTotal = total?.takeIf { cents(it) != null }
            TextButton(enabled = validTotal != null || (candidate == null && itemName.isNotBlank()), onClick = {
                onApply(itemName.trim(), candidate?.value?.setScale(2)?.toPlainString(),
                    weight.trim().takeIf { perKg && validTotal != null })
            }) { Text(if (validTotal == null) "Use name" else "Use details") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Enter manually") } }
    )
}

@Composable
private fun GroceryNotepad(
    items: List<PlannedItem>,
    purchasedIds: Set<String>,
    actionLabel: String,
    onItemClick: (PlannedItem) -> Unit,
    onAdd: () -> Unit,
    actions: (@Composable (PlannedItem) -> Unit)? = null
) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(
        containerColor = MaterialTheme.colorScheme.surface
    )) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Shopping list", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onAdd) { Text("Add item") }
        }
        if (items.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = .35f))
        items.forEachIndexed { index, item ->
            key(item.id) {
                val purchased = item.id in purchasedIds
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val click = if (purchased) Modifier else Modifier.clickable(
                        role = Role.Button, onClickLabel = actionLabel, onClick = { onItemClick(item) }
                    )
                    Row(Modifier.weight(1f).then(click).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold,
                                textDecoration = if (purchased) TextDecoration.LineThrough else TextDecoration.None)
                            val details = listOfNotNull(
                                item.quantity.takeIf { it.isNotBlank() }?.let { "$it pieces" },
                                item.weightKg.takeIf { it.isNotBlank() }?.let { "$it kg" },
                                item.estimate?.let { "${money(it)} est." },
                                if (purchased) "Purchased" else actionLabel
                            )
                            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    actions?.invoke(item)
                }
                if (index < items.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}

@Composable
private fun PlannedItemEditor(item: PlannedItem?, onDismiss: () -> Unit, onSave: (PlannedItem) -> Unit) {
    var name by rememberSaveable(item?.id) { mutableStateOf(item?.name.orEmpty()) }
    var quantity by rememberSaveable(item?.id) { mutableStateOf(item?.quantity.orEmpty()) }
    var weight by rememberSaveable(item?.id) { mutableStateOf(item?.weightKg.orEmpty()) }
    var estimate by rememberSaveable(item?.id) {
        mutableStateOf(item?.estimate?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty())
    }
    var error by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Add planned item" else "Edit planned item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Item name") }, singleLine = true)
                OutlinedTextField(quantity, { quantity = it }, label = { Text("Quantity (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(weight, { weight = it }, label = { Text("Weight in kg (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(estimate, { estimate = it }, label = { Text("Estimated total (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val estimatedPrice = cents(estimate)
                error = when {
                    name.isBlank() -> "Enter an item name."
                    quantity.isNotBlank() && (quantity.trim().toLongOrNull() ?: 0) <= 0 ->
                        "Enter a positive whole number for quantity."
                    weight.isNotBlank() && (weight.trim().toBigDecimalOrNull()?.signum() ?: 0) <= 0 ->
                        "Enter a positive weight in kilograms."
                    estimate.isNotBlank() && estimatedPrice == null -> "Enter a positive estimated price with up to two decimal places."
                    else -> ""
                }
                if (error.isEmpty()) onSave(PlannedItem(item?.id ?: UUID.randomUUID().toString(),
                    name.trim(), quantity.trim(), weight.trim(), estimatedPrice))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PurchaseMediaRow(purchase: Purchase, onClick: (() -> Unit)? = null, onRemove: (() -> Unit)? = null) {
    ListItem(
        modifier = if (onClick == null) Modifier else Modifier.clickable(
            role = Role.Button, onClickLabel = "View purchase details", onClick = onClick
        ),
        headlineContent = {
            Text(purchase.name, fontWeight = FontWeight.SemiBold)
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val paymentLabel = if (purchase.payments.size > 1) {
                    purchase.payments.map { "${it.name} ${money(it.amount)}" }.joinToString(" + ")
                } else purchase.source
                Text(paymentLabel, style = MaterialTheme.typography.bodySmall)
                val itemDetails = listOfNotNull(
                    purchase.quantity?.let { "$it pieces" },
                    purchase.weightKg?.let { "$it ${MeasureUnit.from(purchase.measureUnit)?.label ?: "kg"}" }
                ).joinToString(" · ")
                if (itemDetails.isNotEmpty()) Text(itemDetails, style = MaterialTheme.typography.labelSmall)
                purchase.purchasedAt?.let {
                    Text(SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        leadingContent = {
            val thumbnail = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
            val path = purchase.photo
            if (path != null) ItemPhoto(path, thumbnail, thumbnail = true)
            else Box(thumbnail, contentAlignment = Alignment.Center) {
                Text("No photo", style = MaterialTheme.typography.labelSmall)
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(money(purchase.price), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                if (onRemove != null) ItemActions("Actions for ${purchase.name}", "Remove item", onRemove)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun GroceryHistoryCard(
    items: List<Purchase>, active: Boolean, tripId: String, spansDays: Boolean,
    completedBudget: Long?,
    onPurchaseClick: (Purchase) -> Unit
) {
    var expanded by rememberSaveable(tripId) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Expand grocery trip")
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse grocery trip" else "Expand grocery trip") {
                    expanded = !expanded
                }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_grocery), contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Grocery trip", fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium)
                Text("${items.size} ${if (items.size == 1) "item" else "items"} · ${if (active) "In progress" else "Completed"}",
                    style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(items.sumOf { it.price }), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                if (spansDays) Text("This day", style = MaterialTheme.typography.labelSmall)
            }
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(rotation))
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                HorizontalDivider()
                completedBudget?.let {
                    Text("Trip budget ${money(it)}", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
                items.forEachIndexed { index, purchase ->
                    PurchaseMediaRow(purchase, onClick = { onPurchaseClick(purchase) })
                    if (index < items.lastIndex) HorizontalDivider(Modifier.padding(start = 96.dp, end = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun MoneySourceCard(source: MoneySource, onEdit: () -> Unit, onDelete: () -> Unit) {
    OutlinedCard(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SourceIcon(source.icon ?: defaultSourceIcon(source.name))
            Text(source.name, modifier = Modifier.weight(1f))
            Text(money(source.balance), fontWeight = FontWeight.SemiBold)
            ItemActions("Actions for ${source.name}", "Delete source", onDelete, onEdit)
        }
    }
}

@Composable
private fun ItemActions(label: String, removeLabel: String, onRemove: () -> Unit, onEdit: (() -> Unit)? = null) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more), label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onEdit != null) DropdownMenuItem(text = { Text("Edit") }, onClick = {
                expanded = false
                onEdit()
            })
            DropdownMenuItem(text = { Text(removeLabel, color = MaterialTheme.colorScheme.error) }, onClick = {
                expanded = false
                onRemove()
            })
        }
    }
}

@Composable
private fun SourceIcon(kind: String) {
    val resource = when (kind) {
        "savings" -> R.drawable.ic_savings
        "card" -> R.drawable.ic_card
        else -> R.drawable.ic_wallet
    }
    Icon(painterResource(resource), contentDescription = kind, modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun ItemPhoto(path: String, modifier: Modifier = Modifier, thumbnail: Boolean = false) {
    var loading by remember(path) { mutableStateOf(true) }
    val bitmap by produceState<Bitmap?>(null, path) {
        loading = true
        try {
            value = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Photo could not be decoded" }
                // BitmapFactory.Options defaults to zero, which cannot be used as a divisor.
                val options = BitmapFactory.Options().apply { inSampleSize = 1 }
                while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1200) {
                    options.inSampleSize *= 2
                }
                val image = checkNotNull(BitmapFactory.decodeFile(path, options)) { "Photo could not be decoded" }
                val orientation = try {
                    ExifInterface(path).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                } catch (_: java.io.IOException) {
                    ExifInterface.ORIENTATION_NORMAL
                }
                val matrix = Matrix().apply {
                    when (orientation) {
                        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                        ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                        ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                        ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                        ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
                        ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
                    }
                }
                Bitmap.createBitmap(image, 0, 0, image.width, image.height, matrix, true)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            Log.e("ItemPhoto", "Unable to display captured photo", exception)
            value = null
        } finally {
            loading = false
        }
    }
    val image = bitmap
    if (image == null) Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            if (thumbnail) {
                if (loading) "Loading…" else "No preview"
            } else {
                if (loading) "Loading photo…" else "Unable to display this photo. Try retaking it."
            },
            style = if (thumbnail) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium
        )
    }
    else Image(image.asImageBitmap(), "Item photo", modifier,
        contentScale = if (thumbnail) ContentScale.Crop else ContentScale.Fit)
}

@Composable
private fun Summary(label: String, value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, modifier = Modifier.weight(1f))
            Text(value, fontWeight = FontWeight.Bold)
        }
    }
}

