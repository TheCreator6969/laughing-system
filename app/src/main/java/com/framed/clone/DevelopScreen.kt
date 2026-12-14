package com.framed.clone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DevelopScreen(path: String, onBack: () -> Unit) {
    val bmp = remember(path) {
        if (path.isEmpty()) return@remember null
        val raw = BitmapFactory.decodeFile(path) ?: return@remember null
        val m = Matrix().apply { postRotate(90f) }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    }

    Column(
        Modifier.fillMaxSize().background(Ink).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back", color = Paper) }
            Text("Develop", color = Amber, fontSize = 20.sp)
        }
        Spacer(Modifier.height(16.dp))
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            Text("No frame", color = Paper)
        }
    }
}
