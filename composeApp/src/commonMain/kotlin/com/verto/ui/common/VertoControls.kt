package com.verto.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun VertoLineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    singleLine: Boolean = false,
    minLines: Int = 1,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val accent = when {
        isError -> MaterialTheme.colorScheme.error
        focused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
                .defaultMinSize(minHeight = if (singleLine) 54.dp else 76.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.42f), RoundedCornerShape(3.dp))
                .border(
                    width = if (focused || isError) 2.dp else 1.dp,
                    color = accent,
                    shape = RoundedCornerShape(3.dp),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = singleLine,
            minLines = minLines,
            interactionSource = interaction,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            decorationBox = { innerField ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    leading?.invoke()
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(placeholder, style = textStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        innerField()
                    }
                    trailing?.invoke(this)
                }
            },
        )
        if (supportingText != null) {
            Text(
                supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun VertoChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Secondary text after the label, set smaller, like the time on a reminder pill. */
    detail: String? = null,
    /** Drawn before the label, like a category's colour. */
    leading: (@Composable () -> Unit)? = null,
) {
    val textColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    FoldedSurface(
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        foldColor = if (selected) MaterialTheme.colorScheme.secondary else Color.Transparent,
        foldSize = if (selected) 8.dp else 0.dp,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        cornerRadius = 4.dp,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant),
        onClick = onClick,
        onClickLabel = if (detail == null) label else "$label $detail",
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            Text(label, style = MaterialTheme.typography.labelLarge, color = textColor)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = textColor)
        }
    }
}

@Composable
fun VertoCheck(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(48.dp)
            .semantics {
                toggleableState = ToggleableState(checked)
            }
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .background(Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(
                    if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
                    RoundedCornerShape(3.dp),
                )
                .border(
                    2.dp,
                    if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(3.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
fun VertoToggle(checked: Boolean, onToggle: () -> Unit, accent: Color, modifier: Modifier = Modifier) {
    val alignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        modifier
            .width(58.dp)
            .height(34.dp)
            .semantics { toggleableState = ToggleableState(checked) }
            .clickable(role = Role.Switch, onClick = onToggle)
            .border(2.dp, if (checked) accent else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
            .background(if (checked) accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(4.dp))
            .padding(5.dp),
        contentAlignment = alignment,
    ) {
        FoldedSurface(
            modifier = Modifier.size(width = 18.dp, height = 20.dp),
            foldColor = if (checked) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.outlineVariant,
            foldSize = 5.dp,
            color = if (checked) accent else MaterialTheme.colorScheme.outline,
            cornerRadius = 2.dp,
        ) {}
    }
}

@Composable
fun VertoPrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FoldedSurface(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 54.dp).semantics { if (!enabled) disabled() },
        foldColor = if (enabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
        foldSize = 11.dp,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        cornerRadius = 6.dp,
        onClick = if (enabled) onClick else null,
        onClickLabel = label,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The quieter sibling of [VertoPrimaryButton]: outline and fold only, for the second action on a screen. */
@Composable
fun VertoSecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FoldedSurface(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
        foldColor = MaterialTheme.colorScheme.primary,
        foldSize = 9.dp,
        color = Color.Transparent,
        cornerRadius = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        onClick = onClick,
        onClickLabel = label,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}
