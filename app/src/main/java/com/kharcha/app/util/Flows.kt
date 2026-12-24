package com.kharcha.app.util

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce

/**
 * Debounce that lets the first value through immediately (screens appear instantly) and only
 * coalesces later bursts, e.g. one recompute per inbox import instead of one per 250-row chunk.
 */
@OptIn(FlowPreview::class)
fun <T> Flow<T>.settle(ms: Long = 300): Flow<T> {
    var first = true
    return debounce { if (first) { first = false; 0L } else ms }
}
