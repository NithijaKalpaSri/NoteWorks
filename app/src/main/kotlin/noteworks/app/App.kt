package noteworks.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import noteworks.core.FileItem
import noteworks.core.INBOX
import noteworks.core.isProject
import noteworks.core.nameOf
import noteworks.core.parentOf
import noteworks.core.stemOf
import noteworks.core.within

/** Sheets and dialogs that can open over any screen. */
sealed interface Overlay {
    data object Add : Overlay
    class FileMenu(val file: FileItem) : Overlay
    class FolderMenu(val path: String) : Overlay
    class PickFolder(val title: String, val options: List<String>, val pick: (String) -> Unit) : Overlay
    /** Options for one file on the Sort screen. [to] is "" while it stays in Inbox. */
    class SortMenu(val path: String, val to: String, val options: List<String>, val set: (String) -> Unit) : Overlay
    class Confirm(val title: String, val text: String, val ok: String, val run: () -> Unit) : Overlay
    class EditProject(val path: String?) : Overlay
    class Prompt(
        val title: String, val label: String, val ok: String, val value: String = "", val help: String? = null,
        val submit: (text: String, reply: (error: String?) -> Unit) -> Unit,
    ) : Overlay
}

@Composable
fun App(model: AppModel) {
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val context = LocalContext.current
    val show = { next: Overlay -> overlay = next }
    val screens = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) model.add(uris, model.target.ifEmpty { INBOX })
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(model::export) }

    LaunchedEffect(Unit) {
        for (m in model.messages) {
            val result = snackbar.showSnackbar(m.text, m.action, duration = if (m.action == null) SnackbarDuration.Short else SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) m.run()
        }
    }
    BackHandler(model.stack.size > 1 || model.selected.isNotEmpty()) { model.back() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        var depth by remember { mutableStateOf(model.stack.size) }
        AnimatedContent(
            targetState = model.stack.last(),
            transitionSpec = {
                val direction = if (model.stack.size >= depth) 1 else -1
                depth = model.stack.size
                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { direction * it / 12 }) togetherWith fadeOut(tween(90))
            },
            label = "screen",
        ) { screen ->
            screens.SaveableStateProvider(screen) {
                val name = screen.substringAfter(':')
                when {
                    screen == HOME -> HomeScreen(model, show, export = { exporter.launch("NoteWorks.zip") })
                    screen == SEARCH -> SearchScreen(model, show)
                    screen == SORT -> SortScreen(model, show)
                    screen == TRASH -> TrashScreen(model, show)
                    screen.startsWith("note:") -> NoteScreen(model, name)
                    screen.startsWith("page:") -> PageScreen(model, name)
                    else -> FolderScreen(model, name, show)
                }
            }
        }
        Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), Alignment.BottomCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedVisibility(model.busy != null) {
                    Surface(Modifier.padding(16.dp), shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface) {
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 2.dp)
                            Text(remember(model.busy != null) { model.busy }.orEmpty())
                        }
                    }
                }
                // Sits above the Add button on the screens that have one.
                val overButton = model.stack.last().startsWith("folder:") && model.selected.isEmpty()
                SnackbarHost(snackbar, Modifier.padding(bottom = if (overButton) 76.dp else 0.dp))
            }
        }
    }

    val close = { overlay = null }
    when (val o = overlay) {
        null -> {}
        Overlay.Add -> AddSheet(model, close, show) { picker.launch(arrayOf("*/*")) }
        is Overlay.FileMenu -> FileSheet(model, o.file, close, show)
        is Overlay.FolderMenu -> FolderSheet(model, o.path, close, show)
        is Overlay.PickFolder -> Sheet(o.title, close) { hide ->
            LazyColumn {
                items(o.options) { path ->
                    val depthOf = path.count { it == '/' }
                    SheetRow(if (path == INBOX) R.drawable.ic_inbox else if (isProject(path)) R.drawable.ic_project else R.drawable.ic_folder, nameOf(path), Modifier.padding(start = (depthOf * 20).dp), if (path == INBOX) null else folderTint(path)) {
                        hide(); o.pick(path)
                    }
                }
            }
        }
        is Overlay.SortMenu -> Sheet(stemOf(o.path), close) { hide ->
            SheetRow(R.drawable.ic_move, if (o.to.isEmpty()) "Move to" else "Change where it goes") { show(Overlay.PickFolder("Move ${stemOf(o.path)} to", o.options, o.set)) }
            if (o.to.isNotEmpty()) SheetRow(R.drawable.ic_inbox, "Leave in Inbox") { hide(); o.set("") }
            SheetRow(R.drawable.ic_open, "Open file") { hide(); model.open(o.path, context) }
        }
        is Overlay.Confirm -> AlertDialog(
            onDismissRequest = close,
            title = { Text(o.title) },
            text = { Text(o.text) },
            confirmButton = { TextButton({ close(); o.run() }) { Text(o.ok, color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(close) { Text("Cancel") } },
        )
        is Overlay.Prompt -> PromptDialog(o, close)
        is Overlay.EditProject -> ProjectDialog(model, o, close)
    }
}

@Composable
private fun PromptDialog(o: Overlay.Prompt, close: () -> Unit) {
    var value by remember(o) { mutableStateOf(TextFieldValue(o.value, TextRange(0, o.value.length))) }
    var error by remember(o) { mutableStateOf<String?>(null) }
    var waiting by remember(o) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val submit = {
        if (!waiting) {
            waiting = true
            o.submit(value.text.trim()) { waiting = false; error = it; if (it == null) close() }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(o.title) },
        text = {
            OutlinedTextField(
                value, { value = it; error = null }, Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(o.label) }, singleLine = true, isError = error != null,
                supportingText = (error ?: o.help)?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { submit() },
            )
            LaunchedEffect(o) { focus.requestFocus() }
        },
        confirmButton = { TextButton({ submit() }, enabled = !waiting) { Text(o.ok) } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun ProjectDialog(model: AppModel, o: Overlay.EditProject, close: () -> Unit) {
    var name by remember(o) { mutableStateOf(o.path?.let(::nameOf).orEmpty()) }
    var about by remember(o) { mutableStateOf(o.path?.let { model.view?.folder?.get(it)?.about }.orEmpty()) }
    var error by remember(o) { mutableStateOf<String?>(null) }
    var waiting by remember(o) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (o.path == null) "New project" else "Edit project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it; error = null }, Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text("Name") }, singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    about, { about = it.take(300) }, Modifier.fillMaxWidth(),
                    label = { Text("Description (optional)") }, minLines = 2, maxLines = 4,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                )
            }
            LaunchedEffect(o) { if (o.path == null) focus.requestFocus() }
        },
        confirmButton = {
            TextButton({ waiting = true; model.saveProject(o.path, name.trim(), about) { waiting = false; error = it; if (it == null) close() } }, enabled = !waiting) {
                Text(if (o.path == null) "Create" else "Save")
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

/* ---- Bottom sheets ---- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, close: () -> Unit, content: @Composable (hide: () -> Unit) -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState()) {
        Text(title, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        content(close)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SheetRow(icon: Int, text: String, modifier: Modifier = Modifier, tint: Tint? = null, danger: Boolean = false, click: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = click).then(modifier).padding(horizontal = 24.dp, vertical = 10.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint?.back ?: if (danger) scheme.errorContainer else scheme.secondaryContainer), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint?.front ?: if (danger) scheme.onErrorContainer else scheme.onSecondaryContainer)
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (danger) scheme.error else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Folders are always made inside the open project or folder. */
fun newFolderPrompt(model: AppModel) = model.target.let { parent ->
    Overlay.Prompt("New folder", "Name", "Create", help = "Inside ${nameOf(parent)}") { name, reply ->
        model.change({ createFolder(parent, name) }, reply) { reply(null) }
    }
}

@Composable
private fun AddSheet(model: AppModel, close: () -> Unit, show: (Overlay) -> Unit, pick: () -> Unit) {
    val folder = model.target.ifEmpty { INBOX }
    val home = model.target.isEmpty()
    Sheet(if (home) "Add" else "Add to ${nameOf(folder)}", close) { hide ->
        if (home) SheetRow(R.drawable.ic_project, "New project") { show(Overlay.EditProject(null)) }
        else if (folder != INBOX) SheetRow(R.drawable.ic_folder_add, "New folder") { show(newFolderPrompt(model)) }
        SheetRow(R.drawable.ic_file, "Files from this phone") { hide(); pick() }
        SheetRow(R.drawable.ic_note, "New note") {
            show(Overlay.Prompt("New note", "Title", "Create") { title, reply ->
                model.run({ createNote(folder, title) }, reply) { reply(null); model.go("note:$it") }
            })
        }
    }
}

fun moveOverlay(model: AppModel, paths: List<String>): Overlay {
    val from = paths.mapTo(HashSet()) { parentOf(it) }
    val folders = model.view!!.snap.folders.map { it.path }.filter { from.size > 1 || it !in from }
    return Overlay.PickFolder("Move to", folders) { model.move(paths, it) }
}

@Composable
private fun FileSheet(model: AppModel, file: FileItem, close: () -> Unit, show: (Overlay) -> Unit) {
    val context = LocalContext.current
    Sheet(stemOf(file.path), close) { hide ->
        SheetRow(R.drawable.ic_share, "Share") { hide(); context.share(listOf(file.path)) }
        SheetRow(R.drawable.ic_open, "Open in another app") { hide(); if (!context.openElsewhere(file.path)) model.say("No app on this phone can open this file.") }
        SheetRow(R.drawable.ic_move, "Move") { show(moveOverlay(model, listOf(file.path))) }
        SheetRow(R.drawable.ic_edit, "Rename") {
            val ext = nameOf(file.path).removePrefix(stemOf(file.path))
            show(Overlay.Prompt("Rename file", "Name", "Rename", stemOf(file.path)) { name, reply ->
                model.change({ rename(file.path, if (name.isEmpty()) "" else name + ext) }, reply) { reply(null) }
            })
        }
        SheetRow(R.drawable.ic_trash, "Move to trash", danger = true) { hide(); model.trash(listOf(file.path)) }
    }
}

@Composable
private fun FolderSheet(model: AppModel, path: String, close: () -> Unit, show: (Overlay) -> Unit) {
    // After a change the open folder may have a new path, so go back to a screen that still exists.
    val leave = { if (model.stack.last() == folderScreen(path)) model.back() }
    Sheet(nameOf(path), close) { hide ->
        SheetRow(R.drawable.ic_tag, "Keywords for sorting") {
            val words = model.view?.folder?.get(path)?.keywords.orEmpty()
            show(Overlay.Prompt("Keywords", "Separated by commas", "Save", words.joinToString(", "), "Files with these words in their name are suggested for ${nameOf(path)}.") { text, reply ->
                model.change({ setKeywords(path, text.split(',')) }, reply) { reply(null) }
            })
        }
        if (isProject(path)) SheetRow(R.drawable.ic_edit, "Edit name and description") { show(Overlay.EditProject(path)) }
        else SheetRow(R.drawable.ic_edit, "Rename") {
            show(Overlay.Prompt("Rename folder", "Name", "Rename", nameOf(path)) { name, reply ->
                model.change({ rename(path, name) }, reply) { next -> reply(null); if (next != path && model.stack.last() == folderScreen(path)) { model.back(); model.go(folderScreen(next)) } }
            })
        }
        if (!isProject(path)) SheetRow(R.drawable.ic_move, "Move") {
            val options = model.view!!.snap.folders.map { it.path }.filter { !within(it, path) && !within(it, INBOX) }
            show(Overlay.PickFolder("Move ${nameOf(path)} to", options.filter { it != parentOf(path) }) { leave(); model.move(listOf(path), it) })
        }
        SheetRow(R.drawable.ic_trash, "Move to trash", danger = true) { hide(); leave(); model.trash(listOf(path)) }
    }
}
