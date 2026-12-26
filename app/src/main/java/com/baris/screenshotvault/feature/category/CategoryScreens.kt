package com.baris.screenshotvault.feature.category

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.feature.gallery.GridStateContent

@get:StringRes
val Category.label: Int get() = catalog.label

@get:StringRes
val CatalogCategory.label: Int
    get() = when (this) {
        CatalogCategory.SHOPPING -> R.string.category_shopping
        CatalogCategory.RECEIPTS -> R.string.category_receipts
        CatalogCategory.TRAVEL -> R.string.category_travel
        CatalogCategory.FOOD -> R.string.category_food
        CatalogCategory.SOCIAL -> R.string.category_social
        CatalogCategory.WORK_EDUCATION -> R.string.category_work_education
        CatalogCategory.DOCUMENTS -> R.string.category_documents
        CatalogCategory.TECHNOLOGY -> R.string.category_technology
        CatalogCategory.OTHER -> R.string.category_other
        CatalogCategory.FINANCE -> R.string.category_finance
        CatalogCategory.HEALTH -> R.string.category_health
        CatalogCategory.PEOPLE_PETS -> R.string.category_people_pets
        CatalogCategory.NATURE -> R.string.category_nature
        CatalogCategory.ENTERTAINMENT -> R.string.category_entertainment
    }

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
fun CategoriesRoute(
    onBack: () -> Unit,
    onOpenCategory: (Category) -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.categories), onBack)
        val current = counts
        if (current == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(Category.entries) { category ->
                    ListItem(
                        headlineContent = { Text(stringResource(category.label)) },
                        trailingContent = { Text((current[category.catalog] ?: 0).toString()) },
                        modifier = Modifier.clickable { onOpenCategory(category) },
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: CategoryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(viewModel.category.label), onBack)
        GridStateContent(grid, emptyMessage = R.string.empty_category, onRetry = viewModel::retry, onOpen = onOpen)
    }
}

/** The category on the detail screen, with the manual choice and the way back to automatic. */
@Composable
fun CategorySection(item: Screenshot, onSelect: (Category) -> Unit, onRecalculate: () -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider()
    Text(stringResource(R.string.category_title), style = MaterialTheme.typography.titleMedium)
    val category = item.category
    Text(if (category == null) stringResource(R.string.category_waiting) else stringResource(category.label))
    if (category != null) {
        Text(
            stringResource(if (item.categoryIsManual) R.string.category_manual else R.string.category_automatic),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = { choosing = true }) { Text(stringResource(R.string.category_change)) }
        TextButton(onClick = onRecalculate) { Text(stringResource(R.string.category_recalculate)) }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.category_change)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Category.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clickable { choosing = false; onSelect(option) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option.catalog == category, onClick = { choosing = false; onSelect(option) })
                            Text(stringResource(option.label))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
