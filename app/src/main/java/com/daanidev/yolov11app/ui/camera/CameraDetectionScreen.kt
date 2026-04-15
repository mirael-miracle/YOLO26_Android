package com.daanidev.yolov11app.ui.camera

import android.Manifest
import android.util.Log
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import com.daanidev.yolov11app.ui.camera.detection.LiveObjectTracker
import com.daanidev.yolov11app.ui.camera.detection.ObjectDetectionAnalyzer
import com.daanidev.yolov11app.ui.camera.detection.YOLOv11Detector
import com.daanidev.yolov11app.ui.camera.model.TrackedObjectCamera
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

private val YOLO26_CLASSES = listOf(
    "TANK", "IFV", "APC", "EV", "AH", "TH", "AAP", "TA", "AA", "TART", "SPART"
)

private val YOLO26_COLORS = listOf(
    android.graphics.Color.RED,
    android.graphics.Color.GREEN,
    android.graphics.Color.BLUE,
    android.graphics.Color.YELLOW,
    android.graphics.Color.MAGENTA,
    android.graphics.Color.CYAN,
    "#FFA500".toColorInt(),
    "#800080".toColorInt(),
    "#FF1493".toColorInt(),
    "#00BFFF".toColorInt(),
    "#32CD32".toColorInt()
)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraDetectionScreen(
    customModelFile: String = "yolo26n_int8.tflite",
    modelDisplayName: String = "YOLO26n INT8 (512)"
) {

    val modelFile = customModelFile
    val detectionClasses = YOLO26_CLASSES
    val colorList = YOLO26_COLORS

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)

    var detectedObjects by remember { mutableStateOf<List<TrackedObjectCamera>>(emptyList()) }
    var fps by remember { mutableFloatStateOf(0f) }
    var isDetecting by remember { mutableStateOf(false) }
    var confidenceThreshold by remember { mutableFloatStateOf(0.45f) }

    var isLogging by remember { mutableStateOf(false) }
    var logFile: File? by remember { mutableStateOf(null) }
    var totalFrames by remember { mutableIntStateOf(0) }
    var totalTimeMs by remember { mutableLongStateOf(0L) }
    var avgFps by remember { mutableFloatStateOf(0f) }
    var startTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var imageSize by remember { mutableStateOf(Size(640f, 640f)) }
    var previewSize by remember { mutableStateOf(Size(0f, 0f)) }

    val detector = remember { YOLOv11Detector(context, modelFile, detectionClasses) }
    val tracker = remember { LiveObjectTracker(colorList) }

    val scope = rememberCoroutineScope()

    var lastFrameTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var frameCount by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { detector.close() }
    }

    if (cameraPermissionState.status.isGranted) {
        Box(modifier = Modifier.fillMaxSize()) {

            // Camera Preview
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }

                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                    cameraProviderFuture.addListener({
                        val cameraProvider = cameraProviderFuture.get()

                        val preview = Preview.Builder()
                            .setTargetAspectRatio(AspectRatio.RATIO_16_9)
                            .build().also { it.setSurfaceProvider(previewView.surfaceProvider) }

                        val imageAnalyzer = ImageAnalysis.Builder()
                            .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { analyzer ->
                                analyzer.setAnalyzer(
                                    ContextCompat.getMainExecutor(ctx),
                                    ObjectDetectionAnalyzer(detector, tracker) { objects, _, imgSize ->
                                        scope.launch {
                                            detectedObjects = objects
                                            imageSize = imgSize

                                            frameCount++
                                            totalFrames++
                                            val currentTime = System.currentTimeMillis()
                                            totalTimeMs = currentTime - startTime

                                            if (currentTime - lastFrameTime >= 1000) {
                                                fps = frameCount / ((currentTime - lastFrameTime) / 1000f)
                                                frameCount = 0
                                                lastFrameTime = currentTime

                                                avgFps = if (totalTimeMs > 0) totalFrames * 1000f / totalTimeMs else 0f

                                                // Запис у файл кожні 30 секунд
                                                if (isLogging && logFile != null && (totalTimeMs / 1000L) % 30 == 0L) {
                                                    val batteryManager = context.getSystemService(
                                                        android.content.Context.BATTERY_SERVICE
                                                    ) as android.os.BatteryManager
                                                    val batteryPct = batteryManager.getIntProperty(
                                                        android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY
                                                    )
                                                    writeLogEntry(logFile, avgFps, batteryPct)
                                                }
                                            }
                                        }
                                    }
                                )
                            }

                        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                imageAnalyzer
                            )
                            isDetecting = true
                        } catch (e: Exception) {
                            Log.e("CameraX", "Binding failed", e)
                        }
                    }, ContextCompat.getMainExecutor(ctx))

                    previewView
                },
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        previewSize = Size(size.width.toFloat(), size.height.toFloat())
                    }
            )

            // Overlay
            DetectionOverlay(
                detectedObjects = detectedObjects,
                previewSize = previewSize,
                imageSize = imageSize,
                modifier = Modifier.fillMaxSize()
            )

            // Stats Panel
            StatsPanel(
                detectedObjects = detectedObjects,
                fps = fps,
                isDetecting = isDetecting,
                confidenceThreshold = confidenceThreshold,
                onConfidenceChanged = { confidenceThreshold = it },
                modelName = modelDisplayName,
                isLogging = isLogging,
                onLoggingClick = {
                    if (!isLogging) {
                        logFile = startLogging(context)
                        isLogging = true
                    } else {
                        isLogging = false
                        logFile = null
                        Log.d("PowerLogger", "Logging stopped")
                    }
                },
                avgFps = avgFps,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
            )
            DetectionInfoPanel(
                detectedObjects = detectedObjects,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            )
        }
    } else {
        // Permission Screen
        PermissionRequestScreen(cameraPermissionState)
    }
}

