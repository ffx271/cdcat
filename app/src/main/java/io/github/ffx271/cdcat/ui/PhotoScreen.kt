package io.github.ffx271.cdcat.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import kotlinx.coroutines.launch
import java.io.File

private enum class PhotoStep { FRONT, BACK, DONE }

/**
 * Photograph records that have no barcode: front cover, then back cover, then on to the next record.
 * The photos are read (OCR) in the background and deleted once the record has been handled.
 */
@Composable
fun PhotoScreen(app: CdcatApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val settings by app.settings.state.collectAsState()

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }

    var step by remember { mutableStateOf(PhotoStep.FRONT) }
    var itemId by remember { mutableStateOf(app.photos.newItemId()) }
    var front by remember { mutableStateOf<File?>(null) }
    var back by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var added by remember { mutableIntStateOf(0) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            // Enough detail for small print such as catalogue numbers, without huge files.
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(Size(2048, 1536), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                    )
                    .build(),
            )
            .build()
    }
    val feedback = remember(view) { ScanFeedback(view) }

    // Leaving mid-record: discard its unsaved photos.
    DisposableEffect(feedback) {
        onDispose {
            feedback.release()
            if (step != PhotoStep.DONE) app.photos.delete(listOfNotNull(front, back).map { it.absolutePath })
            app.processNow()
        }
    }

    fun saveRecord() = scope.launch {
        val photos = listOfNotNull(front, back).map { it.absolutePath }
        app.store.addPhotoItem(itemId, photos)
        added++
        step = PhotoStep.DONE
        app.processNow()
    }

    fun take() {
        if (busy) return
        busy = true
        error = null
        val file = app.photos.newPhotoFile(itemId, if (step == PhotoStep.FRONT) "front" else "back")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    busy = false
                    feedback.barcodeRead(beep = settings.beepOnScan)
                    if (step == PhotoStep.FRONT) {
                        front = file
                        step = PhotoStep.BACK
                    } else {
                        back = file
                        saveRecord()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    busy = false
                    file.delete()
                    error = "Couldn't take the photo: ${exception.message}"
                }
            },
        )
    }

    fun nextRecord() {
        itemId = app.photos.newItemId()
        front = null
        back = null
        step = PhotoStep.FRONT
    }

    ScreenScaffold(title = "Photograph records", onBack = onBack, closeIcon = true) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (hasPermission) {
                    CameraPhotoView(imageCapture)
                    Row(
                        Modifier.align(Alignment.TopStart).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        front?.let { Thumb(it, "Front") }
                        back?.let { Thumb(it, "Back") }
                    }
                } else {
                    EmptyState(
                        icon = R.drawable.ic_album,
                        title = "Camera access needed",
                        body = "cdcat uses the camera to photograph record sleeves.",
                    )
                    androidx.compose.material3.Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                    ) { Text("Allow camera") }
                }
            }

            val green = MaterialTheme.colorScheme.primaryContainer
            val onGreen = MaterialTheme.colorScheme.onPrimaryContainer
            val soft = onGreen.copy(alpha = 0.85f)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = green,
                contentColor = onGreen,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (step) {
                        PhotoStep.FRONT -> {
                            Text("Front cover", style = MaterialTheme.typography.titleLarge)
                            Text("Fill the frame with the sleeve, in good light.", style = MaterialTheme.typography.bodyMedium, color = soft)
                        }
                        PhotoStep.BACK -> {
                            Text("Back cover", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Make sure the catalogue number and label are sharp; they're the best clues.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = soft,
                            )
                        }
                        PhotoStep.DONE -> {
                            Text("Record added", style = MaterialTheme.typography.titleLarge)
                            Text("It will be identified in the background.", style = MaterialTheme.typography.bodyMedium, color = soft)
                        }
                    }
                    Text("$added added this session", style = MaterialTheme.typography.bodySmall, color = soft)
                    error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary) }

                    val wide = Modifier.fillMaxWidth()
                    when (step) {
                        PhotoStep.FRONT -> GoldButton("Take front photo", { take() }, wide, enabled = hasPermission && !busy, icon = R.drawable.ic_album)
                        PhotoStep.BACK -> {
                            GoldButton("Take back photo", { take() }, wide, enabled = !busy, icon = R.drawable.ic_album)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        front?.delete()
                                        front = null
                                        step = PhotoStep.FRONT
                                    },
                                    border = BorderStroke(1.dp, onGreen.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = onGreen),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Retake front") }
                                OutlinedButton(
                                    onClick = { saveRecord() },
                                    border = BorderStroke(1.dp, onGreen.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = onGreen),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("No back photo") }
                            }
                        }
                        PhotoStep.DONE -> GoldButton("Next record", { nextRecord() }, wide, icon = R.drawable.ic_album)
                    }
                    TextButton(
                        onClick = onBack,
                        colors = ButtonDefaults.textButtonColors(contentColor = onGreen),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Finish \u2013 back to menu", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

@Composable
private fun Thumb(file: File, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = file,
            contentDescription = "$label photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
        )
        Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
private fun CameraPhotoView(imageCapture: ImageCapture) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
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
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}
