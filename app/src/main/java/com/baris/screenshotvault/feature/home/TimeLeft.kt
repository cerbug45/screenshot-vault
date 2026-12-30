package com.baris.screenshotvault.feature.home

/** Works out how long the rest will take from how fast images have been read lately. */
class TimeLeft(private val clock: () -> Long) {
    private val seen = ArrayDeque<Pair<Long, Int>>()

    /** In milliseconds. Null as long as too little is known, or if nothing waits. */
    fun after(done: Int, waiting: Int): Long? {
        val now = clock()
        // After a break the time before it says nothing, and a deleted image is not one that was unread.
        if (seen.isNotEmpty() && (done < seen.last().second || now - seen.last().first > BREAK_MS)) seen.clear()
        seen.addLast(now to done)
        while (seen.size > 2 && now - seen[1].first >= WINDOW_MS) seen.removeFirst()
        val (since, before) = seen.first()
        if (waiting <= 0 || now - since < LEAST_MS || done - before < LEAST_IMAGES) return null
        return (now - since) * waiting / (done - before)
    }

    private companion object {
        const val WINDOW_MS = 60_000L
        const val BREAK_MS = 60_000L
        const val LEAST_MS = 5_000L
        const val LEAST_IMAGES = 3
    }
}
