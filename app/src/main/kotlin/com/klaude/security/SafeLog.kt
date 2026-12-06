package com.klaude.security

import android.util.Log
import com.klaude.usage.Redact

/**
 * The only logging path. Messages pass through [Redact], and exceptions are reduced to their type:
 * exception messages can echo request bodies or file contents, so they are never logged.
 */
internal object SafeLog {
    private const val TAG = "Klaude"

    fun warn(what: String, error: Throwable? = null) {
        Log.w(TAG, Redact.text(if (error == null) what else "$what (${error.javaClass.simpleName})"))
    }
}
