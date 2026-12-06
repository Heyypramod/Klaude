package com.mochi.android

import android.content.Context
import com.mochi.engine.PetState
import com.mochi.engine.PetStateCodec

/**
 * Persists the pet's own state (hearts, cooldowns, timestamps) in a private SharedPreferences file,
 * separate from any quota data or credentials, so pet data can be cleared on its own.
 * The codec reads both the v1 and v2 formats, so an update keeps the existing pet.
 */
class PetStore(context: Context, name: String = "mochi") {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun load(): PetState = runCatching { PetStateCodec.decode(prefs.getString(KEY, null) ?: return PetState()) }
        .getOrDefault(PetState())

    fun save(state: PetState) { prefs.edit().putString(KEY, PetStateCodec.encode(state)).apply() }

    fun clear() { prefs.edit().clear().apply() }

    private companion object { const val KEY = "state" }
}
