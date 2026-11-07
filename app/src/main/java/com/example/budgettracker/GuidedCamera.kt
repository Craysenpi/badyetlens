package com.example.budgettracker

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Observer
import java.io.File

@Composable
internal fun GuidedCamera(
    onDismiss: () -> Unit,
    onCaptured: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    var permission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var capturing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val latestCapture by rememberUpdatedState(onCaptured)
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
    }
    LaunchedEffect(Unit) {
        if (!permission) permissionRequest.launch(Manifest.permission.CAMERA)
    }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val controller = remember(context) { LifecycleCameraController(context) }
    var bound by remember { mutableStateOf(false) }
    var previewState by remember { mutableStateOf(PreviewView.StreamState.IDLE) }
    DisposableEffect(previewView, lifecycleOwner) {
        val observer = Observer<PreviewView.StreamState> { previewState = it }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose { previewView.previewStreamState.removeObserver(observer) }
    }
    val ready = bound && previewState == PreviewView.StreamState.STREAMING
    val active = remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { active.value = false } }
    if (permission) {
        DisposableEffect(lifecycleOwner, previewView, controller) {
            try {
                controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                previewView.controller = controller
                controller.bindToLifecycle(lifecycleOwner)
                bound = true
            } catch (_: Exception) {
                error = "Unable to open the rear camera. You can return to the form and enter the price manually."
            }
            onDispose {
                controller.unbind()
                previewView.controller = null
                bound = false
            }
        }
    }

    fun takePicture() {
        if (!ready || capturing) return
        val directory = File(context.filesDir, "item_photos")
        val file = try {
            check(directory.isDirectory || directory.mkdirs())
            File.createTempFile("capture_", ".jpg", directory)
        } catch (_: Exception) {
            error = "Unable to save a photo. Check your available storage."
            return
        }
        capturing = true
        error = ""
        try {
            controller.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        if (active.value && file.length() > 0) latestCapture(file.absolutePath)
                        else {
                            file.delete()
                            if (active.value) {
                                capturing = false
                                error = "The photo was empty. Try again."
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        file.delete()
                        if (active.value) {
                            capturing = false
                            error = "Unable to take a photo. Try again."
                        }
                    }
                })
        } catch (_: Exception) {
            file.delete()
            capturing = false
            error = "Unable to take a photo. Try again."
        }
    }


    Dialog(
        onDismissRequest = { if (!capturing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (permission) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                if (ready) CaptureGuide()
            }
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(enabled = !capturing, onClick = onDismiss) { Text("Close") }
                }
                Text("Scan the Price Tag or the item", color = Color.White,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
                Text(
                    "Align the price tag or item within the frame. Keep any printed price clear and legible.",
                    color = Color.White, style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                if (!permission) {
                    Text("Allow camera access to scan tags or take a product photo.", color = Color.White,
                        textAlign = TextAlign.Center)
                    Button(onClick = { permissionRequest.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                } else {
                    Surface(color = Color.Black.copy(alpha = .56f), shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                CoachingTip(R.drawable.ic_glare, "Avoid Glare", Color(0xFFFFCA76))
                                CoachingTip(R.drawable.ic_lighting, "Good Lighting", Color.White)
                            }
                            Text("Position Price tag or Item", color = Color.White,
                                style = MaterialTheme.typography.labelSmall)
                            IconButton(
                                onClick = { takePicture() }, enabled = ready && !capturing,
                                modifier = Modifier.size(64.dp).border(2.dp, Color.White, CircleShape)
                                    .padding(5.dp).background(Color.White.copy(alpha = .16f), CircleShape)
                            ) { Icon(painterResource(R.drawable.ic_camera),
                                "Capture price tag or item",
                                tint = Color.White) }
                            Text(error.ifBlank {
                                when {
                                    capturing -> "Capturing…"
                                    !ready -> "Opening camera…"
                                    else -> "Tap to capture"
                                }
                            }, color = Color.White, style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachingTip(icon: Int, label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(painterResource(icon), null, Modifier.size(17.dp), tint)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

private fun guideFrame(size: Size, maxWidth: Float): Rect {
    val width = minOf(size.width * .80f, maxWidth)
    val height = minOf(width * .72f, size.height * .40f)
    return Rect(Offset((size.width - width) / 2, (size.height - height) * .40f), Size(width, height))
}

@Composable
private fun CaptureGuide() {
    Canvas(Modifier.fillMaxSize()) {
        val frame = guideFrame(size, 420.dp.toPx())
        val radius = CornerRadius(16.dp.toPx())
        val shade = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(frame, radius))
        }
        drawPath(shade, Color.Black.copy(alpha = .38f))
        drawRoundRect(Color.White.copy(alpha = .14f), topLeft = frame.topLeft,
            size = frame.size, cornerRadius = radius, style = Stroke(8.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = .62f), topLeft = frame.topLeft,
            size = frame.size, cornerRadius = radius,
            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))))
        val inset = 3.dp.toPx()
        val length = 24.dp.toPx()
        listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight).forEach { corner ->
            val dx = if (corner.x == frame.left) 1f else -1f
            val dy = if (corner.y == frame.top) 1f else -1f
            val point = Offset(corner.x + dx * inset, corner.y + dy * inset)
            drawLine(Color.White, point, point + Offset(dx * length, 0f), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, point, point + Offset(0f, dy * length), 3.dp.toPx(), StrokeCap.Round)
            val inner = point + Offset(dx * 12.dp.toPx(), dy * 12.dp.toPx())
            drawLine(Color.White.copy(alpha = .24f), inner, inner + Offset(dx * length / 2, 0f), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = .24f), inner, inner + Offset(0f, dy * length / 2), 1.dp.toPx())
        }
    }
}
