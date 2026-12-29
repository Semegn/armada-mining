package com.armadamining.app.ui

import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PLACEHOLDER = Color(0xFF9CA3AF)

fun Modifier.card(): Modifier = background(Color.White).border(1.dp, C.stone200)

@Composable
fun Gap(size: Int) = Spacer(Modifier.size(size.dp))

// ---- Buttons ---------------------------------------------------------------------------------

class ButtonLook(
    val bg: Color, val fg: Color, val border: Color?, val h: Int, val v: Int, val size: Int = 12,
    val disabledBg: Color = bg, val disabledAlpha: Float = 1f, val line: TextUnit = if (size == 12) 16.sp else 15.sp,
)

object Look {
    val save = ButtonLook(C.amber700, Color.White, null, 24, 8, disabledBg = C.stone400)
    val delete = ButtonLook(Color.Transparent, C.red700, C.red300, 24, 8, disabledAlpha = 0.5f)
    val cancel = ButtonLook(Color.Transparent, C.stone600, C.stone300, 24, 8)
    val edit = ButtonLook(Color.Transparent, C.stone600, C.stone300, 8, 4, 10, line = 16.sp)
    val small = ButtonLook(Color.Transparent, C.stone600, C.stone300, 12, 6, 10)
    val new = ButtonLook(C.stone900, Color.White, null, 16, 8)
}

@Composable
fun PushButton(text: String, look: ButtonLook, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val edge = if (look.border != null) 1 else 0
    Box(
        modifier
            .alpha(if (enabled) 1f else look.disabledAlpha)
            .background(if (enabled) look.bg else look.disabledBg)
            .then(if (look.border != null) Modifier.border(1.dp, look.border) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = (look.h + edge).dp, vertical = (look.v + edge).dp),
        contentAlignment = Alignment.Center,
    ) { Caps(text, color = look.fg, size = look.size, align = TextAlign.Center, line = look.line) }
}

/** Buttons side by side, going on to the next line when they don't fit. */
@Composable
fun ButtonRow(modifier: Modifier = Modifier, gap: Int = 12, align: Alignment.Vertical = Alignment.CenterVertically, content: @Composable () -> Unit) =
    FlowRow(modifier, Arrangement.spacedBy(gap.dp), Arrangement.spacedBy(gap.dp), itemVerticalAlignment = align) { content() }

// ---- Text and number fields --------------------------------------------------------------------

enum class Input { Text, Email, Password, Number }

private val NUMBER = Regex("""-?(\d+(\.\d+)?|\.\d+)([eE][+-]?\d+)?""")

/** What a browser's number field reports: the text, or nothing while it isn't a finished number. */
fun numberValue(text: String): String = if (NUMBER.matches(text) && text.toDouble().isFinite()) text else ""

/** Keeps only what can be part of a number, with a point as the decimal sign. */
private fun typedNumber(text: String): String = buildString {
    val comma = DecimalFormatSymbols.getInstance().decimalSeparator == ','
    text.forEach { c ->
        when {
            c.isDigit() -> append(Character.digit(c, 10))
            c in "+-eE." -> append(c)
            c == '٫' || (c == ',' && comma) -> append('.')
        }
    }
}

