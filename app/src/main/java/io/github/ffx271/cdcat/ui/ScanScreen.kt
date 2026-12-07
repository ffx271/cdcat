package io.github.ffx271.cdcat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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

    val tones = remember { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }
    DisposableEffect(Unit) {
        onDispose {
            tones.release()
            // Start identifying everything that was just scanned.
            app.processNow()
        }
    }

    fun capture(code: String) {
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
                    tones.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                    view.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
                    )
                    app.processNow()
                }
                is ItemStore.AddResult.Duplicate -> {
                    resultIsNew = false
                    val title = r.item.release?.title
                    resultDetail = "Already scanned" + (if (title != null) ": $title" else "") + " (${r.item.status.label}). Skipped."
                    tones.startTone(ToneGenerator.TONE_PROP_NACK, 200)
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

    ScreenScaffold(title = "Scan CDs", onBack = onBack) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (hasPermission) {
                    CameraBarcodeView(onCode = { onCameraCode(it) })
                    if (mode == ScanMode.SCANNING) {
                        Text(
                            "Looking for a barcode…",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("cdcat needs the camera to read barcodes.")
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Allow camera")
                        }
                    }
                }
            }

            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (mode) {
                    ScanMode.READY -> Text(
                        if (added == 0) "Hold a CD's barcode up to the camera, then tap Scan." else "Ready for the next CD.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    ScanMode.SCANNING -> Text("Hold the barcode steady in view.", style = MaterialTheme.typography.bodyLarge)
                    ScanMode.CAPTURED -> Column {
                        Text(
                            resultTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (resultIsNew) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(resultDetail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("$added new this session", style = MaterialTheme.typography.bodySmall)

                val bigButton = Modifier.fillMaxWidth().height(64.dp)
                when (mode) {
                    ScanMode.READY -> Button(
                        onClick = { mode = ScanMode.SCANNING },
                        enabled = hasPermission,
                        modifier = bigButton,
                    ) { Text("Scan barcode", style = MaterialTheme.typography.titleMedium) }
                    ScanMode.SCANNING -> OutlinedButton(
                        onClick = { mode = ScanMode.READY },
                        modifier = bigButton,
                    ) { Text("Cancel this scan", style = MaterialTheme.typography.titleMedium) }
                    ScanMode.CAPTURED -> Button(
                        onClick = { mode = ScanMode.SCANNING },
                        modifier = bigButton,
                    ) { Text("Next CD", style = MaterialTheme.typography.titleMedium) }
                }

                if (showManual && mode != ScanMode.SCANNING) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = manual,
                            onValueChange = { manual = it.filter { c -> c.isDigit() }.take(13); manualError = null },
                            label = { Text("Barcode digits") },
                            isError = manualError != null,
                            supportingText = if (manualError != null) { { Text(manualError.orEmpty()) } } else null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            val code = Barcodes.canonical(manual)
                            if (code == null) {
                                manualError = "Not a valid UPC/EAN barcode"
                            } else {
                                manual = ""
                                capture(code)
                            }
                        }) { Text("Add") }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!showManual && mode != ScanMode.SCANNING) {
                        TextButton(onClick = { showManual = true }) { Text("Type a barcode") }
                    }
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Finish – back to menu") }
                }
            }
        }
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
