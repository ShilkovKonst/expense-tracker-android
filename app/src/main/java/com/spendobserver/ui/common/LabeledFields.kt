package com.spendobserver.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.spendobserver.domain.text.limitedEdit

/**
 * An [OutlinedTextField] whose [label] always sits on the border — even
 * while the field is empty and unfocused — so the [placeholder] can show
 * inside it, matching fields that always hold a value (like the date).
 *
 * `labelPosition` only exists on the [androidx.compose.foundation.text.input.TextFieldState]
 * overload, so this keeps a state internally and syncs it both ways with
 * the plain [value]/[onValueChange] the rest of the form uses.
 *
 * Typing and pasting stop at [maxLength] chars (see [limitedEdit]).
 */
@Composable
fun AlwaysLabeledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    maxLength: Int,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    // What the field has sent out and not yet seen come back. With fast typing an
    // echo arrives after newer text is already in the field: applying it as an
    // outside change would erase the characters typed since.
    val sentValues = remember { mutableSetOf<String>() }
    // Outside → field: e.g. a stored value arriving after an async load.
    LaunchedEffect(value) {
        if (!sentValues.remove(value) && state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    // Field → outside: every edit the user makes.
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            sentValues += it
            currentOnValueChange(it)
        }
    }
    OutlinedTextField(
        state = state,
        inputTransformation = remember(maxLength) {
            InputTransformation {
                val typed = asCharSequence().toString()
                val limited = limitedEdit(originalText.toString(), typed, maxLength)
                if (limited != typed) replace(0, length, limited)
            }
        },
        labelPosition = TextFieldLabelPosition.Attached(alwaysMinimize = true),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * A bordered group whose [label] cuts into the top border — the same look
 * as a minimized [OutlinedTextField] label, for things that aren't a single
 * field (a record's part: its amount, tags, and remove button).
 *
 * An optional [action] (e.g. a "+" chip) cuts into the top border at the
 * other end, centered on the line.
 *
 * The cuts are faked by painting over the border with the page
 * [background] color, so this must sit directly on that background.
 */
@Composable
fun LabeledOutlinedBox(
    label: String,
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.background,
    /** Stretches the border to the height given, for a box whose [content] scrolls inside it. */
    fillHeight: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Top padding leaves room for what sticks out above the border: half the
    // label, or half the action's 48dp touch target (its visible 32dp chip
    // fits within the 16dp).
    Box(modifier = modifier.fillMaxWidth().padding(top = if (action != null) 16.dp else 8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .border(1.dp, MaterialTheme.colorScheme.outline, OutlinedTextFieldDefaults.shape)
                // 16dp start, like an OutlinedTextField's text, so content lines up with the fields above.
                // With an action, more top room so its touch target's lower half stays off the content.
                .padding(start = 16.dp, end = 12.dp, top = if (action != null) 24.dp else 16.dp, bottom = 12.dp),
            content = content,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .offset(x = 12.dp, y = (-8).dp)
                .background(background)
                .padding(horizontal = 4.dp),
        )
        if (action != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-12).dp, y = (-24).dp)
                    // Erase only a thin band of border behind the action, not its
                    // whole 48dp box, which would paint over the content below.
                    .drawBehind {
                        val band = 4.dp.toPx()
                        drawRect(
                            color = background,
                            topLeft = Offset(0f, size.height / 2 - band / 2),
                            size = Size(size.width, band),
                        )
                    }
                    .padding(horizontal = 4.dp),
            ) { action() }
        }
    }
}
