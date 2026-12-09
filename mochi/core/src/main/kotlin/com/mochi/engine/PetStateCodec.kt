package com.mochi.engine

import com.mochi.art.Json
import java.time.Instant
import java.time.LocalDate

/**
 * Serialises [PetState] to a small JSON document: timestamps, keys and counters only, never quota
 * credentials. Version 2 adds happiness and the subsystem clocks; version 3 adds the last session
 * level and its capture time (kept only to notice that usage is rising), the latest stretch of active
 * use and where Mochi rests. Older documents still load, so existing pets keep their history.
 */
object PetStateCodec {
    const val VERSION = 3

    fun encode(s: PetState): String {
        val o = LinkedHashMap<String, Any?>()
        o["v"] = VERSION
        o["met"] = s.met
        o["lastDirect"] = s.lastDirect?.toEpochMilli()
        o["focusSince"] = s.focusSince?.toEpochMilli()
        o["burstStart"] = s.burstStart?.toEpochMilli()
        o["burstCount"] = s.burstCount
        o["missingShownFor"] = s.missingShownFor?.toEpochMilli()
        o["cooldowns"] = s.cooldowns.mapValues { it.value.toEpochMilli() }
        o["rituals"] = s.rituals.mapValues { it.value.toString() }
        o["meters"] = s.meters.mapValues { (_, m) -> mapOf("band" to m.band, "window" to m.windowId) }
        o["active"] = s.active?.let { a ->
            mapOf("id" to a.id, "mood" to a.mood.name, "clip" to a.clip, "priority" to a.priority,
                "start" to a.startedAt.toEpochMilli(), "end" to a.expiresAt.toEpochMilli())
        }
        o["happiness"] = mapOf(
            "value" to s.happiness.value.toDouble(),
            "since" to s.happiness.since?.toEpochMilli(),
            "rewards" to s.happiness.lastReward.entries.associate { it.key.name to it.value.toEpochMilli() },
            "worn" to s.happiness.worn,
        )
        o["usage"] = s.lastUsage?.let { mapOf("window" to it.windowId, "level" to it.level, "at" to it.at.toEpochMilli()) }
        o["using"] = s.usingSpan?.let { mapOf("from" to it.from.toEpochMilli(), "until" to it.until.toEpochMilli()) }
        o["restX"] = s.restX.toDouble()
        o["lastActivity"] = s.lastActivity?.name
        o["lastWeather"] = s.lastWeather?.name
        o["musicSince"] = s.musicSince?.toEpochMilli()
        o["codingSince"] = s.codingSince?.toEpochMilli()
        o["idleSlot"] = s.idleSlot
        return write(o)
    }

    /** Decodes v1 or v2. Unknown clips or enum names are dropped rather than failing the whole load. */
    fun decode(text: String): PetState {
        val o = Json.parse(text) as Map<*, *>
        fun time(m: Map<*, *>, k: String) = (m[k] as? Double)?.let { Instant.ofEpochMilli(it.toLong()) }
        fun obj(k: String) = o[k] as? Map<*, *> ?: emptyMap<String, Any?>()
        val active = (o["active"] as? Map<*, *>)?.let { a ->
            val clip = a["clip"] as? String
            val mood = runCatching { Mood.valueOf(a["mood"] as String) }.getOrNull()
            if (clip == null || mood == null || clip !in Clips.all) null
            else Reaction(a["id"] as String, mood, clip, (a["priority"] as Double).toInt(),
                time(a, "start") ?: return@let null, time(a, "end") ?: return@let null)
        }
        val h = obj("happiness")
        val rewards = (h["rewards"] as? Map<*, *>)?.entries?.mapNotNull { (k, v) ->
            val r = Reward.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            r to Instant.ofEpochMilli((v as Double).toLong())
        }?.toMap() ?: emptyMap()
        return PetState(
            met = o["met"] as? Boolean ?: false,
            lastDirect = time(o, "lastDirect"),
            active = active,
            cooldowns = obj("cooldowns").entries.associate { (k, v) -> k as String to Instant.ofEpochMilli((v as Double).toLong()) },
            meters = obj("meters").entries.associate { (k, v) ->
                val m = v as Map<*, *>
                k as String to MeterMemory((m["window"] as? String)?.ifEmpty { null }, (m["band"] as Double).toInt())
            },
            rituals = obj("rituals").entries.associate { (k, v) -> k as String to LocalDate.parse(v as String) },
            focusSince = time(o, "focusSince"),
            burstStart = time(o, "burstStart"),
            burstCount = (o["burstCount"] as? Double)?.toInt() ?: 0,
            missingShownFor = time(o, "missingShownFor"),
            happiness = HappinessState(
                value = (h["value"] as? Double)?.toFloat() ?: Happiness.MAX,
                since = time(h, "since"),
                lastReward = rewards,
                worn = (h["worn"] as? Double)?.takeIf { it.isFinite() && it >= 0 } ?: 0.0,
            ),
            lastActivity = (o["lastActivity"] as? String)?.let { n -> Activity.entries.firstOrNull { it.name == n } },
            lastWeather = (o["lastWeather"] as? String)?.let { n -> WeatherKind.entries.firstOrNull { it.name == n } },
            musicSince = time(o, "musicSince"),
            codingSince = time(o, "codingSince"),
            idleSlot = (o["idleSlot"] as? Double)?.toLong(),
            lastUsage = (o["usage"] as? Map<*, *>)?.let { u ->
                val at = time(u, "at") ?: return@let null
                UsageMark(u["window"] as? String, (u["level"] as? Double)?.toInt() ?: return@let null, at)
            },
            usingSpan = (o["using"] as? Map<*, *>)?.let { u -> ActiveSpan(time(u, "from") ?: return@let null, time(u, "until") ?: return@let null) },
            restX = (o["restX"] as? Double)?.toFloat()?.takeIf { it in 0f..1f } ?: PetState.HOME_X,
        )
    }

    private fun write(v: Any?): String = when (v) {
        null -> "null"
        is Boolean, is Int, is Long -> v.toString()
        is Double -> if (v.isFinite()) v.toString() else "null"
        is String -> buildString {
            append('"')
            for (c in v) when {
                c == '"' -> append("\\\""); c == '\\' -> append("\\\\")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
            append('"')
        }
        is Map<*, *> -> v.entries.filter { it.value != null }
            .joinToString(",", "{", "}") { write(it.key.toString()) + ":" + write(it.value) }
        is List<*> -> v.joinToString(",", "[", "]") { write(it) }
        else -> error("Cannot encode ${v::class}")
    }
}
