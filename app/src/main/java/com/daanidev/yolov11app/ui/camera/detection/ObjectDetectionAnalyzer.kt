package com.daanidev.yolov11app.ui.camera.detection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Size
import com.daanidev.yolov11app.ui.camera.model.TrackedObjectCamera
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream

class ObjectDetectionAnalyzer(
    private val detector: YOLOv11Detector,
    private val tracker: LiveObjectTracker,
    private val onResults: (List<TrackedObjectCamera>, Long, Size) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedTimestamp = 0L

    override fun analyze(imageProxy: ImageProxy) {
        val currentTimestamp = System.currentTimeMillis()

        /***
         * Throttle analysis to avoid overloading (analyze every 100ms)
         */
        if (currentTimestamp - lastAnalyzedTimestamp >= 100) {
            lastAnalyzedTimestamp = currentTimestamp

            val bitmap = imageProxyToBitmap(imageProxy)
            bitmap?.let { bmp ->
                val detections = detector.detectObjects(bmp, 0.3f)
                val trackedObjects = tracker.updateTracking(detections)

                val updatedObjects = trackedObjects.map { obj ->
                    if (obj.className == "license_plate") {
                        try {
                            val rect = Rect(
                                obj.box.left.toInt().coerceAtLeast(0),
                                obj.box.top.toInt().coerceAtLeast(0),
                                obj.box.right.toInt().coerceAtMost(bmp.width),
                                obj.box.bottom.toInt().coerceAtMost(bmp.height)
                            )

                            if (rect.width() > 0 && rect.height() > 0) {
                                val plateCrop = Bitmap.createBitmap(bmp, rect.left, rect.top, rect.width(), rect.height())
                                val text = runBlocking { runTextRecognition(plateCrop) } // 🔹 run OCR
                               Log.e("OCR","OCR Text"+text)
                                obj.copy(ocrText = text)
                            } else {
                                obj
                            }
                        } catch (e: Exception) {
                            obj
                        }
                    } else {
                        obj
                    }
                }

                val imageSize = Size(bmp.width.toFloat(), bmp.height.toFloat())
                onResults(updatedObjects, currentTimestamp, imageSize)
            }
        }

        imageProxy.close()
    }

    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            val yBuffer = imageProxy.planes[0].buffer // Y
            val uBuffer = imageProxy.planes[1].buffer // U
            val vBuffer = imageProxy.planes[2].buffer // V

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)

            // U and V are swapped
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, imageProxy.width, imageProxy.height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, imageProxy.width, imageProxy.height), 100, out)
            val imageBytes = out.toByteArray()

            var bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)

            // Rotate according to camera orientation
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }

            bitmap
        } catch (e: Exception) {
            Log.e("ObjectDetectionAnalyzer", "Error converting ImageProxy to Bitmap", e)
            null
        }
    }
}

suspend fun runTextRecognition(bitmap: Bitmap): String {
    val image = InputImage.fromBitmap(bitmap, 0)
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val result = recognizer.process(image).await()
    return result.text.trim()
}