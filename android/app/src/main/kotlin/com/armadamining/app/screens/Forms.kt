package com.armadamining.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.armadamining.app.AppState
import com.armadamining.app.ui.ButtonRow
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.card
import com.armadamining.core.DbError
import com.armadamining.core.DbResult
import com.armadamining.core.Row
import com.armadamining.core.id
import com.armadamining.core.nowISO
import com.armadamining.core.plus
import com.armadamining.core.rowOf

/** What every entry form keeps: what is typed, the record being edited, and how saving goes. */
class FormState<F>(private val blank: () -> F) {
    var form by mutableStateOf(blank())
    var editing by mutableStateOf<Row?>(null)
        private set
    var open by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var error by mutableStateOf("")

    fun edit(record: Row, values: F) {
        error = ""
        editing = record
        form = values
        open = true
    }

    /** Closes the form and forgets what was typed. */
    fun close() {
        open = false
        editing = null
        error = ""
        form = blank()
    }

    fun toggle() = if (open) close() else open = true

    /** Runs one save, showing "Saving…" meanwhile. True when it worked; otherwise `error` says why not. */
    private suspend fun run(notSaved: String?, explain: (DbError) -> String = { it.message }, request: suspend () -> DbResult): Boolean {
        error = ""
        saving = true
        val result = request()
        saving = false
        val problem = result.error?.let(explain) ?: if (notSaved != null && result.nothingChanged) notSaved else return true
        error = problem
        return false
    }

    suspend fun add(request: suspend () -> DbResult): Boolean = run(null, request = request)

    /** Changes only this one record. The database answers with nothing when the person may not change it. */
    suspend fun change(app: AppState, table: String, record: Row, fields: Row): Boolean =
        run(app.t("edit.notSaved")) { app.db.update(table, record.id, fields + rowOf("updated_at" to nowISO())) }

    /** Asks first, then deletes the record being edited and closes the form. */
    suspend fun delete(app: AppState, table: String, question: String, explain: (DbError) -> String = { it.message }): Boolean {
        val record = editing ?: return false
        if (!app.dialogs.confirm(question)) return false
        val done = run(app.t("edit.notSaved"), explain) { app.db.delete(table, record.id) }
        if (done) close()
        return done
    }
}

@Composable
fun FormCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().card().padding(17.dp), content = content)

/** Save, Delete (super admin, while editing) and, where the form has no other way out, Cancel. */
@Composable
fun FormButtons(
    app: AppState, state: FormState<*>, saving: String, save: String, onSave: () -> Unit, onDelete: () -> Unit,
    ready: Boolean = true, onCancel: (() -> Unit)? = null,
) = ButtonRow {
    PushButton(if (state.saving) saving else if (state.editing != null) app.t("edit.saveChanges") else save, Look.save, enabled = !state.saving && ready, onClick = onSave)
    if (state.editing != null && app.isSuperAdmin) PushButton(app.t("edit.delete"), Look.delete, enabled = !state.saving, onClick = onDelete)
    if (onCancel != null) PushButton(app.t("common.cancel"), Look.cancel, onClick = onCancel)
}