private fun startLogging(context: android.content.Context): File {
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val fileName = "yolo_experiment_$timestamp.csv"
    val directory = context.getExternalFilesDir(null) ?: context.filesDir
    val file = File(directory, fileName)

    file.writeText("timestamp_ms,avg_fps,battery_percent\n")
    Log.d("PowerLogger", "Logging started: ${file.absolutePath}")
    return file
}

private fun writeLogEntry(file: File?, avgFps: Float, batteryPct: Int) {
    if (file == null) return
    val line = "${System.currentTimeMillis()},$avgFps,$batteryPct\n"
    file.appendText(line)
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun PermissionRequestScreen(cameraPermissionState: com.google.accompanist.permissions.PermissionState) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(100.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Camera Permission Required", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("This app needs camera access to perform live object detection", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Button(onClick = { cameraPermissionState.launchPermissionRequest() }) {
            Text("Grant Permission")
        }
    }
}

@Composable
fun DetectionOverlay(
    detectedObjects: List<TrackedObjectCamera>,
    previewSize: Size,
    imageSize: Size,
    modifier: Modifier = Modifier,
    textMeasurer: TextMeasurer = rememberTextMeasurer()
) {
    Canvas(modifier = modifier) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        // Skip if we don't have valid dimensions
        if (imageSize.width <= 0 || imageSize.height <= 0 || canvasWidth <= 0 || canvasHeight <= 0) {
            return@Canvas
        }

        detectedObjects.forEach { obj ->
            val box = obj.box
            val color = obj.color

            // Calculate proper scaling factors based on actual image and canvas sizes
            val scaleX = canvasWidth / imageSize.width
            val scaleY = canvasHeight / imageSize.height

            val left = box.left * scaleX
            val top = box.top * scaleY
            val right = box.right * scaleX
            val bottom = box.bottom * scaleY

            // Ensure coordinates are within canvas bounds
            val clampedLeft = maxOf(0f, minOf(left, canvasWidth))
            val clampedTop = maxOf(0f, minOf(top, canvasHeight))
            val clampedRight = maxOf(clampedLeft, minOf(right, canvasWidth))
            val clampedBottom = maxOf(clampedTop, minOf(bottom, canvasHeight))

            // Only draw if the box has valid dimensions
            if (clampedRight > clampedLeft && clampedBottom > clampedTop) {
                // Draw bounding box with thicker stroke for better visibility
                drawRect(
                    color = Color(color),
                    topLeft = Offset(clampedLeft, clampedTop),
                    size = Size(clampedRight - clampedLeft, clampedBottom - clampedTop),
                    style = Stroke(width = 2.dp.toPx())
                )

                // Draw label background and text
                val label = "${
                    obj.className.replace("_", " ").uppercase()
                } ${(obj.confidence * 100).toInt()}%"
                val textPadding = 8.dp.toPx()
                val textLayoutResult = textMeasurer.measure(label)

                val labelTop = maxOf(0f, clampedTop - textLayoutResult.size.height - textPadding)
                val labelWidth = textLayoutResult.size.width.toFloat() + textPadding * 2
                val labelHeight = textLayoutResult.size.height.toFloat() + textPadding

                // Draw label background
                drawRect(
                    color = Color(color),
                    topLeft = Offset(clampedLeft, labelTop),
                    size = Size(
                        minOf(labelWidth, canvasWidth - clampedLeft),
                        labelHeight
                    )
                )

                // Draw label text
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    clampedLeft + textPadding,
                    labelTop + textLayoutResult.size.height + textPadding / 2,
                    android.graphics.Paint().apply {
                        this.color = android.graphics.Color.WHITE
                        textSize = 32f
                        isAntiAlias = true
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                )
            }
        }
    }
}

