package com.framed.clone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framed.clone.filter.FILM_PRESETS
import com.framed.clone.filter.FilterRenderer
import com.framed.clone.util.MediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DevelopScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current

    // Reset everything when a new path arrives
    val original = remember(path) {
        if (path.isEmpty()) return@remember null
        val raw = BitmapFactory.decodeFile(path) ?: return@remember null
        val m = Matrix().apply { postRotate(90f) }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    }

    var selected by remember(path) { mutableIntStateOf(1) } // Kodachrome default
    var developed by remember(path) { mutableStateOf<Bitmap?>(null) }
    var processing by remember(path) { mutableStateOf(false) }
    var saved by remember(path) { mutableStateOf(false) }

    LaunchedEffect(selected, original, path) {
        val src = original ?: run {
            developed = null
            return@LaunchedEffect
        }
        processing = true
        val out = withContext(Dispatchers.Default) {
            FilterRenderer.apply(src, FILM_PRESETS[selected])
        }
        developed = out
        processing = false
    }

    Column(
        Modifier.fillMaxSize().background(Ink).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back", color = Paper) }
            Text("Develop", color = Amber, fontSize = 20.sp)
        }

        Spacer(Modifier.height(8.dp))

        Box(
            Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            developed?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (processing) {
                CircularProgressIndicator(color = Amber, modifier = Modifier.size(36.dp))
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(FILM_PRESETS) { idx, preset ->
                FilterChip(
                    selected = idx == selected,
                    onClick = {
                        selected = idx
                        saved = false
                    },
                    label = { Text(preset.name, fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Amber,
                        selectedLabelColor = Ink,
                        labelColor = Paper
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                developed?.let {
                    MediaSaver.save(context, it)
                    saved = true
                }
            },
            enabled = developed != null && !saved,
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Amber,
                contentColor = Ink
            ),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(if (saved) "Saved to Gallery" else "Save frame", fontSize = 16.sp)
        }
    }
}
