package com.baris.screenshotvault.feature.premium

import android.content.Context
import com.baris.screenshotvault.core.premium.AdPolicy
import com.baris.screenshotvault.core.premium.PremiumFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Premium tools that were opened for a day by watching a video. */
object Unlocks {
    private val state = MutableStateFlow<Map<PremiumFeature, Long>>(emptyMap())

    /** Until when each one is open. */
    val until = state.asStateFlow()

    private fun store(context: Context) = context.getSharedPreferences("unlocks", Context.MODE_PRIVATE)

    fun reload(context: Context) {
        val store = store(context)
        state.value = PremiumFeature.entries.associateWith { store.getLong(it.name, 0) }.filterValues { it > 0 }
    }

    fun isOpen(feature: PremiumFeature, open: Map<PremiumFeature, Long> = state.value) = AdPolicy.isOpen(open[feature], System.currentTimeMillis())

    fun mayWatch(context: Context) = AdPolicy.offersReward(watched(context), System.currentTimeMillis())

    fun open(context: Context, feature: PremiumFeature) {
        val now = System.currentTimeMillis()
        store(context).edit()
            .putLong(feature.name, now + AdPolicy.REWARD_MS)
            .putString("watched", (watched(context) + now).takeLast(AdPolicy.MOST_REWARDS).joinToString(","))
            .apply()
        reload(context)
    }

    private fun watched(context: Context) = store(context).getString("watched", null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
}
