package com.baris.screenshotvault.feature.collections

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.baris.screenshotvault.R

/** What the app makes of the archive. [route] is where each one is found, [text] says in a few words what it is for. */
enum class Tool(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int, @StringRes val text: Int) {
    ASSISTANT("assistant", R.string.assistant_title, R.drawable.ic_assistant, R.string.tool_assistant_text),
    REMINDERS("reminders", R.string.reminders_title, R.drawable.ic_bell, R.string.tool_reminders_text),
    STORAGE("storage", R.string.storage_title, R.drawable.ic_storage, R.string.tool_storage_text),
    FINANCE("finance", R.string.finance_title, R.drawable.ic_finance, R.string.tool_finance_text),
    PRODUCTS("products", R.string.products_title, R.drawable.ic_product, R.string.tool_products_text),
    TRIPS("trips", R.string.trips_title, R.drawable.ic_trip, R.string.tool_trips_text),
    STATISTICS("statistics", R.string.statistics_title, R.drawable.ic_chart, R.string.tool_statistics_text),
    VAULT("vault", R.string.vault_title, R.drawable.ic_vault, R.string.vault_title),
}
