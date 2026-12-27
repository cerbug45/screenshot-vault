package com.baris.screenshotvault.feature.search

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.SearchSort
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.label
import java.time.LocalDate
import java.time.YearMonth

/** The spans offered as a filter. Stored by name in the screen's state. */
enum class SearchPeriod(@StringRes val label: Int, val of: (LocalDate) -> Period) {
    THIS_WEEK(R.string.period_this_week, { today -> today.minusDays(today.dayOfWeek.value - 1L).let { Period(it, it.plusDays(6)) } }),
    THIS_MONTH(R.string.period_this_month, { Period.month(YearMonth.from(it)) }),
    LAST_MONTH(R.string.period_last_month, { Period.month(YearMonth.from(it).minusMonths(1)) }),
    THIS_YEAR(R.string.period_this_year, { Period.year(it.year) }),
    LAST_YEAR(R.string.period_last_year, { Period.year(it.year - 1) }),
}

/** What the user has set, before it is worked out for today. */
data class SearchChoices(
    val sort: SearchSort = SearchSort.RELEVANCE,
    val period: SearchPeriod? = null,
    val category: CatalogCategory? = null,
    val format: ContentFormat? = null,
    val favoritesOnly: Boolean = false,
)

@get:StringRes
private val SearchSort.label: Int
    get() = when (this) {
        SearchSort.RELEVANCE -> R.string.sort_relevance
        SearchSort.NEWEST -> R.string.sort_newest
        SearchSort.OLDEST -> R.string.sort_oldest
        SearchSort.LARGEST -> R.string.sort_largest
    }

@Composable
fun SearchFilterRow(choices: SearchChoices, categories: List<CatalogCategory>, onChange: (SearchChoices) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MenuChip(
            stringResource(choices.sort.label), choices.sort != SearchSort.RELEVANCE, SearchSort.entries,
            { stringResource(it.label) }, { onChange(choices.copy(sort = it ?: SearchSort.RELEVANCE)) }, optional = false,
        )
        MenuChip(
            stringResource(choices.period?.label ?: R.string.filter_when), choices.period != null, SearchPeriod.entries,
            { stringResource(it.label) }, { onChange(choices.copy(period = it)) },
        )
        if (categories.isNotEmpty() || choices.category != null) {
            MenuChip(
                stringResource(choices.category?.label ?: R.string.category_title), choices.category != null, categories,
                { stringResource(it.label) }, { onChange(choices.copy(category = it)) },
            )
        }
        MenuChip(
            stringResource(choices.format?.label ?: R.string.filter_kind), choices.format != null,
            ContentFormat.entries.filter { it.label != null }, { stringResource(it.label!!) }, { onChange(choices.copy(format = it)) },
        )
        ChoiceChip(
            selected = choices.favoritesOnly,
            onClick = { onChange(choices.copy(favoritesOnly = !choices.favoritesOnly)) },
            label = stringResource(R.string.filter_favorites),
            icon = if (choices.favoritesOnly) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
        )
    }
}

/** A chip that opens a list. With [optional], the first entry takes the choice back. */
@Composable
private fun <T> MenuChip(
    label: String,
    active: Boolean,
    options: List<T>,
    name: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
    optional: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null, Modifier.size(18.dp)) },
            shape = CircleShape,
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            if (optional) DropdownMenuItem(text = { Text(stringResource(R.string.filter_all)) }, onClick = { open = false; onSelect(null) })
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}
