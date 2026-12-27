package com.baris.screenshotvault.data.analysis

/** What the device can take at the moment. */
interface DeviceState {
    /** Heavy work has to wait until it has cooled down. */
    fun isTooHot(): Boolean

    /** How many images may be worked on at once. Asked again before each image, as the answer changes with heat and battery. */
    fun workers(pace: Pace): Int
}

/** An open image takes up to 24 MB, and reading it about as much again. */
private const val ROOM_PER_IMAGE = 160L * 1024 * 1024

/**
 * One image at a time unless there are cores and memory to spare and nothing speaks against it. The models themselves
 * are only in memory once, however many images are open.
 */
internal fun workersFor(pace: Pace, cores: Int, freeBytes: Long, isSmall: Boolean, isWarm: Boolean, isSaving: Boolean): Int {
    if (pace == Pace.SAVING || isSmall || isWarm || isSaving) return 1
    val byCores = if (pace == Pace.FAST) cores / 2 else cores / 4
    val byMemory = (freeBytes / ROOM_PER_IMAGE - 1).coerceIn(1, 4).toInt()
    return minOf(byCores, byMemory).coerceIn(1, 4)
}
