package com.baris.screenshotvault.feature.gallery

/**
 * Keeps a list still while an import runs. New images arrive at the front every moment, and showing each one at once
 * moves everything on screen.
 */
class HeldList<T> {
    private var items = emptyList<T>()
    private var key: Any? = null
    private var stale: List<T>? = null
    private var seen = 0

    /**
     * [live] is followed when not [hold]ing, until [fill] items are there, when something was removed, and after [key]
     * (the order or filter) changes, up to the first list that arrives for the new one.
     */
    fun update(live: List<T>, hold: Boolean, key: Any, fill: Int): List<T> {
        if (key != this.key) {
            if (this.key != null) stale = live
            this.key = key
        }
        val removed = live.size < seen
        seen = live.size
        if (!hold || removed || stale != null || items.size < fill) items = live
        if (stale != null && stale !== live) stale = null
        return items
    }

    /** The next update takes the list as it is then. */
    fun release() {
        items = emptyList()
    }
}
