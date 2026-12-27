package com.baris.screenshotvault.feature.collections

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.baris.screenshotvault.R

/** What the app makes of the archive. [route] is where each one is found. */
enum class Tool(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    ASSISTANT("assistant", R.string.assistant_title, R.drawable.ic_assistant),
    FINANCE("finance", R.string.finance_title, R.drawable.ic_finance),
    PRODUCTS("products", R.string.products_title, R.drawable.ic_product),
    TRIPS("trips", R.string.trips_title, R.drawable.ic_trip),
    REMINDERS("reminders", R.string.reminders_title, R.drawable.ic_bell),
    STATISTICS("statistics", R.string.statistics_title, R.drawable.ic_chart),
    VAULT("vault", R.string.vault_title, R.drawable.ic_vault),
    STORAGE("storage", R.string.storage_title, R.drawable.ic_storage),
}
