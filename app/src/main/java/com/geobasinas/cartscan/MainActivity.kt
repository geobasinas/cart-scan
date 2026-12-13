package com.geobasinas.cartscan

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val cart by viewModels<CartViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors) {
                CartScanApp(cart)
            }
        }
    }
}

private val lightColors = lightColorScheme(
    primary = Color(0xFF276747),
    primaryContainer = Color(0xFFC5EFD3),
    onPrimaryContainer = Color(0xFF0C3823),
    background = Color(0xFFF7FAF6),
    surface = Color(0xFFF7FAF6),
    surfaceContainer = Color(0xFFECF2EA),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFF9ED8B3),
    primaryContainer = Color(0xFF174F35),
    onPrimaryContainer = Color(0xFFC5EFD3),
)

internal class CartViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("cart_scan", Context.MODE_PRIVATE)
    private val repository = CartRepository(
        read = { preferences.getString("cart_items", null) },
        write = { preferences.edit().putString("cart_items", it).apply() },
    )
    var items by mutableStateOf(repository.items)
        private set
    var groqSettings by mutableStateOf(
        GroqSettings(
            enabled = preferences.getBoolean("groq_enabled", false),
            apiKey = preferences.getString("groq_key", "").orEmpty(),
            model = preferences.getString("groq_model", DEFAULT_GROQ_MODEL) ?: DEFAULT_GROQ_MODEL,
        ),
    )
        private set
    private val cleaner = GroqLabelCleaner()
    private val scans = ScanQueue<Bitmap>(
        scope = viewModelScope,
        recognize = {
            val reading = LabelOcr.recognize(application, it)
            withContext(Dispatchers.IO) { cleaner.clean(reading, groqSettings) }
        },
        dispose = Bitmap::recycle,
        onResult = { repository.addScan(it).also { items = repository.items } },
    )
    val scanStatus = scans.status

    fun enqueueScan(bitmap: Bitmap): Boolean = scans.enqueue(bitmap)

    fun saveGroqSettings(settings: GroqSettings) {
        preferences.edit()
            .putBoolean("groq_enabled", settings.enabled)
            .putString("groq_key", settings.apiKey)
            .putString("groq_model", settings.model)
            .apply()
        groqSettings = settings
    }

    val totalCents: Long get() = repository.totalCents
    val totalQuantity: Long get() = repository.totalQuantity

    fun add(name: String, cents: Int, quantity: Int) = change { add(name, cents, quantity) }
    fun update(id: String, name: String, cents: Int, quantity: Int) = change { update(id, name, cents, quantity) }
    fun changeQuantity(id: String, delta: Int) = change { changeQuantity(id, delta) }
    fun delete(id: String) = change { delete(id) }
    fun clear() = change { clear() }

    private inline fun change(operation: CartRepository.() -> Unit) {
        repository.operation()
        items = repository.items
    }
}

@Composable
private fun CartScanApp(cart: CartViewModel) {
    var scanner by rememberSaveable { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val scans by cart.scanStatus.collectAsStateWithLifecycle()

    BackHandler(scanner) { scanner = false }
    if (scanner) {
        ScannerScreen(
            onBack = { scanner = false },
            onCapture = cart::enqueueScan,
            scans = scans,
            totalQuantity = cart.totalQuantity,
        )
    } else {
        CartScreen(
            items = cart.items,
            totalCents = cart.totalCents,
            totalQuantity = cart.totalQuantity,
            pendingScans = scans.pending,
            onScan = { scanner = true },
            onManual = { editor = "manual" },
            onEdit = { editId = it.id; editor = "edit" },
            onQuantity = cart::changeQuantity,
            onDelete = cart::delete,
            onClear = cart::clear,
            onSettings = { showSettings = true },
        )
    }

    if (showSettings) {
        GroqSettingsDialog(
            settings = cart.groqSettings,
            onDismiss = { showSettings = false },
            onSave = { cart.saveGroqSettings(it); showSettings = false },
        )
    }

    val mode = editor
    if (mode != null) {
        val item = cart.items.firstOrNull { it.id == editId }.takeIf { mode == "edit" }
        ItemEditor(
            title = if (mode == "edit") "Edit item" else "Add item manually",
            editing = mode == "edit",
            initialName = item?.name.orEmpty(),
            initialPrice = item?.takeUnless { it.needsReview }?.priceCents,
            initialQuantity = item?.quantity ?: 1,
            onDismiss = { editor = null; editId = null },
            onSave = { name, price, quantity ->
                if (item == null) cart.add(name, price, quantity) else cart.update(item.id, name, price, quantity)
                editor = null
                editId = null
                scanner = false
            },
        )
    }
}
