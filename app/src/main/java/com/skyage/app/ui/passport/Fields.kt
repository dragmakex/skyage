package com.skyage.app.ui.passport

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.ui.theme.Sky

/**
 * One line of a data page: the label on the left, its number flush right.
 *
 * Labels down one edge and numbers down the other is what a form does. Spreading cells across the
 * card instead leaves a hand's width of nothing between a label and the value it belongs to.
 */
@Composable
fun PassportField(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = Sky.TertiaryLabel,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = Sky.Label,
            textAlign = TextAlign.End,
        )
    }
}