@Composable
fun TextInput(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(),
    kind: Input = Input.Text, placeholder: String = "", lines: Int = 1, underlined: Color? = null, textColor: Color = C.stone900,
    autofill: ContentType? = null, onEnter: (() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    // A half-typed number such as "12." stays visible although the form has no number yet.
    var typed by remember { mutableStateOf(value) }
    val shown = if (kind != Input.Number || numberValue(typed) != value) value else typed

    val frame = if (underlined == null) {
        Modifier.background(Color.White).border(1.dp, if (focused) C.amber700 else C.stone300).padding(horizontal = 13.dp, vertical = 9.dp)
    } else Modifier.bottomLine(if (focused) C.amber700 else underlined).padding(top = 2.dp, bottom = 3.dp)

    val field = @Composable {
        BasicTextField(
            value = shown,
            onValueChange = {
                if (kind == Input.Number) {
                    typed = typedNumber(it)
                    onChange(numberValue(typed))
                } else onChange(it)
            },
            modifier = modifier.semantics {
                contentDescription = label
                if (autofill != null) contentType = autofill
            },
            textStyle = textStyle(color = textColor),
            singleLine = lines == 1,
            minLines = lines,
            maxLines = if (lines == 1) 1 else 6,
            interactionSource = source,
            cursorBrush = SolidColor(C.stone900),
            visualTransformation = if (kind == Input.Password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                capitalization = if (kind == Input.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                autoCorrectEnabled = kind == Input.Text,
                keyboardType = when (kind) {
                    Input.Text -> KeyboardType.Text
                    Input.Email -> KeyboardType.Email
                    Input.Password -> KeyboardType.Password
                    Input.Number -> KeyboardType.Decimal
                },
                imeAction = when { lines > 1 -> ImeAction.Default; onEnter != null -> ImeAction.Go; else -> ImeAction.Next },
            ),
            keyboardActions = KeyboardActions(
                onGo = { onEnter?.invoke() },
                onNext = { if (!focus.moveFocus(FocusDirection.Next)) focus.clearFocus() },
            ),
            // The frame belongs to the field itself, so a tap anywhere inside it starts typing.
            decorationBox = { inner ->
                Box(frame, propagateMinConstraints = true) {
                    if (shown.isEmpty() && placeholder.isNotEmpty()) Txt(placeholder, color = PLACEHOLDER)
                    inner()
                }
            },
        )
    }
    if (kind == Input.Number) WithMinusKey(field) else field()
}

/** Number keyboards only offer a minus sign when asked to, and Compose doesn't ask. */
@Composable
private fun WithMinusKey(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    interceptor = { request, next ->
        next.startInputMethod(PlatformTextInputMethodRequest { info ->
            request.createInputConnection(info).also { info.inputType = info.inputType or InputType.TYPE_NUMBER_FLAG_SIGNED }
        })
    },
    content = content,
)

fun Modifier.bottomLine(color: Color, width: Dp = 1.dp): Modifier = drawBehindLine(color, width, top = false)
fun Modifier.topLine(color: Color, width: Dp = 1.dp): Modifier = drawBehindLine(color, width, top = true)

// ---- Dates, lists, tick boxes --------------------------------------------------------------------

/** A date as the phone writes it, for example 28/12/2026. */
private fun phoneDate(iso: String): String {
    val date = try { LocalDate.parse(iso) } catch (_: Exception) { return iso }
    val locale = Locale.getDefault()
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yyyyMMdd"), locale))
}

private fun pickDate(context: Context, value: String, max: String?, onChange: (String) -> Unit) {
    val start = try { LocalDate.parse(value) } catch (_: Exception) { LocalDate.now() }
    val dialog = DatePickerDialog(context, { _, y, m, d -> onChange(LocalDate.of(y, m + 1, d).toString()) }, start.year, start.monthValue - 1, start.dayOfMonth)
    dialog.setButton(DialogInterface.BUTTON_NEUTRAL, "Clear") { _, _ -> onChange("") }
    if (max != null) dialog.datePicker.maxDate = LocalDate.parse(max).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    dialog.show()
}

/** Opens Android's own calendar. An empty text means no date. */
@Composable
fun DateInput(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), max: String? = null) {
    val context = LocalContext.current
    Row(
        modifier.background(Color.White).border(1.dp, C.stone300)
            .clickable(role = Role.Button) { pickDate(context, value, max, onChange) }
            .semantics { contentDescription = label }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(phoneDate(value), Modifier.weight(1f).shrinkToFit())
        CalendarMark()
    }
}

@Composable
private fun CalendarMark() = Canvas(Modifier.size(14.dp)) {
    val w = 1.2.dp.toPx()
    val s = size.width
    drawRect(C.stone500, Offset(w / 2, s * 0.15f), androidx.compose.ui.geometry.Size(s - w, s * 0.85f - w / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    drawLine(C.stone500, Offset(0f, s * 0.42f), Offset(s, s * 0.42f), w)
    drawLine(C.stone500, Offset(s * 0.3f, 0f), Offset(s * 0.3f, s * 0.25f), w)
    drawLine(C.stone500, Offset(s * 0.7f, 0f), Offset(s * 0.7f, s * 0.25f), w)
}

@Composable
private fun DownArrow(color: Color) = Canvas(Modifier.size(10.dp)) {
    val w = 1.5.dp.toPx()
    drawLine(color, Offset(size.width * 0.1f, size.height * 0.3f), Offset(size.width / 2, size.height * 0.7f), w, StrokeCap.Round)
    drawLine(color, Offset(size.width / 2, size.height * 0.7f), Offset(size.width * 0.9f, size.height * 0.3f), w, StrokeCap.Round)
}

/** A list to choose one from. `options` are the stored value and the text shown for it. */
@Composable
fun Select(
    value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier.fillMaxWidth(), header: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val fg = if (header) C.stone100 else C.stone900
    val textSize = if (header) 12 else 14
    Box(modifier) {
        Row(
            (if (header) Modifier else Modifier.fillMaxWidth())
                .onSizeChanged { size = it }
                .background(if (header) C.stone800 else Color.White).border(1.dp, if (header) C.stone700 else C.stone300)
                .clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = label }
                .padding(horizontal = if (header) 9.dp else 13.dp, vertical = if (header) 5.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(options.firstOrNull { it.first == value }?.second ?: "", if (header) Modifier else Modifier.weight(1f), textSize, fg)
            Gap(6)
            DownArrow(if (header) C.stone100 else C.stone600)
        }
        val width = with(LocalDensity.current) { size.width.toDp() }
        DropdownMenu(open, { open = false }, Modifier.widthIn(min = width), containerColor = Color.White, shape = RectangleShape) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Txt(text, weight = if (id == value) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { open = false; if (id != value) onChange(id) },
                    modifier = if (id == value) Modifier.background(C.amber50) else Modifier,
                )
            }
        }
    }
}

@Composable
fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, align: Alignment.Vertical = Alignment.CenterVertically, gap: Int = 8, content: @Composable RowScope.() -> Unit) = Row(
    modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange), verticalAlignment = align,
) {
    Checkbox(checked, null, Modifier.size(20.dp), colors = CheckboxDefaults.colors(checkedColor = C.amber700, uncheckedColor = C.stone500))
    Gap(gap)
    content()
}

