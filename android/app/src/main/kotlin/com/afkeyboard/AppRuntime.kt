package com.afkeyboard

import com.afkeyboard.diagnostics.ProblemLog
import com.afkeyboard.dictation.Look
import com.afkeyboard.dictation.RecoveryState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory process state shared between [com.afkeyboard.bubble.BubbleService] and the app screens.
 * Nothing here is ever written to storage; everything disappears when the process ends.
 */
object AppRuntime {
    val problems = ProblemLog()

    private val _recovery = MutableStateFlow(RecoveryState())
    val recovery: StateFlow<RecoveryState> = _recovery.asStateFlow()

    @Volatile
    private var retryHandler: (((Look?) -> Unit) -> Unit)? = null

    @Volatile
    private var copyHandler: (() -> Boolean)? = null

    fun attach(
        onRetry: ((Look?) -> Unit) -> Unit,
        onCopy: () -> Boolean,
    ) {
        retryHandler = onRetry
        copyHandler = onCopy
    }

    fun detach() {
        retryHandler = null
        copyHandler = null
        _recovery.value = RecoveryState()
    }

    fun updateRecovery(state: RecoveryState) {
        _recovery.value = state
    }

    fun retryFromHome(onResult: (Look?) -> Unit): Boolean {
        val handler = retryHandler ?: return false
        handler(onResult)
        return true
    }

    fun copyLast(): Boolean = copyHandler?.invoke() ?: false
}
