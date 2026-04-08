package com.daanidev.yolov11app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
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
        modifier = modifier,
        navController = navController,
        startDestination = "model_selection"
    ) {
        composable("model_selection") {
            ModelSelectionScreen(
                onHelmetModelClick = {
                    navController.navigate("modelScreen/true/false/false")
                },
                onLicensePlateModelClick = {
                    navController.navigate("modelScreen/false/true/false")
                },
                onYolo26ModelClick = {
                    navController.navigate("modelScreen/false/false/true")
                }
            )
        }

        composable("modelScreen/{isHelmet}/{isLicensePlate}/{isYolo26}") { backStackEntry ->
            val isHelmet = backStackEntry.arguments?.getString("isHelmet")?.toBoolean() == true
            val isLicensePlate = backStackEntry.arguments?.getString("isLicensePlate")?.toBoolean() == true
            val isYolo26 = backStackEntry.arguments?.getString("isYolo26")?.toBoolean() == true

            CameraDetectionScreen(
                isHelmet = isHelmet,
                isLicensePlate = isLicensePlate,
                isYolo26 = isYolo26
            )
        }
    }
}