@Composable
fun RadioRow(selected: Boolean, onSelect: () -> Unit, text: String) = Row(
    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, null, Modifier.size(20.dp), colors = RadioButtonDefaults.colors(selectedColor = C.amber700, unselectedColor = C.stone500))
    Gap(8)
    Txt(text, color = C.stone700)
}

// ---- Fields with their label ------------------------------------------------------------------------

@Composable
fun Labelled(label: String, content: @Composable () -> Unit) = Column {
    Caps(label)
    Gap(4)
    content()
}

@Composable
fun TextField(label: String, value: String, placeholder: String = "", onChange: (String) -> Unit) =
    Labelled(label) { TextInput(value, onChange, label, placeholder = placeholder) }

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit) =
    Labelled(label) { TextInput(value, onChange, label, kind = Input.Number) }

@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit) =
    Labelled(label) { DateInput(value, onChange, label) }

@Composable
fun SelectField(label: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) =
    Labelled(label) { Select(value, options, onChange, label) }

@Composable
fun NotesField(label: String, value: String, placeholder: String = "", lines: Int = 2, onChange: (String) -> Unit) =
    Labelled(label) { TextInput(value, onChange, label, placeholder = placeholder, lines = lines) }

@Composable
fun ErrorBox(error: String, top: Int = 12) {
    if (error.isNotEmpty()) Txt(error, Modifier.padding(top = top.dp).fillMaxWidth().background(C.red50).border(1.dp, C.red200).padding(13.dp, 9.dp), 12, C.red700)
}

/** A boxed remark on a coloured background. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, bg: Color = C.amber50, border: Color = C.amber200, color: Color = C.amber800, size: Int = 12, h: Int = 12, v: Int = 8) =
    Txt(text, modifier.fillMaxWidth().background(bg).border(1.dp, border).padding((h + 1).dp, (v + 1).dp), size, color)

// ---- Layout --------------------------------------------------------------------------------------------

/** Equal columns with a gap between them, filled row by row. */
@Composable
fun Grid(columns: Int, gap: Int, cells: List<@Composable () -> Unit>) = Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
    cells.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
            row.forEach { cell -> Box(Modifier.weight(1f)) { cell() } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** The page's name and a line below it. */
@Composable
fun PageTitle(title: String, subtitle: String, modifier: Modifier = Modifier) = Column(modifier) {
    Caps(title)
    Txt(subtitle, color = C.stone600)
}

/** The page's name with something beside it at the right. */
@Composable
fun PageTitleRow(title: String, subtitle: String, side: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().shrinkToFit(), verticalAlignment = Alignment.CenterVertically) {
    PageTitle(title, subtitle, Modifier.weight(1f))
    Gap(8)
    Box(Modifier.width(IntrinsicSize.Max)) { side() }
}

@Composable
fun FormTitle(text: String) {
    Caps(text, color = C.amber800)
    Gap(12)
}

@Composable
fun Tag(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) =
    Txt(caps(text), modifier.background(bg).padding(horizontal = 6.dp, vertical = 2.dp), 10, fg, tracking = WIDER, line = 14.sp, softWrap = false)

@Composable
fun VSpace(height: Int) = Spacer(Modifier.height(height.dp).width(1.dp))
