package com.klaude.usage

import com.mochi.art.Json
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt

/**
 * Reads the answers of Claude's usage endpoints: the one behind claude.ai's own usage page and the
 * OAuth usage endpoint Claude Code uses. Both are unofficial for third-party apps and may change;
 * anything that does not parse is rejected, never guessed.
 *
 * Two shapes are accepted: the newer `limits` array (kind `session`, `weekly_all`, `weekly_scoped`)
 * and the flat `five_hour` / `seven_day` / `seven_day_<model>` objects. A window with no usage yet
 * has no reset time: that is 0% with "no current window", not missing data.
 */
object ClaudeLive {
    private val modelNames = mapOf("fable" to "Fable", "opus" to "Opus", "sonnet" to "Sonnet", "haiku" to "Haiku", "cowork" to "Cowork")

    fun parseUsage(text: String, now: Instant): UsageSnapshot {
        val root = Json.parse(text) as? Map<*, *> ?: throw IllegalArgumentException("Usage answer is not an object")
        var session: QuotaWindow? = null
        var weekly: QuotaWindow? = null
        val scoped = ArrayList<QuotaWindow>()

        (root["limits"] as? List<*>)?.forEach { item ->
            val o = item as? Map<*, *> ?: return@forEach
            when (o["kind"]) {
                "session" -> if (session == null) session = window(o, WindowLabels.SESSION, now)
                "weekly_all" -> if (weekly == null) weekly = window(o, WindowLabels.WEEKLY, now)
                "weekly_scoped" -> {
                    val scope = o["scope"] as? Map<*, *>
                    val name = ((scope?.get("model") as? Map<*, *>)?.get("display_name") as? String)?.takeIf { it.isNotBlank() }
                        ?: (scope?.get("name") as? String)?.takeIf { it.isNotBlank() } ?: "Model"
                    window(o, "$name · weekly", now)?.let { scoped += it }
                }
            }
        }
        fun flat(key: String, label: String) = (root[key] as? Map<*, *>)?.let { window(it, label, now) }
        if (session == null) session = flat("five_hour", WindowLabels.SESSION)
        if (weekly == null) weekly = flat("seven_day", WindowLabels.WEEKLY)
        if (scoped.isEmpty()) {
            for (key in root.keys.filterIsInstance<String>().sorted()) {
                if (!key.startsWith("seven_day_") || key == "seven_day_oauth_apps") continue
                val id = key.removePrefix("seven_day_")
                val name = modelNames[id] ?: id.replaceFirstChar { it.uppercase() }
                flat(key, "$name · weekly")?.let { scoped += it }
            }
        }
        // Fable first, as on claude.ai; then the rest by usage.
        scoped.sortWith(compareBy<QuotaWindow> { if (it.label.startsWith("Fable")) 0 else 1 }.thenByDescending { it.usedPercent })
        val windows = LinkedHashMap<QuotaPeriod, QuotaWindow>()
        session?.let { windows[QuotaPeriod.SESSION] = it }
        weekly?.let { windows[QuotaPeriod.WEEKLY] = it }
        require(windows.isNotEmpty() || scoped.isNotEmpty()) { "No limits in the answer" }
        return UsageSnapshot(windows, now, scoped)
    }

    /** One window, or null when it carries no percentage or its reset has already passed. */
    private fun window(o: Map<*, *>, label: String, now: Instant): QuotaWindow? {
        val pct = listOf("percent", "utilization").firstNotNullOfOrNull { o[it] as? Double } ?: return null
        require(pct.isFinite() && pct >= 0.0) { "Percentage out of range" }
        val reset = (o["resets_at"] as? String)?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
        if (reset != null && !reset.isAfter(now)) return null
        return QuotaWindow(label, pct.roundToInt().coerceIn(0, 100), reset)
    }

    /** The organisation to read: the first with a Claude plan or chat, else the first. */
    fun pickOrganization(text: String): Organization? {
        val list = Json.parse(text) as? List<*> ?: return null
        val orgs = list.mapNotNull { it as? Map<*, *> }
        val chosen = orgs.firstOrNull { o ->
            val caps = (o["capabilities"] as? List<*>)?.joinToString(" ") ?: ""
            "claude_max" in caps || "claude_pro" in caps || "chat" in caps
        } ?: orgs.firstOrNull() ?: return null
        val id = (chosen["uuid"] as? String)?.takeIf { ID.matches(it) } ?: return null
        return Organization(id, planName(chosen))
    }

    /** "default_claude_max_20x" -> "Max 20x"; capabilities ["claude_pro"] -> "Pro". */
    fun planName(org: Map<*, *>): String? {
        val tier = org["rate_limit_tier"] as? String ?: ""
        Regex("claude_max_(\\d+x)").find(tier)?.let { return "Max ${it.groupValues[1]}" }
        val caps = ((org["capabilities"] as? List<*>)?.joinToString(" ") ?: "") + " " + (org["organization_type"] as? String ?: "")
        return when {
            "claude_max" in caps -> "Max"
            "claude_pro" in caps -> "Pro"
            "team" in caps -> "Team"
            "enterprise" in caps -> "Enterprise"
            else -> null
        }
    }

    /** The plan from the OAuth profile answer (`{"organization": {...}}`). */
    fun profilePlan(text: String): String? =
        ((Json.parse(text) as? Map<*, *>)?.get("organization") as? Map<*, *>)?.let(::planName)

    data class Organization(val id: String, val plan: String?)

    /** Organisation ids go into a URL path: only UUID-like text is accepted. */
    private val ID = Regex("[A-Za-z0-9-]{8,64}")
}

/** status.claude.com's overall indicator: none, minor, major or critical, with its description. */
data class ServiceStatus(val indicator: String, val description: String, val incidents: List<String>, val at: Instant) {
    val ok: Boolean get() = indicator == "none"

    companion object {
        const val URL = "https://status.claude.com/api/v2/summary.json"

        fun parse(text: String, now: Instant): ServiceStatus {
            val root = Json.parse(text) as Map<*, *>
            val status = root["status"] as? Map<*, *>
            val indicator = (status?.get("indicator") as? String)?.takeIf { it in setOf("none", "minor", "major", "critical", "maintenance") } ?: "none"
            val incidents = (root["incidents"] as? List<*>).orEmpty().mapNotNull { ((it as? Map<*, *>)?.get("name") as? String)?.take(120) }
            return ServiceStatus(indicator, (status?.get("description") as? String)?.take(120) ?: "", incidents.take(3), now)
        }
    }
}
