package com.framed.clone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FramedTheme {
                var screen by remember { mutableStateOf("home") }
                var photoPath by remember { mutableStateOf("") }

                when (screen) {
                    "home" -> HomeScreen(onCamera = { screen = "camera" })
                    "camera" -> CameraScreen(onCaptured = { path ->
                        photoPath = path
                        screen = "develop"
                    })
                    else -> DevelopScreen(
                        path = photoPath,
                        onBack = { screen = "home" }
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(onCamera: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Ink).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("What you see.", color = Paper, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("What Framed sees.", color = Amber, fontSize = 22.sp)
        Spacer(Modifier.height(48.dp))
        Button(
            onClick = onCamera,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text("Open camera ✦", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}
