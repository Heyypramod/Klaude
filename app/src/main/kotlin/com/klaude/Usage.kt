package com.klaude

import android.content.Context
import com.klaude.usage.Provider
import com.klaude.usage.ProviderUsage
import com.klaude.usage.UsageSnapshot
import java.time.Instant

/** The selected provider's real, imported usage, with its freshness. */
internal object Usage {
    fun snapshot(context: Context, provider: Provider, now: Instant = Instant.now()): UsageSnapshot? = when (provider) {
        Provider.CLAUDE -> QuotaImport.read(context)
        Provider.CODEX -> CodexImport.read(context, now)
    }

    fun of(context: Context, provider: Provider, now: Instant = Instant.now()): ProviderUsage =
        ProviderUsage.of(provider, snapshot(context, provider, now), now)

    fun current(context: Context, now: Instant = Instant.now()): ProviderUsage = of(context, Prefs.provider(context), now)
}
