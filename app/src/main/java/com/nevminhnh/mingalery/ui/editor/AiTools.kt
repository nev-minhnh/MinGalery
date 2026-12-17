package com.nevminhnh.mingalery.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize

@Composable
fun AiPanel(model: EditorModel, source: Uri, base: Bitmap?, setBusy: (String?) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Công cụ AI có ở giai đoạn 3", color = Color.Gray)
    }
}

@Composable
fun AiCanvasOverlay(box: IntSize, rect: Rect) {}
