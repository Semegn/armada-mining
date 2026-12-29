package com.armadamining.app.screens

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.armadamining.app.AppState
import com.armadamining.app.ui.C
import com.armadamining.app.ui.Cell
import com.armadamining.app.ui.Cells
import com.armadamining.app.ui.Col
import com.armadamining.app.ui.DateField
import com.armadamining.app.ui.ErrorBox
import com.armadamining.app.ui.FormTitle
import com.armadamining.app.ui.Grid
import com.armadamining.app.ui.LocalWide
import com.armadamining.app.ui.Look
import com.armadamining.app.ui.NotesField
import com.armadamining.app.ui.NumberField
import com.armadamining.app.ui.PageTitleRow
import com.armadamining.app.ui.PushButton
import com.armadamining.app.ui.SelectField
import com.armadamining.app.ui.TextField
import com.armadamining.app.ui.VSpace
import com.armadamining.app.ui.rememberTable
import com.armadamining.app.ui.table
import com.armadamining.core.CATEGORIES
import com.armadamining.core.CREDIT_CATEGORIES
import com.armadamining.core.InvalidDateException
import com.armadamining.core.Js
import com.armadamining.core.date
import com.armadamining.core.fmtETB
import com.armadamining.core.fmtNum
import com.armadamining.core.id
import com.armadamining.core.isPrimarySite
import com.armadamining.core.number
import com.armadamining.core.plus
import com.armadamining.core.primaryCategories
import com.armadamining.core.rowOf
import com.armadamining.core.shown
import com.armadamining.core.sumOf
import com.armadamining.core.text
import com.armadamining.core.todayISO
import com.armadamining.core.truthy
import com.armadamining.core.weekStart
import kotlinx.coroutines.launch
import com.armadamining.core.Row as Record

private data class EntryForm(
    val category: String, val date: String = todayISO(), val amount: String = "", val type: String = "expense", val paidBy: String = "",
    val notes: String = "", val grams: String = "", val barrels: String = "", val hours: String = "",
) {
    val isGoldSale get() = type == "credit" && category == "Gold Sale"
    val isFuel get() = type == "expense" && category == "Fuel"
    val isMachineRental get() = type == "expense" && category == "Machine Rental"
}

