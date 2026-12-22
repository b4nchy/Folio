package app.folio.viewer.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.viewer.AppViewModel
import app.folio.viewer.data.DocFile

private const val MAX_LISTED = 6

/** Asks before deleting. Returns the function that starts it; [onDeleted] runs once the user has confirmed. */
@Composable
fun rememberDeleteFlow(vm: AppViewModel, onDeleted: () -> Unit = {}): (List<DocFile>) -> Unit {
    var asking by remember { mutableStateOf<List<DocFile>>(emptyList()) }
    var waiting by remember { mutableStateOf<List<DocFile>>(emptyList()) }

    fun confirmed(docs: List<DocFile>) {
        vm.delete(docs)
        onDeleted()
    }

    // Android 10 and older only.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) confirmed(waiting) else vm.deleteFailed = waiting
        waiting = emptyList()
    }

    val docs = asking
    if (docs.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { asking = emptyList() },
            icon = { Icon(Icons.Rounded.DeleteOutline, null) },
            iconContentColor = MaterialTheme.colorScheme.error,
            title = { Text(if (docs.size == 1) "Delete this file?" else "Delete ${docs.size} files?") },
            text = {
                if (docs.size == 1) {
                    Text("“${docs[0].name}” will be deleted from your phone. You can undo this for a few seconds, then it's gone for good.")
                } else {
                    Column {
                        // Name them: some may be ticked but out of sight behind a filter or search.
                        val listed = if (docs.size <= MAX_LISTED) docs else docs.take(MAX_LISTED - 1)
                        listed.forEach { Text("•  ${it.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (listed.size < docs.size) Text("and ${docs.size - listed.size} more")
                        Spacer(Modifier.height(16.dp))
                        Text("They will be deleted from your phone. You can undo this for a few seconds, then they're gone for good.")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        asking = emptyList()
                        if (vm.repo.needsWritePermission()) {
                            waiting = docs
                            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            confirmed(docs)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { asking = emptyList() }) { Text("Cancel") } },
        )
    }
    return { asking = it }
}

@Composable
fun DeleteMenuItem(onClick: () -> Unit) {
    val red = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        text = { Text("Delete") },
        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
        colors = MenuDefaults.itemColors(textColor = red, leadingIconColor = red),
        onClick = onClick,
    )
}
