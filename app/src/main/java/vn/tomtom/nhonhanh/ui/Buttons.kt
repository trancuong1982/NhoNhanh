package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// Ba kiểu nút dùng chung cho cả app: bo góc 12dp, chữ xuống dòng vẫn nằm giữa. Trùng tên với Material để mọi màn tự dùng bản này.
private val round = RoundedCornerShape(12.dp)
@Composable private fun Mid(row: RowScope, content: @Composable RowScope.() -> Unit) = ProvideTextStyle(LocalTextStyle.current.copy(textAlign = TextAlign.Center)) { row.content() }

@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = round, colors: ButtonColors = ButtonDefaults.buttonColors(), contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors, contentPadding = contentPadding) { Mid(this, content) }

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = round, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, shape, contentPadding = contentPadding) { Mid(this, content) }

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = round, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape, ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = edge(false), contentPadding = contentPadding) { Mid(this, content) }

// Chip: nền thẻ, viền mảnh; đang chọn thì nền nhấn và viền indigo để không chỉ dựa vào màu nền.
@Composable private fun edge(on: Boolean) = BorderStroke(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: @Composable (() -> Unit)? = null) =
    androidx.compose.material3.FilterChip(selected, onClick, label, modifier.heightIn(min = 40.dp), enabled, leadingIcon, shape = round,
        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, labelColor = MaterialTheme.colorScheme.onSurfaceVariant), border = edge(selected))

@Composable
fun AssistChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null) =
    androidx.compose.material3.AssistChip(onClick, label, modifier.heightIn(min = 40.dp), enabled, leadingIcon, trailingIcon, shape = round, colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = edge(false))

@Composable
fun SuggestionChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: @Composable (() -> Unit)? = null) =
    androidx.compose.material3.SuggestionChip(onClick, label, modifier.heightIn(min = 40.dp), enabled, icon, shape = round,
        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, labelColor = MaterialTheme.colorScheme.onSurface), border = edge(false))

@Composable
fun InputChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, trailingIcon: @Composable (() -> Unit)? = null) =
    androidx.compose.material3.InputChip(selected, onClick, label, modifier.heightIn(min = 40.dp), trailingIcon = trailingIcon, shape = round, border = edge(selected))

/** Ô tìm: nền thẻ, viền nhạt khi chưa gõ, viền và kính lúp indigo khi đang gõ. */
@Composable
fun findColors() = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant, focusedLeadingIconColor = MaterialTheme.colorScheme.primary)
