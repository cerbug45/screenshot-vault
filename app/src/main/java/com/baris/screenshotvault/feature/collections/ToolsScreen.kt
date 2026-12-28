package com.baris.screenshotvault.feature.collections

import com.baris.screenshotvault.feature.premium.AdBanner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.feature.category.Tile
import com.baris.screenshotvault.feature.category.TileGrid

/** The tools tab. The vault is left out, as it has a tab of its own next to this one. */
@Composable
fun ToolsScreen(onTool: (Tool) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.tools_title))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
        ) {
            TileGrid(Tool.entries - Tool.VAULT, { onTool(it) }) { tool -> Tile(tool.icon, stringResource(tool.label)) }
            AdBanner(Modifier.padding(top = 20.dp))
        }
    }
}
