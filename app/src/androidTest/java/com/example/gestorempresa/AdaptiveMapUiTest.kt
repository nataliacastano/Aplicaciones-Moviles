package com.example.gestorempresa

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import com.example.gestorempresa.ui.advanced.map.MapPin
import com.example.gestorempresa.ui.advanced.map.OsmMap
import org.junit.Rule
import org.junit.Test

class AdaptiveMapUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mapReportsTileLoadingOutcome() {
        compose.setContent {
            MaterialTheme { OsmMap(listOf(MapPin(1, "Ubicación de prueba", "", 38.0, -1.1)), Modifier.fillMaxSize()) }
        }
        compose.waitUntil(timeoutMillis = 30000) {
            compose.onAllNodesWithTag("osm-map-loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("osm-map-error", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val loaded = compose.onAllNodesWithTag("osm-map-loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        android.util.Log.i("GestiproMapTest", if (loaded) "tiles-loaded" else "tile-load-error")
    }

    @Test fun mapCanEnterAndLeaveComposition() {
        val visible = androidx.compose.runtime.mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible.value) OsmMap(listOf(MapPin(1, "Ubicación de prueba", "", 38.0, -1.1)), Modifier.fillMaxSize())
            }
        }
        compose.onRoot().assertExists()
        compose.onNodeWithTag("osm-map", useUnmergedTree = true).assertExists()
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithTag("osm-map", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { visible.value = true }
        compose.onRoot().assertExists()
        compose.onNodeWithTag("osm-map", useUnmergedTree = true).assertExists()
    }
}
