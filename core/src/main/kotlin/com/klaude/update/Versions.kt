package com.klaude.update

/** Release versions as GitHub tags spell them: "v0.4.2", "0.4.2", "v0.1.0-test.1". */
object Versions {
    /** The numeric parts of [tag], or null if it isn't a version. A suffix after "-" or "+" is ignored. */
    fun parse(tag: String): List<Int>? {
        val core = tag.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        if (core.isEmpty() || parts.size > 4) return null
        return parts.map { part -> part.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    }

    /** True only when [latest] is a strictly higher version than [current]; anything unparsable is not newer. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parse(latest) ?: return false
        val b = parse(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
