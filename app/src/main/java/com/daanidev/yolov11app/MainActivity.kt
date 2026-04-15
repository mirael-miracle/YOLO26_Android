package com.daanidev.yolov11app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.daanidev.yolov11app.ui.ModelSelectionScreen
import com.daanidev.yolov11app.ui.camera.CameraDetectionScreen
import com.daanidev.yolov11app.ui.theme.Yolov11AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Yolov11AppTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    MyApp(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun MyApp(modifier: Modifier) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "model_selection",
        modifier = modifier
    ) {
        composable("model_selection") {
            ModelSelectionScreen(
                onModelSelected = { selectedModel ->
                    navController.navigate("camera/${selectedModel.fileName}")
                }
            )
        }

        composable(
            route = "camera/{modelFile}",
            arguments = listOf(navArgument("modelFile") { type = NavType.StringType })
        ) { backStackEntry ->
            val modelFile = backStackEntry.arguments?.getString("modelFile")
                ?: "yolo26n_int8.tflite"

            CameraDetectionScreen(customModelFile = modelFile)
        }
    }
}