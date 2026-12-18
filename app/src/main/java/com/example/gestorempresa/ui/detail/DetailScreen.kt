package com.example.gestorempresa.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.home.CatalogKind
import com.example.gestorempresa.ui.home.CatalogSelection
import com.example.gestorempresa.ui.advanced.map.MapAddress

@Composable
fun DetailScreen(content: DetailContent, onBack: () -> Unit, modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}, onOpenRelated: (CatalogSelection) -> Unit = {},
    header: @Composable () -> Unit = {}, footer: @Composable () -> Unit = {}, onOpenAddress: (MapAddress) -> Unit = {},
    primaryActions: @Composable () -> Unit = {},
    listState: LazyListState = rememberLazyListState()) {
    BoxWithConstraints(modifier.fillMaxSize().testTag("detail-screen")) {
        val wide = maxWidth >= 840.dp
        LazyColumn(modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth().align(Alignment.TopCenter),
            state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("Volver") }
                Spacer(Modifier.weight(1f))
                actions()
            } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(content.title, style = MaterialTheme.typography.headlineMedium)
                    Text(content.subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "advanced-header") { header() }
            content.sections.forEachIndexed { index, section ->
                item(key = "section-${section.title}") {
                    if (section.collapsedInitially) CollapsibleDetailSection(section, wide, onOpenRelated, onOpenAddress)
                    else DetailSectionCard(section, wide, onOpenRelated, onOpenAddress)
                }
                if (index == 0) item(key = "primary-actions") { primaryActions() }
            }
            if (content.sections.isEmpty()) item(key = "primary-actions") { primaryActions() }
            item(key = "advanced-footer") { footer() }

        }
    }
}

@Composable
private fun CollapsibleDetailSection(section: DetailSection, wide: Boolean,
    onOpenRelated: (CatalogSelection) -> Unit, onOpenAddress: (MapAddress) -> Unit) {
    var expanded by rememberSaveable(section.title) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "${section.title} · Ocultar" else "${section.title} · Ver (${section.fields.size})")
            }
            if (expanded) DetailFields(section.fields, wide, onOpenRelated, onOpenAddress)
        }
    }
}

@Composable
private fun DetailSectionCard(section: DetailSection, wide: Boolean,
    onOpenRelated: (CatalogSelection) -> Unit, onOpenAddress: (MapAddress) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(section.title, style = MaterialTheme.typography.titleMedium)
            DetailFields(section.fields, wide, onOpenRelated, onOpenAddress)
        }
    }
}

@Composable
private fun DetailFields(fields: List<DetailField>, wide: Boolean,
    onOpenRelated: (CatalogSelection) -> Unit, onOpenAddress: (MapAddress) -> Unit) {
    @Composable fun fieldContent(field: DetailField, modifier: Modifier = Modifier) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(field.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val address = field.address
            if (address != null) Text(field.value, style = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
                modifier = Modifier.clickable(onClickLabel = "Abrir dirección en el mapa") { onOpenAddress(address) })
            else Text(field.value, style = MaterialTheme.typography.bodyLarge)
            field.related?.let { related -> TextButton(onClick = { onOpenRelated(related) }) {
                Text(when (related.kind) { CatalogKind.MATERIALS -> "Abrir material"; CatalogKind.SUPPLIERS -> "Abrir proveedor"; else -> "Abrir ficha" })
            } }
        }
    }
    if (!wide) fields.forEach { fieldContent(it, Modifier.fillMaxWidth()) }
    else fields.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            fieldContent(pair[0], Modifier.weight(1f))
            if (pair.size > 1) fieldContent(pair[1], Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        }
    }
}
