package com.baris.screenshotvault.feature.gallery

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.feature.cloud.CloudSheet
import com.baris.screenshotvault.feature.remove.RemoveDialogs
import com.baris.screenshotvault.feature.remove.RemoveViewModel

/**
 * A screen with a set of images, such as a category. Images can be marked with a button that everyone sees, and what can be
 * done with one can be done with all. [title] is also the name its folder gets in the cloud unless the user gives another.
 */
@Composable
fun ImagesScreen(
    title: String,
    grid: GridState,
    @StringRes emptyMessage: Int,
    @DrawableRes emptyIcon: Int,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onRetry: () -> Unit,
    removing: RemoveViewModel = hiltViewModel(key = "all"),
) {
    val selection = rememberSelection()
    var backingUp by rememberSaveable { mutableStateOf(false) }
    val all = (grid as? GridState.Content)?.items?.map { it.id }.orEmpty()
    RemoveDialogs(removing) { selection.clear() }
    if (backingUp) CloudSheet(all.toSet(), title, { backingUp = false }) { backingUp = false }
    Column(Modifier.fillMaxSize()) {
        if (selection.active) SelectionHeader(selection, all) else ScreenHeader(title, onBack) {
            if (all.isNotEmpty()) {
                TextButton(selection::start) { Text(stringResource(R.string.select)) }
                MoreMenu(
                    stringResource(R.string.cloud_all) to { backingUp = true },
                    stringResource(R.string.delete_all) to { removing.ask(all) },
                )
            }
        }
        Box(Modifier.weight(1f)) { GridStateContent(grid, emptyMessage, onRetry, onOpen, emptyIcon = emptyIcon, selection = selection) }
        SelectionBar(selection, cloudFolder = title)
    }
}
