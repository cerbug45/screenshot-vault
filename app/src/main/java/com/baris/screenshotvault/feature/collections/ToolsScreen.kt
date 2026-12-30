package com.baris.screenshotvault.feature.collections

import androidx.compose.foundation.clickable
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
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.premium.AdPlacement
import com.baris.screenshotvault.feature.premium.AdBanner
import com.baris.screenshotvault.feature.premium.PremiumMark
import com.baris.screenshotvault.feature.premium.feature
import com.baris.screenshotvault.feature.premium.isUnlocked

/**
 * The tools tab: what everyone has, and what comes with premium. A locked tool opens as well and then says what it is and
 * how to get it. The vault and storage are left out, as they have tabs of their own next to this one.
 */
@Composable
fun ToolsScreen(onTool: (Tool) -> Unit) {
    val (free, premium) = (Tool.entries - Tool.VAULT - Tool.STORAGE).partition { it.feature == null }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.tools_title))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
        ) {
            Tools(free, onTool)
            SectionTitle(stringResource(R.string.premium_title), Modifier.padding(start = 4.dp, top = 12.dp))
            Tools(premium, onTool)
            AdBanner(AdPlacement.TOOLS, Modifier.padding(top = 28.dp))
        }
    }
}

@Composable
private fun Tools(tools: List<Tool>, onTool: (Tool) -> Unit) = Group {
    tools.forEach { tool ->
        GroupRow(stringResource(tool.label), Modifier.clickable { onTool(tool) }, tool.icon, stringResource(tool.text)) {
            val feature = tool.feature
            if (feature == null || isUnlocked(feature)) Chevron() else PremiumMark(feature)
        }
    }
}
