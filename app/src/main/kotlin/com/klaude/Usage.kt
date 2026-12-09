package com.klaude

import android.content.Context
import com.klaude.usage.Provider
import com.klaude.usage.ProviderUsage
import com.klaude.usage.UsageSnapshot
import java.time.Instant

/** Claude's real usage, with its freshness. */
internal object Usage {
    @Suppress("UNUSED_PARAMETER")
    fun snapshot(context: Context, provider: Provider, now: Instant = Instant.now()): UsageSnapshot? = when (provider) {
        Provider.CLAUDE -> QuotaImport.read(context)
    }

    fun of(context: Context, provider: Provider, now: Instant = Instant.now()): ProviderUsage =
        ProviderUsage.of(provider, snapshot(context, provider, now), now)

    fun current(context: Context, now: Instant = Instant.now()): ProviderUsage = of(context, Provider.CLAUDE, now)
}
