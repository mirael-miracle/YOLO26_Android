package com.daanidev.yolov11app.ui.camera.model

import android.graphics.Color
import android.graphics.RectF

data class DetectionCamera(
    val box: RectF,
    val confidence: Float,
    val classIndex: Int,
    val className: String
)

data class TrackedObjectCamera(
    val id: Int,
    val box: RectF,
    val classIndex: Int,
    val className: String,
    val confidence: Float,
    val color: Int,
    var ocrText: String? = null
)
