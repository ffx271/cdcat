package io.github.ffx271.cdcat.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.ItemStore
import io.github.ffx271.cdcat.logic.Barcodes
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

private enum class ScanMode { READY, SCANNING, CAPTURED }

/**
 * One CD at a time: tap "Scan barcode", hold the CD up until it beeps, then "Next CD".
 * "Finish" returns to the main menu at any point.
 */
@Composable
fun ScanScreen(app: CdcatApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val settings by app.settings.state.collectAsState()

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }

    var mode by remember { mutableStateOf(ScanMode.READY) }
    var resultTitle by remember { mutableStateOf("") }
    var resultDetail by remember { mutableStateOf("") }
    var resultIsNew by remember { mutableStateOf(true) }
    var added by remember { mutableIntStateOf(0) }
    var lastCaptured by remember { mutableStateOf<String?>(null) }
    var showManual by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    val feedback = remember(view) { ScanFeedback(view) }
    DisposableEffect(feedback) {
        onDispose {
            feedback.release()
            // Start identifying everything that was just scanned.
            app.processNow()
        }
    }

    fun capture(code: String) {
        // Beep and vibrate immediately, so it's clear the barcode was read.
        feedback.barcodeRead(beep = settings.beepOnScan)
        lastCaptured = code
        mode = ScanMode.CAPTURED
        resultTitle = "Barcode ${Barcodes.display(code)}"
        resultDetail = "Saving…"
        scope.launch {
            when (val r = app.store.add(code)) {
                is ItemStore.AddResult.Added -> {
                    added++
                    resultIsNew = true
                    resultDetail = "Added. It will be identified in the background."
                    app.processNow()
                }
                is ItemStore.AddResult.Duplicate -> {
                    resultIsNew = false
                    feedback.duplicate(beep = settings.beepOnScan)
                    val title = r.item.release?.title
                    resultDetail = "Already scanned" + (if (title != null) ": $title" else "") + " (${r.item.status.label}). Skipped."
                }
            }
        }
    }

    fun onCameraCode(raw: String) {
        if (mode != ScanMode.SCANNING) return
        val code = Barcodes.canonical(raw) ?: return
        // After "Next CD" the previous case is often still in view; wait for a different barcode.
        if (code == lastCaptured) return
        capture(code)
    }

    ScreenScaffold(
        title = "Scan CDs",
        onBack = onBack,
        closeIcon = true,
        actions = {
            IconButton(onClick = { showManual = !showManual }) { SymbolIcon(R.drawable.ic_keyboard, "Type a barcode") }
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (hasPermission) {
                    CameraBarcodeView(onCode = { onCameraCode(it) })
                    Viewfinder(active = mode == ScanMode.SCANNING)
                    if (mode == ScanMode.SCANNING) {
                        AssistChip(
                            onClick = {},
                            label = { Text("Looking for a barcode\u2026") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        )
                    }
                } else {
                    EmptyState(
                        icon = R.drawable.ic_barcode_scanner,
                        title = "Camera access needed",
                        body = "cdcat uses the camera only to read CD barcodes.",
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                    ) { Text("Allow camera") }
                }
            }

            // Bottom panel: result, primary action, secondary actions.
            // Deep green card with the result and a gold main button, like the Italian Cards example cards.
            val green = MaterialTheme.colorScheme.primaryContainer
            val onGreen = MaterialTheme.colorScheme.onPrimaryContainer
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = green,
                contentColor = onGreen,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (mode != ScanMode.CAPTURED) {
                        Text(
                            if (mode == ScanMode.SCANNING) "Hold the barcode steady in the frame" else "Line up a CD's barcode",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text("$added new this session", style = MaterialTheme.typography.bodyMedium, color = onGreen.copy(alpha = 0.85f))
                    }
                    if (mode == ScanMode.CAPTURED) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SymbolIcon(
                                if (resultIsNew) R.drawable.ic_check_circle else R.drawable.ic_error,
                                null,
                                Modifier.size(32.dp),
                                tint = if (resultIsNew) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.errorContainer,
                            )
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(resultTitle, style = MaterialTheme.typography.titleLarge)
                                Text(resultDetail, style = MaterialTheme.typography.bodyLarge, color = onGreen.copy(alpha = 0.85f))
                            }
                        }
                    }

                    if (showManual && mode != ScanMode.SCANNING) {
                        val submit = {
                            val code = Barcodes.canonical(manual)
                            if (code == null) {
                                manualError = "Not a valid UPC/EAN barcode"
                            } else {
                                manual = ""
                                showManual = false
                                capture(code)
                            }
                        }
                        OutlinedTextField(
                            value = manual,
                            onValueChange = { manual = it.filter { c -> c.isDigit() }.take(13); manualError = null },
                            label = { Text("Barcode digits") },
                            isError = manualError != null,
                            supportingText = if (manualError != null) { { Text(manualError.orEmpty()) } } else null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            trailingIcon = { TextButton(onClick = { submit() }) { Text("Add") } },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = onGreen, unfocusedTextColor = onGreen,
                                focusedBorderColor = MaterialTheme.colorScheme.tertiary, unfocusedBorderColor = onGreen.copy(alpha = 0.6f),
                                focusedLabelColor = MaterialTheme.colorScheme.tertiary, unfocusedLabelColor = onGreen.copy(alpha = 0.85f),
                                cursorColor = MaterialTheme.colorScheme.tertiary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    val primary = Modifier.fillMaxWidth()
                    when (mode) {
                        ScanMode.READY -> GoldButton(
                            "Scan barcode", { mode = ScanMode.SCANNING }, primary,
                            enabled = hasPermission, icon = R.drawable.ic_barcode_scanner,
                        )
                        ScanMode.SCANNING -> OutlinedButton(
                            onClick = { mode = ScanMode.READY },
                            border = BorderStroke(1.dp, onGreen.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = onGreen),
                            modifier = primary.heightIn(min = 56.dp),
                        ) { Text("Cancel this scan", style = MaterialTheme.typography.titleMedium) }
                        ScanMode.CAPTURED -> GoldButton("Next CD", { mode = ScanMode.SCANNING }, primary, icon = R.drawable.ic_barcode_scanner)
                    }
                    TextButton(
                        onClick = onBack,
                        colors = ButtonDefaults.textButtonColors(contentColor = onGreen),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Finish – back to menu", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** Target frame over the camera preview; brighter while actively scanning. */
@Composable
private fun Viewfinder(active: Boolean) {
    val color = if (active) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.7f)
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * 0.8f
        val h = w * 0.45f
        val topLeft = Offset((size.width - w) / 2, (size.height - h) / 2)
        drawRoundRect(color = Color.Black.copy(alpha = 0.15f), topLeft = topLeft, size = Size(w, h), cornerRadius = CornerRadius(16.dp.toPx()))
        drawRoundRect(
            color = color,
            topLeft = topLeft,
            size = Size(w, h),
            cornerRadius = CornerRadius(16.dp.toPx()),
            style = Stroke(width = (if (active) 4 else 2).dp.toPx()),
        )
    }
}

@Composable
private fun CameraBarcodeView(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_UPC_A)
                .build(),
        )
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
            scanner.close()
            executor.shutdown()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy -> analyze(proxy, scanner) { currentOnCode(it) } }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}

@OptIn(ExperimentalGetImage::class)
private fun analyze(proxy: ImageProxy, scanner: BarcodeScanner, onCode: (String) -> Unit) {
    val media = proxy.image
    if (media == null) {
        proxy.close()
        return
    }
    val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
    scanner.process(input)
        .addOnSuccessListener { codes ->
            // Success listeners run on the main thread.
            codes.firstNotNullOfOrNull { it.rawValue }?.let(onCode)
        }
        .addOnCompleteListener { proxy.close() }
}
