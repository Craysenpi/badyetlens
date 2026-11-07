package com.example.budgettracker

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import com.example.budgettracker.ui.theme.budgetThemeColors

internal enum class DisplayCurrency(val title: String, val symbol: String) {
    USD("US dollar", "$"),
    PHP("Philippine peso", "₱"),
    SGD("Singapore dollar", "S$"),
    EUR("Euro", "€"),
    GBP("British pound", "£"),
    AUD("Australian dollar", "A$"),
    CAD("Canadian dollar", "C$"),
    INR("Indian rupee", "₹");

    fun format(cents: Long): String = symbol + BigDecimal.valueOf(cents, 2).toPlainString()
}

internal data class AppSettings(
    val name: String = "User",
    val photo: String? = null,
    val theme: String = "Forest",
    val sound: Boolean = true,
    val currency: DisplayCurrency = DisplayCurrency.USD
)

internal class SettingsStore(private val context: Context) {
    private val preferences = context.getSharedPreferences("budget_state", Context.MODE_PRIVATE)

    fun load() = AppSettings(
        name = preferences.getString("profile_name", null) ?: "User",
        photo = preferences.getString("profile_photo", null),
        theme = preferences.getString("theme", null) ?: "Forest",
        sound = preferences.getBoolean("sound", true),
        currency = DisplayCurrency.entries.firstOrNull { it.name == preferences.getString("currency", null) }
            ?: DisplayCurrency.USD
    )

    fun save(settings: AppSettings) = preferences.edit()
        .putString("profile_name", settings.name)
        .putString("profile_photo", settings.photo)
        .putString("theme", settings.theme)
        .putBoolean("sound", settings.sound)
        .putString("currency", settings.currency.name)
        .commit()

    fun reset(): Boolean {
        val profile = load()
        if (!preferences.edit().clear()
                .putString("profile_name", profile.name)
                .putString("profile_photo", profile.photo)
                .commit()) return false
        File(context.filesDir, "item_photos").deleteRecursively()
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        return true
    }
}

