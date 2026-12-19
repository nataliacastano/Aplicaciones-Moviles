package com.example.gestorempresa.ui.advanced.documents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.local.HomeAttachment

@Composable
fun FullscreenPhotos(photos: List<HomeAttachment>, initialId: Long, onClose: () -> Unit) {
    if (photos.isEmpty()) return
    val pager = rememberPagerState(initialPage = photos.indexOfFirst { it.id == initialId }.coerceAtLeast(0), pageCount = { photos.size })
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("Cerrar", color = Color.White) }
                Text(photos[pager.currentPage].name, Modifier.weight(1f), color = Color.White)
                if (photos.size > 1) Text("${pager.currentPage + 1}/${photos.size}", color = Color.White)
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                ZoomablePhoto(photos[page].path, photos[page].name)
            }
        }
    }
}
