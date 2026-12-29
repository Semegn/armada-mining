package com.armadamining.app

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Metres. A position at least this exact is used at once. */
private const val EXACT = 30f

/**
 * Where the phone is, or null when it can't tell. It asks the GPS and the phone's other sources at
 * the same time, takes the first exact answer, and after 20 seconds the best one so far.
 */
suspend fun currentPosition(context: Context): Location? {
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    var best: Location? = null
    withTimeoutOrNull(20_000) {
        channelFlow { manager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }.forEach { launch { send(ask(context, manager, it)) } } }
            .filterNotNull()
            .onEach { fix -> if (best.let { it == null || fix.accuracy < it.accuracy }) best = fix }
            .firstOrNull { it.accuracy <= EXACT }
    }
    return best
}

private suspend fun ask(context: Context, manager: LocationManager, provider: String): Location? = suspendCancellableCoroutine { waiting ->
    val signal = CancellationSignal()
    waiting.invokeOnCancellation { signal.cancel() }
    try {
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { if (waiting.isActive) waiting.resume(it) }
    } catch (_: SecurityException) {
        // The exact position was not allowed, only the approximate one.
        if (waiting.isActive) waiting.resume(null)
    }
}
