package com.armadamining.app.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.CompletableDeferred

/** Questions and messages that wait for an answer, like the browser's confirm() and alert(). */
class Dialogs {
    class Ask(val message: String, val question: Boolean, val answer: CompletableDeferred<Boolean> = CompletableDeferred())

    var open by mutableStateOf<Ask?>(null)
        private set

    /** True when OK is pressed; false for Cancel, Back or a tap beside the question. */
    suspend fun confirm(message: String): Boolean = show(Ask(message, true))

    suspend fun alert(message: String) { show(Ask(message, false)) }

    private suspend fun show(ask: Ask): Boolean {
        open?.answer?.complete(false)
        open = ask
        return try { ask.answer.await() } finally { if (open === ask) open = null }
    }
}

@Composable
fun DialogHost(dialogs: Dialogs) {
    val ask = dialogs.open ?: return
    AlertDialog(
        onDismissRequest = { ask.answer.complete(false) },
        containerColor = Color.White,
        text = { Txt(ask.message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton({ ask.answer.complete(true) }) { Txt("OK", color = C.amber700, weight = FontWeight.SemiBold) } },
        dismissButton = if (!ask.question) null else ({ TextButton({ ask.answer.complete(false) }) { Txt("Cancel", color = C.stone600) } }),
    )
}
