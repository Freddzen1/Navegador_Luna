package io.github.edsuns.adfilter

import kotlinx.coroutines.flow.StateFlow

interface FilterViewModel {
    /**
     * [Filter.id]s with a download or installation currently in progress.
     */
    val activeDownloads: StateFlow<Set<String>>

    /**
     * Count of enabled filters (excluding custom filter).
     */
    val enabledFilterCount: StateFlow<Int>

    /**
     * All added filters.
     * [Filter.id] to [Filter]
     */
    val filters: StateFlow<Map<String, Filter>>
    fun updateFilterByFilterId(id: String, filter: Filter)
    fun updateFilters()

    /**
     * Add a new filter.
     * @param name the name of the filter
     * @param url the subscription url of the filter
     */
    fun addFilter(name: String, url: String): Filter

    /**
     * Remove specified filter.
     * @param id [Filter.id]
     */
    fun removeFilter(id: String)

    /**
     * Enable or disable specified filter with notification.
     * @param id [Filter.id]
     * @param enabled true to enable
     * @param post true to notify changes by [StateFlow]
     */
    fun setFilterEnabled(id: String, enabled: Boolean, post: Boolean = true)

    /**
     * Rename specified filter.
     * @param id [Filter.id]
     * @param name new name of the filter
     */
    fun renameFilter(id: String, name: String)

    /**
     * @return true if custom filter is enabled
     */
    fun isCustomFilterEnabled(): Boolean

    /**
     * Enable custom filter.
     */
    fun enableCustomFilter()

    /**
     * Disable custom filter.
     */
    fun disableCustomFilter()

    /**
     * Download or update filter.
     * @param id [Filter.id]
     */
    fun download(id: String)

    /** A list that ships with the app, already processed by the engine when it was built. */
    class Bundled(
        /** What the engine loads. */
        val processed: ByteArray,
        /** How many rules it holds. */
        val count: Int,
        /** Its regex rules, one per line: those are matched in Kotlin. */
        val regexRules: String,
    )

    /**
     * Install a list that ships with the app.
     * @param id [Filter.id]
     * @param date when that copy of the list was fetched
     * @param read reads it; called off the main thread
     */
    fun installBundled(id: String, date: Long, read: () -> Bundled)

    /**
     * Cancel download task.
     * @param id [Filter.id]
     */
    fun cancelDownload(id: String)
}