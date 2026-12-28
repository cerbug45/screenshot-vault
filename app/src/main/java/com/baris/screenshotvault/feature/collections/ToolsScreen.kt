package com.baris.screenshotvault.feature.collections

import com.baris.screenshotvault.feature.premium.isPremium
import com.baris.screenshotvault.feature.premium.PremiumTools
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import android.widget.Toast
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
            val premium = isPremium()
            val context = LocalContext.current
            val hint = stringResource(R.string.premium_locked_hint)
            TileGrid(Tool.entries - Tool.VAULT, {
                if (premium || it !in PremiumTools) onTool(it) else Toast.makeText(context, hint, Toast.LENGTH_SHORT).show()
            }) { tool ->
                val locked = !premium && tool in PremiumTools
                Box(propagateMinConstraints = true) {
                    Box(Modifier.alpha(if (locked) 0.45f else 1f), propagateMinConstraints = true) { Tile(tool.icon, stringResource(tool.label)) }
                    if (locked) Box(Modifier.matchParentSize().padding(10.dp), Alignment.TopEnd) {
                        Icon(painterResource(R.drawable.ic_lock), hint, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
                    }
                }
            }
            AdBanner(Modifier.padding(top = 20.dp))
        }
    }
}
