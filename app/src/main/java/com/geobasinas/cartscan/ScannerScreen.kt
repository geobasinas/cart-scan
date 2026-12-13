package com.geobasinas.cartscan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.util.Rational
import android.view.Surface as AndroidSurface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay

@Composable
internal fun ScannerScreen(
    onBack: () -> Unit,
    onCapture: (Bitmap) -> Boolean,
    scans: ScanStatus,
    totalQuantity: Long,
) {
    val context = LocalContext.current
    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasPermission()) }
    var requested by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasPermission() }
    LaunchedEffect(granted) {
        if (!granted && !requested) {
            requested = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    if (granted) {
        CameraPreview(onBack, onCapture, scans, totalQuantity)
    } else {
        Scaffold(topBar = { ScannerToolbar(onBack) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text("Allow camera access to scan labels.", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }) { Text("Open app settings") }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ScannerToolbar(onBack: () -> Unit, camera: Camera? = null, torch: Boolean = false, toggle: () -> Unit = {}) {
    TopAppBar(
        title = { Text("Scan label") },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to cart") }
        },
        actions = {
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                IconButton(onClick = toggle) {
                    Icon(if (torch) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn, if (torch) "Turn flashlight off" else "Turn flashlight on")
                }
            }
        },
    )
}

@Composable
private fun CameraPreview(
    onBack: () -> Unit,
    onCapture: (Bitmap) -> Boolean,
    scans: ScanStatus,
    totalQuantity: Long,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val worker = remember { Dispatchers.Default.asExecutor() }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var torch by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var leaveAfterCapture by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enqueue by rememberUpdatedState(onCapture)
    val goBack by rememberUpdatedState(onBack)
    val requestBack = { if (capturing) leaveAfterCapture = true else goBack() }
    BackHandler(onBack = requestBack)
    var shots by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    var showLastAdded by remember { mutableStateOf(false) }
    var seen by remember { mutableIntStateOf(scans.added) }
    LaunchedEffect(shots) {
        if (shots > 0) {
            flash = true
            delay(120)
            flash = false
        }
    }
    LaunchedEffect(scans.added) {
        if (scans.added != seen) {
            seen = scans.added
            showLastAdded = true
            delay(2600)
            showLastAdded = false
        }
    }

    DisposableEffect(lifecycle, previewView, size) {
        var disposed = false
        var unbind: (() -> Unit)? = null
        if (size.width > 0 && size.height > 0) {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                if (!disposed) {
                    try {
                        val provider = providerFuture.get()
                        val rotation = previewView.display?.rotation ?: AndroidSurface.ROTATION_0
                        val preview = Preview.Builder().setTargetRotation(rotation).build()
                        val imageCapture = ImageCapture.Builder().setTargetRotation(rotation).build()
                        val viewport = ViewPort.Builder(Rational(size.width, size.height), rotation)
                            .setScaleType(ViewPort.FILL_CENTER).build()
                        val group = UseCaseGroup.Builder().setViewPort(viewport)
                            .addUseCase(preview).addUseCase(imageCapture).build()
                        preview.setSurfaceProvider(previewView.surfaceProvider)
                        camera = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, group)
                        unbind = { provider.unbind(preview, imageCapture) }
                        capture = imageCapture
                        torch = false
                        error = null
                    } catch (_: Exception) {
                        error = "Camera unavailable. Go back to add the item manually."
                    }
                }
            }, mainExecutor)
        }
        onDispose {
            disposed = true
            unbind?.invoke()
            capture = null
            camera = null
        }
    }

    Scaffold(topBar = {
        ScannerToolbar(requestBack, camera, torch) {
            camera?.cameraControl?.enableTorch(!torch)
            torch = !torch
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).background(Color.Black).onSizeChanged { size = it }) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            Viewfinder(Modifier.fillMaxSize())
            if (flash) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.25f)))
            Text(
                "Fit the item name and price inside the frame",
                Modifier.align(Alignment.TopCenter).padding(16.dp).background(Color.Black.copy(alpha = 0.65f)).padding(8.dp),
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let { Text(it, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.background(Color.Black).padding(8.dp)) }
                scans.lastAdded?.takeIf { showLastAdded }?.let { item ->
                    val detail = if (item.needsReview) "needs review" else formatEuros(item.priceCents.toLong())
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Text(
                            "Added: ${item.name} · $detail",
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (scans.pending > 0 || scans.added > 0) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                        val status = if (scans.pending > 0) "${scans.pending} scanning… · ${scans.added} added" else "${scans.added} added"
                        Text(status, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (!scans.canEnqueue) {
                    Text("Scan queue full. Wait for a scan to finish.", color = Color.White, textAlign = TextAlign.Center)
                }
                Button(
                    enabled = !capturing && capture != null && scans.canEnqueue,
                    onClick = {
                        val imageCapture = capture ?: return@Button
                        capturing = true
                        error = null
                        imageCapture.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bitmap = try {
                                    image.scanBitmap()
                                } catch (_: Exception) {
                                    null
                                } finally {
                                    image.close()
                                }
                                mainExecutor.execute {
                                    capturing = false
                                    when {
                                        bitmap == null -> error = "Could not open the photo. Try again."
                                        !enqueue(bitmap) -> error = "Could not queue the photo. Try again."
                                        else -> shots++
                                    }
                                    if (leaveAfterCapture) goBack()
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                mainExecutor.execute {
                                    capturing = false
                                    error = "Could not capture the photo. Try again."
                                    if (leaveAfterCapture) goBack()
                                }
                            }
                        })
                    },
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    Text(" Capture label")
                }
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                    TextButton(onClick = requestBack) { Text("View Cart ($totalQuantity)") }
                }
            }
        }
    }
}

@Composable
private fun Viewfinder(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val width = size.width * TARGET_WIDTH
        val height = size.height * TARGET_HEIGHT
        val left = (size.width - width) / 2
        val top = (size.height - height) / 2
        val dim = Color.Black.copy(alpha = 0.55f)
        drawRect(dim, size = Size(size.width, top))
        drawRect(dim, Offset(0f, top + height), Size(size.width, top))
        drawRect(dim, Offset(0f, top), Size(left, height))
        drawRect(dim, Offset(left + width, top), Size(left, height))
        drawRect(Color.White, Offset(left, top), Size(width, height), style = Stroke(2.dp.toPx()))
    }
}
