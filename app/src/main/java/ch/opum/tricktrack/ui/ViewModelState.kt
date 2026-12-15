package ch.opum.tricktrack.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** A StateFlow that runs while a screen collects it, and five seconds longer (so a rotation doesn't restart it). */
fun <T> Flow<T>.whileShown(scope: CoroutineScope, initialValue: T): StateFlow<T> =
    stateIn(scope, SharingStarted.WhileSubscribed(5_000), initialValue)
