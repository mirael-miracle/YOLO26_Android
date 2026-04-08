package com.daanidev.yolov11app.ui.camera.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.util.Log
import com.daanidev.yolov11app.ui.camera.model.DetectionCamera
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import androidx.core.graphics.scale
import androidx.core.graphics.createBitmap

class YOLOv11Detector(
    private val context: Context,
    private val model: String,
    private val detectionClasses: List<String>
) {
    private var interpreter: Interpreter? = null
    private var inputImageWidth = 512
    private var inputImageHeight = 512
    private var isInputQuantized = false
    private var isOutputQuantized = false
    private var outputScale = 1.0f
    private var outputZeroPoint = 0

    init {
        try {
            val modelFile = loadModelFile(model)
            val options = Interpreter.Options().apply {
                setNumThreads(4)
                // setUseNNAPI(true) // for best FPS
            }
            interpreter = Interpreter(modelFile, options)

            // Input
            val inputTensor = interpreter!!.getInputTensor(0)
            val inputShape = inputTensor.shape()
            inputImageHeight = inputShape[1]
            inputImageWidth = inputShape[2]
            isInputQuantized = inputTensor.dataType() == org.tensorflow.lite.DataType.UINT8

            // Output
            val outputTensor = interpreter!!.getOutputTensor(0)
            val outputShape = outputTensor.shape()
            isOutputQuantized = outputTensor.dataType() == org.tensorflow.lite.DataType.UINT8

            if (isOutputQuantized) {
                val params = outputTensor.quantizationParams()
                outputScale = params.scale
                outputZeroPoint = params.zeroPoint
            }

            Log.d("YOLODetector", """
                === MODEL LOADED ===
                File: $model
                Input : ${inputImageWidth}x${inputImageHeight} | Quantized: $isInputQuantized
                Output shape: ${outputShape.contentToString()}
                Output Quantized: $isOutputQuantized
                ================================
            """.trimIndent())

        } catch (e: Exception) {
            Log.e("YOLODetector", "Error loading model: ${e.message}", e)
        }
    }

    private fun loadModelFile(filename: String): MappedByteBuffer {
        val assetFileDescriptor = context.assets.openFd(filename)
        val inputStream = FileInputStream(assetFileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        return fileChannel.map(
            FileChannel.MapMode.READ_ONLY,
            assetFileDescriptor.startOffset,
            assetFileDescriptor.declaredLength
        )
    }

    private fun preprocessImage(bitmap: Bitmap): Pair<ByteBuffer, Triple<Float, Float, Float>> {
        val originalWidth = bitmap.width
        val originalHeight = bitmap.height

        val scale = minOf(
            inputImageWidth.toFloat() / originalWidth,
            inputImageHeight.toFloat() / originalHeight
        )

        val newWidth = (originalWidth * scale).toInt()
        val newHeight = (originalHeight * scale).toInt()

        val resizedBitmap = bitmap.scale(newWidth, newHeight, false)

        val paddedBitmap = createBitmap(inputImageWidth, inputImageHeight)
        val canvas = Canvas(paddedBitmap)
        canvas.drawColor(android.graphics.Color.rgb(114, 114, 114))

        val startX = (inputImageWidth - newWidth) / 2f
        val startY = (inputImageHeight - newHeight) / 2f
        canvas.drawBitmap(resizedBitmap, startX, startY, null)

        val byteBuffer = ByteBuffer.allocateDirect(
            inputImageWidth * inputImageHeight * 3 * if (isInputQuantized) 1 else 4
        )
        byteBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(inputImageWidth * inputImageHeight)
        paddedBitmap.getPixels(intValues, 0, inputImageWidth, 0, 0, inputImageWidth, inputImageHeight)

        for (pixelValue in intValues) {
            val r = (pixelValue shr 16) and 0xFF
            val g = (pixelValue shr 8) and 0xFF
            val b = pixelValue and 0xFF

            if (isInputQuantized) {
                byteBuffer.put(r.toByte())
                byteBuffer.put(g.toByte())
                byteBuffer.put(b.toByte())
            } else {
                byteBuffer.putFloat(r / 255.0f)
                byteBuffer.putFloat(g / 255.0f)
                byteBuffer.putFloat(b / 255.0f)
            }
        }

        return Pair(byteBuffer, Triple(scale, startX, startY))
    }

    fun detectObjects(bitmap: Bitmap, confidenceThreshold: Float = 0.55f): List<DetectionCamera> {
        val interpreter = this.interpreter ?: return emptyList()

        try {
            val (inputBuffer, scaleInfo) = preprocessImage(bitmap)
            val (scale, padX, padY) = scaleInfo

            val outputTensor = interpreter.getOutputTensor(0)
            val outputShape = outputTensor.shape()  // [1, 300, 6]

            val numElements = outputShape.reduce { a, b -> a * b }
            val outputBuffer = ByteBuffer.allocateDirect(numElements * 4)  // float32
                .apply { order(ByteOrder.nativeOrder()) }

            interpreter.run(inputBuffer, outputBuffer)
            outputBuffer.rewind()

            val detections = mutableListOf<DetectionCamera>()
            val numDetections = outputShape[1]  // 300

            var validCount = 0

            for (i in 0 until numDetections) {
                // Read 6 vars from 1 box
                val x1 = outputBuffer.float * inputImageWidth
                val y1 = outputBuffer.float * inputImageHeight
                val x2 = outputBuffer.float * inputImageWidth
                val y2 = outputBuffer.float * inputImageHeight
                val confidence = outputBuffer.float
                val classIndex = outputBuffer.float.toInt()

                if (confidence >= confidenceThreshold && classIndex in detectionClasses.indices) {
                    validCount++

                    val origX = (x1 - padX) / scale
                    val origY = (y1 - padY) / scale
                    val origW = (x2 - x1) / scale
                    val origH = (y2 - y1) / scale

                    val box = RectF(
                        maxOf(0f, origX),
                        maxOf(0f, origY),
                        minOf(bitmap.width.toFloat(), origX + origW),
                        minOf(bitmap.height.toFloat(), origY + origH)
                    )

                    if (box.width() > 25 && box.height() > 25) {
                        val className = detectionClasses[classIndex]
                        detections.add(
                            DetectionCamera(
                                box = box,
                                confidence = confidence,
                                classIndex = classIndex,
                                className = className
                            )
                        )
                    }
                }
            }

            Log.d("YOLODetector", "Valid detections after filter: $validCount / 300")

            return detections

        } catch (e: Exception) {
            Log.e("YOLODetector", "Error during detection: ${e.message}", e)
            return emptyList()
        }
    }

    private fun applyNMS(detections: List<DetectionCamera>, scoreThreshold: Float, iouThreshold: Float): List<DetectionCamera> {
        val filteredDetections = detections.filter { it.confidence >= scoreThreshold }
            .sortedByDescending { it.confidence }

        val result = mutableListOf<DetectionCamera>()
        val suppressed = BooleanArray(filteredDetections.size) { false }

        for (i in filteredDetections.indices) {
            if (suppressed[i]) continue
            result.add(filteredDetections[i])
            for (j in i + 1 until filteredDetections.size) {
                if (suppressed[j]) continue
                val iou = calculateIoU(filteredDetections[i].box, filteredDetections[j].box)
                if (iou > iouThreshold) suppressed[j] = true
            }
        }
        return result
    }

    private fun calculateIoU(box1: RectF, box2: RectF): Float {
        val intersectionLeft = maxOf(box1.left, box2.left)
        val intersectionTop = maxOf(box1.top, box2.top)
        val intersectionRight = minOf(box1.right, box2.right)
        val intersectionBottom = minOf(box1.bottom, box2.bottom)

        if (intersectionRight <= intersectionLeft || intersectionBottom <= intersectionTop) return 0f

        val intersectionArea = (intersectionRight - intersectionLeft) * (intersectionBottom - intersectionTop)
        val box1Area = box1.width() * box1.height()
        val box2Area = box2.width() * box2.height()
        val unionArea = box1Area + box2Area - intersectionArea

        return if (unionArea > 0) intersectionArea / unionArea else 0f
    }

    fun close() {
        interpreter?.close()
    }
}