@Composable
internal fun BudgetMenu(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Boolean,
    onReset: () -> Boolean,
    content: @Composable (openMenu: () -> Unit, guideVisible: Boolean, closeGuide: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val tutorialPreferences = remember(context) {
        context.getSharedPreferences("budget_state", Context.MODE_PRIVATE)
    }
    var guideVisible by rememberSaveable {
        mutableStateOf(!tutorialPreferences.getBoolean("inline_guide_seen", false))
    }
    var dialog by rememberSaveable { mutableStateOf("") }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    fun discardDraft() {
        if (draftPhoto != settings.photo) draftPhoto?.let { File(it).delete() }
        draftPhoto = null
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                val directory = File(context.filesDir, "profile_photos")
                var file: File? = null
                try {
                    check(directory.isDirectory || directory.mkdirs())
                    file = File.createTempFile("profile_", ".image", directory)
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
                    check(bounds.outWidth > 0 && bounds.outHeight > 0)
                    file.absolutePath
                } catch (_: Exception) {
                    file?.delete()
                    null
                }
            }
            importing = false
            if (path == null) message = "Unable to open that picture."
            else {
                discardDraft()
                draftPhoto = path
                message = ""
            }
        }
    }
    fun closeDrawer() { scope.launch { drawer.close() } }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
        ModalDrawerSheet(drawerState = drawer, modifier = Modifier.widthIn(max = 320.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = { closeDrawer() }) { Text("Close") }
            }
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val avatar = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                val photo = settings.photo
                if (photo != null) ItemPhoto(photo, avatar, thumbnail = true)
                else Box(avatar, contentAlignment = Alignment.Center) { Text(settings.name.take(1).uppercase()) }
                Column {
                    Text(settings.name, style = MaterialTheme.typography.titleMedium)
                    Text("Your profile", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Personalize", Modifier.padding(top = 12.dp, start = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            DropdownMenuItem(text = { Text("Edit profile") }, onClick = {
                closeDrawer()
                draftName = settings.name
                draftPhoto = settings.photo
                message = ""
                dialog = "Profile"
            })
            DropdownMenuItem(text = { Text("Change Theme") }, leadingIcon = { ThemeSwatch(settings.theme) },
                onClick = { closeDrawer(); dialog = "Theme"; message = "" })
            DropdownMenuItem(
                text = { Text("Change Currency · ${settings.currency.name}") },
                leadingIcon = { Text(settings.currency.symbol, style = MaterialTheme.typography.titleMedium) },
                onClick = { closeDrawer(); dialog = "Currency"; message = "" }
            )
            HorizontalDivider()
            Text("Storage", Modifier.padding(top = 12.dp, start = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            DropdownMenuItem(text = { Text("Clear storage", color = MaterialTheme.colorScheme.error) }, onClick = {
                closeDrawer()
                message = ""
                dialog = "Storage"
            })
            HorizontalDivider()
            Text("About", Modifier.padding(top = 12.dp, start = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            DropdownMenuItem(text = { Text("App tutorial") }, onClick = { closeDrawer(); guideVisible = true })
            DropdownMenuItem(text = { Text("About badyetlens") }, onClick = { closeDrawer(); dialog = "About" })
            DropdownMenuItem(text = { Text("Privacy Policy") }, onClick = { closeDrawer(); dialog = "Privacy" })
            DropdownMenuItem(text = { Text("Terms of Use") }, onClick = { closeDrawer(); dialog = "Terms" })
            }
        }
    }) {
        content({ scope.launch { drawer.open() } }, guideVisible) {
            tutorialPreferences.edit().putBoolean("inline_guide_seen", true).apply()
            guideVisible = false
        }
    }
    when (dialog) {
        "Profile" -> AlertDialog(
            onDismissRequest = { if (!importing) { discardDraft(); dialog = "" } },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(draftName, { draftName = it }, label = { Text("Name") }, singleLine = true)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { pickPhoto.launch("image/*") }, enabled = !importing,
                            modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)) {
                            val picture = draftPhoto
                            if (picture != null) ItemPhoto(picture, Modifier.fillMaxSize().clip(CircleShape), thumbnail = true)
                            else Icon(painterResource(R.drawable.ic_profile), "Choose profile picture",
                                Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        TextButton(enabled = !importing, onClick = { pickPhoto.launch("image/*") }) {
                            Text(if (importing) "Opening picture…" else "Choose picture (optional)")
                        }
                    }
                    if (draftPhoto != null) TextButton(enabled = !importing, onClick = { discardDraft() }) {
                        Text("Remove picture")
                    }
                    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !importing && draftName.isNotBlank(), onClick = {
                    val updated = settings.copy(name = draftName.trim(), photo = draftPhoto)
                    if (onSettingsChange(updated)) {
                        if (settings.photo != draftPhoto) settings.photo?.let { File(it).delete() }
                        dialog = ""
                    } else message = "Unable to save profile."
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { discardDraft(); dialog = "" }) { Text("Cancel") }
            }
        )
        "Theme" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Change Theme") },
            text = {
                Column {
                    listOf("Sky", "Forest", "Pink", "Purple", "Dark").forEach { theme ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = settings.theme == theme, role = Role.RadioButton,
                                onClick = {
                                    if (onSettingsChange(settings.copy(theme = theme))) dialog = ""
                                    else message = "Unable to save theme."
                                }
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ThemeSwatch(theme)
                            Text(theme, Modifier.weight(1f).padding(start = 12.dp))
                            RadioButton(selected = settings.theme == theme, onClick = null)
                        }
                    }
                    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } }
        )
        "Currency" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Change Currency") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Updates the currency label on all amounts. Saved numbers stay the same.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    DisplayCurrency.entries.forEach { currency ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = settings.currency == currency, role = Role.RadioButton,
                                onClick = {
                                    if (onSettingsChange(settings.copy(currency = currency))) dialog = ""
                                    else message = "Unable to save currency."
                                }
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(currency.symbol, Modifier.width(34.dp))
                            Text("${currency.name} · ${currency.title}", Modifier.weight(1f))
                            RadioButton(selected = settings.currency == currency, onClick = null)
                        }
                    }
                    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } }
        )
        "Storage" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Clear storage?") },
            text = {
                Text(message.ifEmpty {
                    "This deletes your money sources, budget, purchase history, purchase photos, and active trip, and resets theme, currency, and sound. Your profile name and picture will be kept."
                })
            },
            confirmButton = {
                TextButton(
                    onClick = { if (onReset()) dialog = "" else message = "Unable to clear app data." },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear storage") }
            },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancel") } }
        )
        "About" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(stringResource(R.string.app_name)) },
            text = {
                @Suppress("DEPRECATION")
                val version = remember(context) {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }
                Column(Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.badyetlens_logo), contentDescription = "badyetlens logo",
                        modifier = Modifier.fillMaxWidth().height(112.dp))
                    Text(stringResource(R.string.about_description))
                    Text("Developed by ${stringResource(R.string.app_developer)}")
                    version?.let { Text("Version $it · Testing release", style = MaterialTheme.typography.labelMedium) }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } }
        )
        "Privacy" -> InformationDialog("Privacy Policy", onDismiss = { dialog = "" }) {
            Text("Testing draft · badyetlens · Craig Eminem Lamsen", style = MaterialTheme.typography.labelMedium)
            Text("The app stores your profile, money sources, balances, grocery plans, purchase records, and optional photos in app storage. A profile name and picture are for display. The app does not require an account.")
            Text("Camera access is optional. It lets you scan a price tag or attach a product photo. Google ML Kit processes tag images and recognized text on the device. Google may receive SDK usage and performance metrics. Scans used to fill in item details are discarded after processing. Photos you attach stay with your saved records.")
            Text("Android backup is enabled. Depending on your device and backup settings, Android may back up or transfer app data, including records and photos.")
            Text("In-app Clear storage deletes spending records and purchase photos and resets app settings. It keeps your profile name and picture. Android’s system Clear storage removes the app’s local profile data as well.")
        }
        "Terms" -> InformationDialog("Terms of Use", onDismiss = { dialog = "" }) {
            Text("Testing draft · badyetlens · Craig Eminem Lamsen", style = MaterialTheme.typography.labelMedium)
            Text("badyetlens is a personal budgeting and recordkeeping tool. Balances are estimates based on what you record. Recording a purchase or payment source updates the app’s records without transferring money or connecting to your bank.")
            Text("Check scanned prices, item names, measurements, and totals before saving a purchase. Use your actual receipts and account statements to verify spending.")
        }
    }
}

@Composable
private fun InformationDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun ThemeSwatch(theme: String) {
    val colors = budgetThemeColors(theme)
    Box(Modifier.size(28.dp)
        .background(if (theme == "Dark") colors.background else colors.primary, CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
}
