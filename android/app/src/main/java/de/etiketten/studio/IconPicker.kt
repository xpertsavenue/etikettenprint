package de.etiketten.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The own icons and all Material icons with one search field; [onPick] gets the new element's kind. */
@Composable
fun IconPickerDialog(onDismiss: () -> Unit, onPick: (Kind.Icon) -> Unit) {
    val ctx = LocalContext.current
    val names = remember { MaterialIcons.names(ctx) }
    var query by rememberSaveable { mutableStateOf("") }
    val own = remember(query) {
        IconKind.entries.filter { MaterialIcons.search(listOf("${it.title} ${it.name}"), query).isNotEmpty() }
    }
    val material = remember(query) { MaterialIcons.search(names, query) }
    val grid = rememberLazyGridState()
    LaunchedEffect(query) { grid.scrollToItem(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Icon wählen") },
        text = {
            Column {
                OutlinedTextField(
                    query, { query = it },
                    label = { Text("Icon suchen") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    supportingText = { Text("Material-Icons heißen englisch, z. B. „home“ oder „car“") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyVerticalGrid(
                    GridCells.Adaptive(64.dp),
                    state = grid,
                    modifier = Modifier.heightIn(max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    fun heading(title: String) = item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (own.isNotEmpty()) heading("Eigene")
                    items(own, key = { "own-${it.name}" }) { icon -> IconTile(icon.title, newIcon(icon), onPick) }
                    if (material.isNotEmpty()) heading("Material (${material.size})")
                    items(material, key = { it }) { name -> IconTile(name, newMaterialIcon(name), onPick) }
                    if (own.isEmpty() && material.isEmpty()) heading("Nichts gefunden, versuche ein anderes Wort")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/** A choice that shows the icon exactly as it gets printed. */
@Composable
private fun IconTile(title: String, kind: Kind.Icon, onPick: (Kind.Icon) -> Unit) {
    val bmp = remember(title) { Render.preview(kind, 10f, 10f, 10f) }
    ChoiceTile(title, bmp, 1f, small = true) { onPick(kind) }
}
