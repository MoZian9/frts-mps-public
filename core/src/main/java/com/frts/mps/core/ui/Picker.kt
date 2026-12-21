package com.frts.mps.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frts.mps.core.i18n.Str

/** One long list, searchable, used for genres and languages so nothing is typed by hand. */
@Composable
fun PickerDialog(
    title: String,
    options: List<String>,
    selected: String?,
    arabic: Boolean,
    allowNone: Boolean = false,
    onPick: (String?) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(query) {
        if (query.isBlank()) options else options.filter { it.contains(query, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(Str.search.of(arabic)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    if (allowNone) {
                        item {
                            Text(
                                Str.none.of(arabic),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(null); onClose() }
                                    .padding(vertical = 12.dp),
                                color = Palette.InkSoft
                            )
                        }
                    }
                    items(shown) { option ->
                        Text(
                            option,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(option); onClose() }
                                .padding(vertical = 12.dp),
                            fontWeight = if (option == selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (option == selected) Palette.Green else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(Str.close.of(arabic)) } }
    )
}
