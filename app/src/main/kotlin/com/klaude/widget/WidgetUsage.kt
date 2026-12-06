package com.klaude.widget

import com.klaude.resetLabel
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.UsageSnapshot
import java.time.Instant

// This is the only usage model consumed by the RemoteViews renderer.
internal class WidgetUsage private constructor(val session: Meter, val weekly: Meter, val imported: Boolean) {
    data class Meter(val text: String, val percent: Int, val reset: String)

    companion object {
        fun from(snapshot: UsageSnapshot, now: Instant, imported: Boolean = false): WidgetUsage {
            fun meter(period: QuotaPeriod, label: String): Meter {
                val window = snapshot.windows[period] ?: return Meter(label, 0, "Unavailable")
                val percent = window.usedPercent
                return Meter("$label · $percent%", percent, window.resetLabel(now))
            }
            // Only fixed product labels and validated numeric data cross to the launcher.
            return WidgetUsage(meter(QuotaPeriod.SESSION, "5h session"), meter(QuotaPeriod.WEEKLY, "7d weekly"), imported)
        }
    }
}
