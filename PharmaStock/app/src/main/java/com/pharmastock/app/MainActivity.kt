package com.pharmastock.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class VM(app: Application) : AndroidViewModel(app) {
    val repo = Repo(AppDb.get(app).dao())
    val items = repo.items.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val message = MutableStateFlow<String?>(null)
    fun run(msg: String? = null, block: suspend () -> Unit) = viewModelScope.launch { block(); msg?.let { message.value = it } }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { App() } }
    }
}

private enum class Filter { ALL, SOON, EXPIRED }
private data class Draft(val name: String = "", val company: String = "", val expiry: String = "", val qty: String = "1")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun App(vm: VM = viewModel()) {
    val ctx = LocalContext.current
    val items by vm.items.collectAsState()
    val snack = remember { SnackbarHostState() }
    val msg by vm.message.collectAsState()
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message.value = null } }

    var scanning by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf<Pair<Item?, Draft>?>(null) }   // null item = new
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.ALL) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var splitting by remember { mutableStateOf<Item?>(null) }
    var confirmDelete by remember { mutableStateOf<List<Long>?>(null) }
    var menu by remember { mutableStateOf(false) }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scanning = true else vm.message.value = "Camera permission is needed to scan. You can still add items manually."
    }
    fun startScan() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanning = true
        else perm.launch(Manifest.permission.CAMERA)
    }

    if (scanning) {
        ScanScreen(
            onUse = { n, c, e -> scanning = false; form = null to Draft(n, c, e) },
            onClose = { scanning = false })
        return
    }

    val today = LocalDate.now()
    fun days(i: Item) = ChronoUnit.DAYS.between(today, LocalDate.parse(i.expiry))
    val shown = items.filter {
        (query.isBlank() || it.name.contains(query, true) || it.company.contains(query, true)) &&
        when (filter) { Filter.ALL -> true; Filter.SOON -> days(it) in 0..90; Filter.EXPIRED -> days(it) < 0 }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Text(if (selected.isEmpty()) "PharmaStock" else "${selected.size} selected") },
                actions = {
                    if (selected.isNotEmpty()) {
                        if (selected.size >= 2) IconButton(onClick = {
                            val ids = selected.toList(); selected = emptySet()
                            vm.run("Batches combined") { vm.repo.merge(ids) }
                        }) { Icon(Icons.Default.MergeType, "Merge") }
                        IconButton(onClick = { confirmDelete = selected.toList() }) { Icon(Icons.Default.Delete, "Delete") }
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Clear") }
                    } else {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.IosShare, "Export") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Export Excel") }, onClick = {
                                menu = false
                                vm.run { Exporter.share(ctx, Exporter.xlsx(ctx, vm.repo.snapshot()),
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
                            })
                            DropdownMenuItem(text = { Text("Export PDF") }, onClick = {
                                menu = false
                                vm.run { Exporter.share(ctx, Exporter.pdf(ctx, vm.repo.snapshot()), "application/pdf") }
                            })
                        }
                    }
                })
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = { form = null to Draft() }) { Icon(Icons.Default.Add, "Add manually") }
                ExtendedFloatingActionButton(onClick = { startScan() }, icon = { Icon(Icons.Default.CameraAlt, null) }, text = { Text("Scan") })
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                placeholder = { Text("Search drug or company") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) })
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter.values().forEach { f ->
                    FilterChip(filter == f, { filter = f }, label = { Text(when (f) { Filter.ALL -> "All"; Filter.SOON -> "Expiring ≤90d"; Filter.EXPIRED -> "Expired" }) })
                }
            }
            if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("No items. Tap Scan to add one.") }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 160.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { it ->
                    val d = days(it)
                    val color = when { d < 0 -> Color(0xFFD32F2F); d <= 90 -> Color(0xFFF57C00); else -> MaterialTheme.colorScheme.onSurface }
                    val sel = it.id in selected
                    Card(
                        Modifier.fillMaxWidth().combinedClickable(
                            onClick = { if (selected.isNotEmpty()) selected = if (sel) selected - it.id else selected + it.id
                                        else form = it to Draft(it.name, it.company, it.expiry, it.quantity.toString()) },
                            onLongClick = { selected = if (sel) selected - it.id else selected + it.id }),
                        colors = CardDefaults.cardColors(containerColor = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(it.name, style = MaterialTheme.typography.titleMedium)
                                Text(it.company.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall)
                                Text("Exp ${it.expiry}" + if (d < 0) " (expired)" else "", color = color)
                            }
                            IconButton(onClick = { vm.run { vm.repo.adjust(it, -1) } }) { Icon(Icons.Default.Remove, "-1") }
                            Text("${it.quantity}", style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = { vm.run { vm.repo.adjust(it, +1) } }) { Icon(Icons.Default.Add, "+1") }
                            IconButton(onClick = { splitting = it }) { Icon(Icons.Default.CallSplit, "Separate") }
                        }
                    }
                }
            }
        }
    }

    form?.let { (old, d) ->
        ItemDialog(old, d, onDismiss = { form = null }) { n, c, e, q ->
            form = null
            vm.run(if (old == null) "Added $q × $n" else "Saved $n") {
                if (old == null) vm.repo.add(n, c, e, q) else vm.repo.edit(old, n, c, e, q)
            }
        }
    }
    splitting?.let { it ->
        SplitDialog(it, onDismiss = { splitting = null }) { q, c, e ->
            splitting = null; vm.run("Separated $q units") { vm.repo.split(it, q, c, e) }
        }
    }
    confirmDelete?.let { ids ->
        AlertDialog(onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${ids.size} batch(es)?") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; selected = emptySet(); vm.run("Deleted") { vm.repo.delete(ids) } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

private fun validDate(s: String) = runCatching { LocalDate.parse(s) }.isSuccess

@Composable
private fun ItemDialog(old: Item?, d: Draft, onDismiss: () -> Unit, onSave: (String, String, String, Int) -> Unit) {
    var name by remember { mutableStateOf(d.name) }
    var company by remember { mutableStateOf(d.company) }
    var expiry by remember { mutableStateOf(d.expiry) }
    var qty by remember { mutableStateOf(d.qty) }
    val ok = name.isNotBlank() && validDate(expiry) && (qty.toIntOrNull() ?: 0) > 0
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (old == null) "Add item" else "Edit item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Active ingredient") }, singleLine = true)
                OutlinedTextField(company, { company = it }, label = { Text("Company") }, singleLine = true)
                OutlinedTextField(expiry, { expiry = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true,
                    isError = expiry.isNotBlank() && !validDate(expiry))
                OutlinedTextField(qty, { qty = it.filter(Char::isDigit) }, label = { Text("Quantity") }, singleLine = true)
                if (old == null) Text("Same drug + company + expiry adds to the existing batch.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(name, company, expiry, qty.toInt()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun SplitDialog(item: Item, onDismiss: () -> Unit, onSplit: (Int, String, String) -> Unit) {
    var qty by remember { mutableStateOf("1") }
    var company by remember { mutableStateOf(item.company) }
    var expiry by remember { mutableStateOf(item.expiry) }
    val q = qty.toIntOrNull() ?: 0
    val same = norm(company) == item.companyKey && expiry == item.expiry
    val ok = q in 1..item.quantity && validDate(expiry) && !same
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Separate ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Move units to a new batch (max ${item.quantity}). Change the company or expiry.")
                OutlinedTextField(qty, { qty = it.filter(Char::isDigit) }, label = { Text("Units to move") }, singleLine = true)
                OutlinedTextField(company, { company = it }, label = { Text("New company") }, singleLine = true)
                OutlinedTextField(expiry, { expiry = it }, label = { Text("New expiry (YYYY-MM-DD)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSplit(q, company, expiry) }) { Text("Separate") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