@Composable
fun StatsPanel(
    detectedObjects: List<TrackedObjectCamera>,
    fps: Float,
    isDetecting: Boolean,
    confidenceThreshold: Float,
    onConfidenceChanged: (Float) -> Unit,
    isLogging: Boolean,
    onLoggingClick: () -> Unit,
    modelName: String,
    avgFps: Float,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = "Live Detection Stats",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column {
                    Text(text = "FPS", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = String.format("%.1f", fps),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (fps > 15) Color.Green else Color.Red,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column {
                    Text(text = "Objects", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = detectedObjects.size.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column {
                    Text(text = "Avg FPS", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = String.format("%.1f", avgFps),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.Cyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onLoggingClick,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = if (isLogging) Color.Red else Color(0xFF00C853)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isLogging) "⏹ STOP LOGGING" else "▶ START 10-MIN LOG",
                    fontWeight = FontWeight.Bold
                )
            }

            if (isLogging) {
                Text(
                    text = "🔴 Запис у CSV кожні 30 сек...",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Red
                )
            }

            if (!isDetecting) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚠️ Detection Paused",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Red
                )
            }
        }
    }
}

@Composable
fun DetectionInfoPanel(
    detectedObjects: List<TrackedObjectCamera>,
    modifier: Modifier = Modifier
) {
    if (detectedObjects.isEmpty()) return

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Detected Objects",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(8.dp))

            val grouped = detectedObjects.groupBy { it.className }

            grouped.forEach { (className, objects) ->
                val count = objects.size
                val avgConfidence = objects.map { it.confidence }.average() * 100

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = className,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row {
                        Text(
                            text = "$count ",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "(${avgConfidence.toInt()}%)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SafetyCompliancePanel(
    detectedObjects: List<TrackedObjectCamera>,
    modifier: Modifier = Modifier
) {
    val helmetCount = detectedObjects.count { it.className == "helmet" }
    val noHelmetCount = detectedObjects.count { it.className == "no_helmet" }
    val totalPersons = helmetCount + noHelmetCount

    if (totalPersons > 0) {
        val complianceRate = (helmetCount.toFloat() / totalPersons) * 100
        val isCompliant = complianceRate >= 100f

        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(
                containerColor = if (isCompliant)
                    Color.Green.copy(alpha = 0.9f)
                else
                    Color.Red.copy(alpha = 0.9f)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isCompliant) "✅ SAFE" else "⚠️ UNSAFE",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Text(
                    text = "${complianceRate.toInt()}% Compliance",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Medium
                )

                Text(
                    text = "$helmetCount/$totalPersons wearing helmets",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
fun PlatesOcrPanel(
    detectedObjects: List<TrackedObjectCamera>,
    modifier: Modifier = Modifier
) {
    val plateCount = detectedObjects.count { it.className == "license_plate" }

    if (plateCount > 0) {
        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF1E88E5).copy(alpha = 0.9f) // blue background
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "🚗 Plates Detected: $plateCount",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(8.dp))

                detectedObjects
                    .filter { it.className == "license_plate" }
                    .forEachIndexed { index, obj ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = "Plate #${index + 1}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = Color.Yellow
                            )
                            Text(
                                text = obj.ocrText ?: "Reading...",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                        }
                    }
            }
        }
    }
}
