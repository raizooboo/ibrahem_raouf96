package com.pharmastock.app

import android.annotation.SuppressLint
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/** Live camera preview with continuous on-device OCR (~3 frames/sec). */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun ScannerView(modifier: Modifier = Modifier, onResult: (ScanResult) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val latest by rememberUpdatedState(onResult)
    DisposableEffect(Unit) { onDispose { recognizer.close(); executor.shutdown() } }

    AndroidView(modifier = modifier, factory = { c ->
        val view = PreviewView(c)
        val future = ProcessCameraProvider.getInstance(c)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            var last = 0L
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { proxy ->
                val now = System.currentTimeMillis()
                val media = proxy.image
                if (media == null || now - last < 300) { proxy.close(); return@setAnalyzer }
                last = now
                recognizer.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                    .addOnSuccessListener { t ->
                        val lines = t.textBlocks.flatMap { it.lines }
                            .map { OcrLine(it.text, it.boundingBox?.height() ?: 0) }
                        if (lines.isNotEmpty()) latest(OcrParser.parse(lines))
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            provider.unbindAll()
            provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(c))
        view
    })
}

@Composable
fun ScanScreen(onUse: (name: String, company: String, expiry: String) -> Unit, onClose: () -> Unit) {
    var res by remember { mutableStateOf<ScanResult?>(null) }
    var pickedName by remember { mutableStateOf<String?>(null) }
    var pickedCompany by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        ScannerView(Modifier.fillMaxSize()) { r ->
            val old = res   // keep earlier good values if a frame loses them
            res = ScanResult(
                r.nameCandidates.ifEmpty { old?.nameCandidates ?: emptyList() },
                r.companyCandidates.ifEmpty { old?.companyCandidates ?: emptyList() },
                r.expiry ?: old?.expiry,
            )
        }
        Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val r = res
                if (r == null) {
                    Text("Point the camera at the box: active ingredient and EXP date.")
                    TextButton(onClick = onClose) { Text("Cancel") }
                } else {
                    val name = pickedName ?: r.nameCandidates.firstOrNull() ?: ""
                    val company = pickedCompany ?: r.companyCandidates.firstOrNull() ?: ""
                    Text("Drug: ${name.ifBlank { "—" }}", style = MaterialTheme.typography.titleMedium)
                    if (r.nameCandidates.size > 1) ChipRow(r.nameCandidates, name) { pickedName = it }
                    Text("Company: ${company.ifBlank { "—" }}")
                    if (r.companyCandidates.size > 1) ChipRow(r.companyCandidates, company) { pickedCompany = it }
                    Text("Expiry: ${r.expiry ?: "—"}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onUse(name, company, r.expiry?.toString() ?: "") }) { Text("Use") }
                        OutlinedButton(onClick = { res = null; pickedName = null; pickedCompany = null }) { Text("Rescan") }
                        TextButton(onClick = onClose) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChipRow(options: List<String>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(o, maxLines = 1) }) }
    }
}
