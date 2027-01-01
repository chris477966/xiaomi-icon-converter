package com.wikiglobal.iconconverter.ui

/**
 * Epoch gate for asynchronous icon picking. Only the newest request for the still-open picker may
 * report a failure or persist a manual choice; cancelling, switching source or reopening the picker
 * invalidates every earlier request.
 */
internal class PickerRequestGate {
    private val lock = Any()
    private var epoch = 0L

    fun begin(): Long = synchronized(lock) { ++epoch }

    fun invalidate() { synchronized(lock) { epoch++ } }

    fun isCurrent(token: Long): Boolean = synchronized(lock) { token == epoch }

    /** Runs [save] atomically with the staleness check, and only while [stillValid] holds. */
    fun commitIfCurrent(token: Long, stillValid: () -> Boolean = { true }, save: () -> Unit): Boolean = synchronized(lock) {
        if (token != epoch || !stillValid()) return false
        save()
        true
    }
}
