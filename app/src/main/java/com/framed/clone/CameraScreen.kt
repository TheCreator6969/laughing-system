package com.framed.clone
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
@Composable fun CameraScreen(onCaptured: (String) -> Unit) {
    Box(Modifier.fillMaxSize()) { Text("Camera", color = Paper) }
}
