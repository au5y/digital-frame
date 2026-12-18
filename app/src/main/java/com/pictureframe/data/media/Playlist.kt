package com.pictureframe.data.media

import com.pictureframe.data.settings.SlideOrder

/**
 * Ordered play queue. Shuffle plays every item once before reshuffling;
 * previous() walks back through what was already shown.
 */
class Playlist {
    private var order: MutableList<MediaItem> = mutableListOf()
    private var index = -1
    private var mode = SlideOrder.SHUFFLE

    val size get() = order.size

    fun rebuild(items: List<MediaItem>, mode: SlideOrder, current: MediaItem?) {
        val modeChanged = mode != this.mode
        this.mode = mode
        if (mode == SlideOrder.SHUFFLE) {
            val ids = items.mapTo(HashSet()) { it.id }
            val byId = items.associateBy { it.id }
            val played = if (modeChanged) emptyList()
            else order.take(index + 1).filter { it.id in ids }.map { byId.getValue(it.id) }
            val playedIds = played.mapTo(HashSet()) { it.id }
            order = (played + items.filter { it.id !in playedIds }.shuffled()).toMutableList()
            index = played.size - 1
        } else {
            order = items.sortedWith(comparator()).toMutableList()
            index = current?.let { cur ->
                val exact = order.indexOfFirst { it.id == cur.id }
                if (exact >= 0) exact else order.indexOfFirst { comparator().compare(it, cur) > 0 } - 1
            } ?: -1
            if (index < -1) index = order.size - 1 // current sorted after everything
        }
    }

    fun next(): MediaItem? {
        if (order.isEmpty()) return null
        index++
        if (index >= order.size) {
            if (mode == SlideOrder.SHUFFLE) {
                val last = order.lastOrNull()
                order.shuffle()
                if (order.size > 1 && order.first().id == last?.id) {
                    order.add(order.removeAt(0))
                }
            }
            index = 0
        }
        return order[index]
    }

    fun previous(): MediaItem? {
        if (order.isEmpty()) return null
        if (index > 0) index--
        return order.getOrNull(index)
    }

    fun peek(n: Int): List<MediaItem> {
        if (order.isEmpty()) return emptyList()
        return (1..n).mapNotNull { k ->
            val i = index + k
            if (i < order.size) order[i] else if (mode == SlideOrder.SHUFFLE) null else order[i % order.size]
        }.distinctBy { it.id }
    }

    private fun comparator(): Comparator<MediaItem> = when (mode) {
        SlideOrder.DATE -> compareBy<MediaItem> { it.modified }.thenBy { it.path }
        else -> compareBy { it.path }
    }
}
