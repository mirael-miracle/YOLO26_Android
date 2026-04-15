package com.daanidev.yolov11app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

data class AvailableModel(
    val displayName: String,
    val fileName: String,
    val inputSize: Int,
    val description: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectionScreen(
    onModelSelected: (AvailableModel) -> Unit
) {
    val models = remember {
        listOf(
            AvailableModel(
                displayName = "YOLO26n INT8 (512×512)",
                fileName = "yolo26n_int8.tflite",
                inputSize = 512,
                description = "Best model"
            ),
            AvailableModel(
                displayName = "YOLOv11n INT8 (640×640)",
                fileName = "yolov11_int8.tflite",
                inputSize = 640,
                description = "Original YOLOv11"
            ),
            AvailableModel(
                displayName = "YOLO26n 640×640",
                fileName = "yolo26n_640.tflite",
                inputSize = 640,
                description = "YOLO26 nano 640 imgsize"
            ),
            AvailableModel(
                displayName = "YOLO26n 768×768",
                fileName = "yolo26n_768.tflite",
                inputSize = 768,
                description = "YOLO26 nano 768 imgsize"
            ),
            AvailableModel(
                displayName = "YOLO26s 640×640",
                fileName = "yolo26s_640.tflite",
                inputSize = 640,
                description = "YOLO26 small model"
            )
        )
    }

    var selectedModel by remember { mutableStateOf(models[0]) }
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Select a model for testing",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(bottom = 40.dp)
        )

        Text(
            text = "Available models",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            TextField(
                value = selectedModel.displayName,
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth(),
                colors = TextFieldDefaults.colors()
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                models.forEach { model ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(text = model.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = model.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = {
                            selectedModel = model
                            expanded = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = { onModelSelected(selectedModel) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text("▶ Start Detection", style = MaterialTheme.typography.titleMedium)
        }
    }
}
