package com.baris.screenshotvault.core.premium

/** The places an ad can appear in: always the end of a screen that is about the app and not about someone's images. */
enum class AdPlacement { HOME, SEARCH, TOOLS }

/** What decides about ads at a moment. */
data class AdSituation(
    val isPremium: Boolean,
    /** When the app was installed. */
    val since: Long,
    val now: Long,
    val images: Int,
    val isImporting: Boolean,
)

/**
 * When ads are shown. There are banners at the end of three screens and, for who asks for it, a video that opens a premium
 * tool for a day. There are no full screen ads between screens: this app has no levels or chapters at whose end one would
 * not be in the way. The vault, the lock, a single image, its text and everything in settings never show any.
 */
object AdPolicy {
    /** Someone who has just come should get to know the app first. */
    const val GRACE_MS = 24 * 3_600_000L
    const val LEAST_IMAGES = 20

    /** Coming back to a screen within this time shows the same ad again instead of asking for another one. */
    const val KEEP_MS = 60_000L

    /** How long a video opens a tool, and how many can be watched in the same time. */
    const val REWARD_MS = 24 * 3_600_000L
    const val MOST_REWARDS = 3

    fun showsBanner(situation: AdSituation): Boolean {
        if (situation.isPremium || situation.isImporting) return false
        val age = situation.now - situation.since
        // A clock that was set back does not start the first day again.
        return age !in 0 until GRACE_MS && situation.images >= LEAST_IMAGES
    }

    /** [askedAt] is null if this place has not had an ad yet. */
    fun asksAgain(askedAt: Long?, failed: Boolean, now: Long): Boolean = askedAt == null || failed && now - askedAt !in 0 until KEEP_MS

    /** [watched] are the times at which videos were watched to the end. */
    fun offersReward(watched: List<Long>, now: Long): Boolean = watched.count { now - it in 0 until REWARD_MS } < MOST_REWARDS

    /** Whether what was opened until [until] still is. Longer than one reward it can only be if the clock was changed. */
    fun isOpen(until: Long?, now: Long): Boolean = until != null && until - now in 1..REWARD_MS
}