/** Money in and out, for both kinds of site. It lists real entries only, never balance resets. */
@Composable
fun Statement(app: AppState) {
    val t = app::t
    val transactions = app.data.transactions
    val profile = app.profile ?: return
    val expenses = if (isPrimarySite(app.site)) primaryCategories(app.data.inputs?.truthy("excavator_on") == true) else CATEGORIES
    val state = remember { FormState { EntryForm(expenses[0]) } }
    // Only the super admin can change or delete statement entries (same rule as the database).
    val canEdit = app.isSuperAdmin
    val list = rememberLazyListState()
    LaunchedEffect(state.editing) { if (state.editing != null) list.animateScrollToItem(1) }

    fun startEdit(tx: Record) = state.edit(tx, EntryForm(
        tx.text("category") ?: "", tx.date ?: "", tx.shown("amount"), tx.text("type") ?: "", tx.text("paid_by") ?: "",
        tx.text("notes") ?: "", tx.shown("gold_grams_sold"), tx.shown("fuel_barrels_topped_up"), tx.shown("machine_hrs_topped_up"),
    ))

    fun save() = app.scope.launch {
        val form = state.form
        val editing = state.editing
        state.error = ""
        // A Fuel purchase without barrels adds nothing to the fuel stock; make sure that's intended.
        if (form.isFuel && !(Js.number(form.barrels) > 0) && !app.dialogs.confirm(t("tx.noBarrelsConfirm"))) return@launch
        val week = try { weekStart(form.date) } catch (_: InvalidDateException) {
            // Without a date the website stays on "Saving…" as well.
            state.saving = true
            return@launch
        }
        fun amountIf(wanted: Boolean, value: String) = if (wanted && value.isNotEmpty()) Js.number(value) else null
        val fields = rowOf(
            "date" to form.date, "week_start" to week, "amount" to Js.number(form.amount), "type" to form.type, "category" to form.category,
            "paid_by" to form.paidBy.ifEmpty { null }, "notes" to form.notes.ifEmpty { null },
            "gold_grams_sold" to amountIf(form.isGoldSale, form.grams),
            "fuel_barrels_topped_up" to amountIf(form.isFuel, form.barrels),
            "machine_hrs_topped_up" to amountIf(form.isMachineRental, form.hours),
        )
        // An edit changes only this one entry and keeps who originally entered it.
        val done = if (editing != null) state.change(app, "transactions", editing, fields)
        else state.add { app.db.insert("transactions", rowOf("site_id" to app.site?.id, "entered_by" to profile.id) + fields) }
        if (done) {
            state.close()
            app.refresh()
        }
    }

    fun delete() = app.scope.launch {
        val e = state.editing ?: return@launch
        if (state.delete(app, "transactions", "${t("tx.confirmDelete")}\n${e.date} · ${e.text("category")} · ${fmtETB(e["amount"])} ETB")) app.refresh()
    }

    val rows = rememberTable(
        listOf(Col(t("tx.colDate")), Col(t("tx.colCategory")), Col(t("tx.colType")), Col(t("tx.colAmount"), true), Col(t("tx.colPaidBy")), Col(t("tx.colNotes"))),
        transactions, t("tx.noTx"), canEdit, app.language,
    ) { tx ->
        val expense = tx.text("type") == "expense"
        listOf(
            date(tx.date ?: "", if (canEdit) t("edit.edit") else null) { startEdit(tx) },
            category(tx),
            if (expense) tag(t("tx.expense"), C.red50, C.red700) else tag(t("tx.credit"), C.emerald50, C.emerald700),
            text("${if (expense) "−" else "+"}${fmtETB(tx["amount"])}", if (expense) C.red700 else C.emerald700, FontWeight.Medium, right = true),
            text(tx.text("paid_by")?.ifEmpty { null } ?: "—", C.stone500),
            text(tx.text("notes")?.ifEmpty { null } ?: "—", C.stone500),
        )
    }
    val sideways = rememberScrollState()

    Page(list) { width ->
        item {
            val spent = fmtETB(sumOf(transactions.filter { it.text("type") == "expense" }, "amount"))
            val received = fmtETB(sumOf(transactions.filter { it.text("type") == "credit" }, "amount"))
            PageTitleRow(t("tx.title"), "${transactions.size} ${t("status.transactions")} · Expense $spent · Credit $received ETB") {
                PushButton(if (state.open) t("tx.cancel") else t("tx.newTx"), Look.new) { state.toggle() }
            }
            VSpace(16)
        }
        if (state.open) item {
            val form = state.form
            val known = if (form.type == "credit") CREDIT_CATEGORIES else expenses
            // Keep an older entry's category selectable when editing, even if it is no longer in the list.
            val categories = if (form.category in known) known else known + form.category
            FormCard {
                state.editing?.let { FormTitle("${t("tx.editing")} ${it.date}") }
                Grid(if (LocalWide.current.sm) 2 else 1, 12, listOfNotNull(
                    { DateField(t("tx.date"), form.date) { state.form = form.copy(date = it) } },
                    {
                        SelectField(t("tx.type"), form.type, listOf("expense" to t("tx.expenseDebit"), "credit" to t("tx.creditIncome"))) {
                            state.form = form.copy(type = it, category = if (it == "credit") "Gold Sale" else expenses[0], grams = "")
                        }
                    },
                    { NumberField(t("tx.amount"), form.amount) { state.form = form.copy(amount = it) } },
                    { SelectField(t("tx.category"), form.category, categories.map { it to it }) { state.form = form.copy(category = it) } },
                    if (form.isGoldSale) ({ NumberField(t("tx.gramsSold"), form.grams) { state.form = form.copy(grams = it) } }) else null,
                    if (form.isFuel) ({ NumberField(t("tx.barrelsReceived"), form.barrels) { state.form = form.copy(barrels = it) } }) else null,
                    if (form.isMachineRental) ({ NumberField(t("tx.hrsAdded"), form.hours) { state.form = form.copy(hours = it) } }) else null,
                    { TextField(t("tx.paidBy"), form.paidBy) { state.form = form.copy(paidBy = it) } },
                ))
                VSpace(12)
                NotesField(t("tx.notes"), form.notes) { state.form = form.copy(notes = it) }
                ErrorBox(state.error)
                VSpace(12)
                FormButtons(app, state, t("tx.saving"), t("tx.saveTx"), ::save, ::delete, ready = form.amount.isNotEmpty())
            }
            VSpace(16)
        }
        table(rows, width, sideways)
    }
}

/** The category, with the grams, barrels or hours that came with it. */
private fun Cells.category(tx: Record): Cell {
    val name = tx.text("category") ?: ""
    val (extra, color) = when {
        name == "Gold Sale" && tx.number("gold_grams_sold") > 0 -> "(${fmtNum(tx["gold_grams_sold"], 1)}g)" to C.amber700
        name == "Fuel" && tx.number("fuel_barrels_topped_up") > 0 -> "(+${fmtNum(tx["fuel_barrels_topped_up"], 0)} bbl)" to C.blue700
        name == "Machine Rental" && tx.number("machine_hrs_topped_up") > 0 -> "(+${fmtNum(tx["machine_hrs_topped_up"], 0)} hrs)" to C.violet700
        else -> "" to Color.Unspecified
    }
    if (extra.isEmpty()) return text(name)
    return mixed(name, extra, buildAnnotatedString {
        append(name)
        withStyle(SpanStyle(color, 10.sp)) { append(" $extra") }
    })
}
