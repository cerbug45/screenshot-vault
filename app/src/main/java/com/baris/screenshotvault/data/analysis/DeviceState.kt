package com.baris.screenshotvault.data.analysis

/** What the device can take at the moment. */
interface DeviceState {
    /** Heavy work has to wait until it has cooled down. */
    fun isTooHot(): Boolean

    /** How many images may be worked on at once. Asked again before each image, as the answer changes with heat and battery. */
    fun workers(pace: Pace): Int

    /** How many images may have their text read at once. Each one has a process of its own. */
    fun readers(pace: Pace): Int = 1
}

/** A process that reads text: the models, what they work with, and the open image. */
private const val ROOM_PER_READER = 200L * 1024 * 1024
private const val MOST_READERS = 4

/**
 * Each reader keeps about two cores busy, and only one at a time, so there may be somewhat more of them than half the cores
 * would suggest. Still one image at a time where the device is small, saves its battery or is told to take it easy.
 */
internal fun readersFor(pace: Pace, cores: Int, freeBytes: Long, isSmall: Boolean, isWarm: Boolean, isSaving: Boolean): Int {
    if (pace == Pace.SAVING || isSmall || isSaving) return 1
    val byCores = when {
        isWarm -> cores / 4
        pace == Pace.FAST -> cores / 2
        else -> (cores * 3 + 4) / 8
    }
    val byMemory = (freeBytes / ROOM_PER_READER - 1).coerceIn(1, MOST_READERS.toLong()).toInt()
    return minOf(byCores, byMemory).coerceIn(1, MOST_READERS)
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
