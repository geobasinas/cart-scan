package com.geobasinas.cartscan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CartScreen(
    items: List<CartItem>,
    totalCents: Long,
    totalQuantity: Long,
    pendingScans: Int,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onEdit: (CartItem) -> Unit,
    onQuantity: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onSettings: () -> Unit,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cart Scan") },
                actions = {
                    TextButton(onClick = { confirmClear = true }, enabled = items.isNotEmpty()) { Text("Clear cart") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings") }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Cart total", style = MaterialTheme.typography.labelLarge)
                        Text(if (totalQuantity == 1L) "1 item" else "$totalQuantity items", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(formatEuros(totalCents), style = MaterialTheme.typography.headlineSmall)
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onScan,
                icon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                text = { Text("Scan Label") },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Shopping cart", style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = onManual) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Manual")
                }
            }
            if (pendingScans > 0) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        if (pendingScans == 1) "Processing 1 scan…" else "Processing $pendingScans scans…",
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (items.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 76.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Your cart is empty", style = MaterialTheme.typography.headlineSmall)
                        Text("Scan a shelf label or add an item manually to start your cart.", textAlign = TextAlign.Center)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        CartRow(item, { onEdit(item) }, { onQuantity(item.id, it) }, { onDelete(item.id) })
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear cart?") },
            text = {
                Text(if (pendingScans > 0) "Current items will be removed. Pending scans will still be added."
                else "All items and quantities will be removed.")
            },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Clear cart") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CartRow(item: CartItem, onEdit: () -> Unit, onQuantity: (Int) -> Unit, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Edit ${item.name}", onClick = onEdit),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    if (item.needsReview) {
                        Text("Tap to fix price", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    } else {
                        Text("${formatEuros(item.priceCents.toLong())} each", style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "Delete ${item.name}") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                QuantityStepper(item.quantity, item.name, onQuantity)
                if (!item.needsReview) {
                    Text(formatEuros(item.subtotal), modifier = Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun QuantityStepper(quantity: Int, itemName: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange(-1) }, enabled = quantity > 1) {
            Icon(Icons.Filled.Remove, "Decrease quantity for $itemName")
        }
        Text(quantity.toString(), Modifier.width(46.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        FilledTonalIconButton(onClick = { onChange(1) }, enabled = quantity < MAX_QUANTITY) {
            Icon(Icons.Filled.Add, "Increase quantity for $itemName")
        }
    }
}

@Composable
internal fun ItemEditor(
    title: String,
    editing: Boolean,
    initialName: String,
    initialPrice: Int?,
    initialQuantity: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int, Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var price by rememberSaveable { mutableStateOf(initialPrice?.let(::formatPriceInput).orEmpty()) }
    var quantity by rememberSaveable { mutableIntStateOf(initialQuantity) }
    val cents = parseCents(price)
    val valid = name.isNotBlank() && cents != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Item name") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                OutlinedTextField(
                    price,
                    { price = it },
                    label = { Text("Unit price (€)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = price.isNotBlank() && cents == null,
                    supportingText = if (price.isNotBlank() && cents == null) ({ Text("Enter a valid price, e.g. 1,99") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text("Quantity", style = MaterialTheme.typography.labelLarge)
                QuantityStepper(quantity, name.ifBlank { "item" }) { quantity += it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { cents?.let { onSave(name.trim(), it, quantity) } },
            ) { Text(if (editing) "Save changes" else "Add to Cart") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
