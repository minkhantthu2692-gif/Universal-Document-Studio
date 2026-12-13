package com.universaldocumentstudio.app.spike.text

/** A half-open UTF-16 range of one visually indivisible text cluster. */
data class TextCluster(val start: Int, val end: Int) {
    init {
        require(start >= 0) { "start must be non-negative" }
        require(end > start) { "cluster must contain at least one code unit" }
    }

    val length: Int get() = end - start

    fun contains(offset: Int): Boolean = offset in start until end
}

/** Coarse script of a text run, used to show mixed Burmese/English editing behaviour. */
enum class TextScript { MYANMAR, LATIN, COMMON, OTHER }

data class ScriptRun(val start: Int, val end: Int, val script: TextScript) {
    init {
        require(start >= 0) { "start must be non-negative" }
        require(end > start) { "run must contain at least one code unit" }
    }

    val length: Int get() = end - start
}
