package noteworks.app

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import noteworks.core.FileItem
import noteworks.core.INBOX
import noteworks.core.extOf
import noteworks.core.isProject
import noteworks.core.nameOf
import noteworks.core.parentOf
import noteworks.core.stemOf

private const val RECENT = 25
private val FullWidth: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

@Composable
fun BarIcon(icon: Int, name: String, click: () -> Unit) = IconButton(click) { Icon(painterResource(icon), name) }

/* ---- Shared pieces ---- */

@Composable
private fun SectionTitle(text: String, action: String? = null, click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(text, Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (action != null) TextButton(click) { Text(action) }
    }
}

/** A folder in a list, the same shape as a file row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(path: String, open: () -> Unit, menu: () -> Unit) {
    val tint = folderTint(path)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .combinedClickable(onLongClickLabel = "Folder options", onLongClick = menu, onClick = open)
            .padding(start = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(tint.back), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_folder), "Folder", tint = tint.front)
        }
        Text(nameOf(path), Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BarIcon(R.drawable.ic_more, "Options for ${nameOf(path)}", menu)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(path: String, about: String, contents: String, open: () -> Unit, menu: () -> Unit) {
    val tint = folderTint(path)
    Surface(
        Modifier.clip(MaterialTheme.shapes.medium).combinedClickable(onLongClickLabel = "Project options", onLongClick = menu, onClick = open),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(tint.back), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_project), null, Modifier.size(26.dp), tint.front)
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(nameOf(path), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (about.isNotEmpty()) Text(about, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(contents, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BarIcon(R.drawable.ic_more, "Options for ${nameOf(path)}", menu)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(model: AppModel, file: FileItem, showFolder: Boolean, show: (Overlay) -> Unit, extract: String? = null) {
    val context = LocalContext.current
    val picking = model.selected.isNotEmpty()
    val picked = file.path in model.selected
    val toggle = { model.selected = if (picked) model.selected - file.path else model.selected + file.path }
    val back by animateColorAsState(if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "selection")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(back)
            .combinedClickable(onLongClickLabel = "Select", onLongClick = toggle) { if (picking) toggle() else model.open(file.path, context) }
            .semantics { if (picking) selected = picked }
            .padding(start = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileBadge(file.path, picked)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stemOf(file.path), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val about = remember(file, showFolder, extract) {
                val size = Formatter.formatShortFileSize(context, file.size)
                val date = DateUtils.formatDateTime(context, file.modified, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
                extract ?: if (showFolder) "${pretty(parentOf(file.path))} · $date" else "$date · $size"
            }
            Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (extract == null) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
        if (!picking) BarIcon(R.drawable.ic_more, "Options for ${stemOf(file.path)}") { show(Overlay.FileMenu(file)) } else Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun FileBadge(path: String, picked: Boolean = false) {
    val tint = fileTint(path)
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (picked) scheme.primary else tint.back), Alignment.Center) {
        when {
            picked -> Icon(painterResource(R.drawable.ic_check), "Selected", tint = scheme.onPrimary)
            extOf(path) == "md" -> Icon(painterResource(R.drawable.ic_note), "Note", tint = tint.front)
            extOf(path).isEmpty() -> Icon(painterResource(R.drawable.ic_file), "File", tint = tint.front)
            else -> Text(extOf(path).take(4).uppercase(), color = tint.front, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun Empty(icon: Int, title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(80.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(36.dp), MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun InboxCard(waiting: Int, open: () -> Unit, sort: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(open, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = if (waiting > 0) scheme.primaryContainer else scheme.surfaceContainer) {
        Row(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_inbox), null, Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text("Inbox", style = MaterialTheme.typography.titleLarge)
                Text(if (waiting > 0) "${count(waiting, "file")} to sort" else "Nothing to sort", style = MaterialTheme.typography.bodyMedium)
            }
            if (waiting > 0) Button(sort) { Text("Sort") }
        }
    }
}

@Composable
private fun AddButton(model: AppModel, show: (Overlay) -> Unit) {
    // The text/icon version of this button hides its label from screen readers.
    if (model.selected.isEmpty()) ExtendedFloatingActionButton({ show(Overlay.Add) }) {
        Icon(painterResource(R.drawable.ic_add), null)
        Spacer(Modifier.size(12.dp))
        Text("Add")
    }
}

/** The top bar while files are selected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(model: AppModel, visible: List<FileItem>, show: (Overlay) -> Unit) {
    val context = LocalContext.current
    val paths = model.selected.toList()
    TopAppBar(
        title = { Text("${paths.size} selected") },
        navigationIcon = { BarIcon(R.drawable.ic_close, "Clear selection") { model.selected = emptySet() } },
        actions = {
            if (paths.size < visible.size) TextButton({ model.selected = visible.mapTo(HashSet()) { it.path } }) { Text("All") }
            BarIcon(R.drawable.ic_share, "Share") { context.share(paths) }
            BarIcon(R.drawable.ic_move, "Move") { show(moveOverlay(model, paths)) }
            BarIcon(R.drawable.ic_trash, "Move to trash") { model.trash(paths) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TitleBar(title: String, model: AppModel, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    title = {
        Column {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    },
    navigationIcon = { BarIcon(R.drawable.ic_back, "Back") { model.back() } },
    actions = actions,
)

@Composable
private fun PaddingValues.plus(side: Int = 16, bottom: Int = 96): PaddingValues {
    val dir = LocalLayoutDirection.current
    return PaddingValues(calculateStartPadding(dir) + side.dp, calculateTopPadding(), calculateEndPadding(dir) + side.dp, calculateBottomPadding() + bottom.dp)
}

private fun LazyGridScope.folders(paths: List<String>, model: AppModel, show: (Overlay) -> Unit) =
    items(paths, key = { "d:$it" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "folder" }) { path ->
        FolderRow(path, { model.go(folderScreen(path)) }) { show(Overlay.FolderMenu(path)) }
    }

private fun LazyGridScope.files(list: List<FileItem>, model: AppModel, showFolder: Boolean, show: (Overlay) -> Unit) =
    items(list, key = { "f:${it.path}" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "file" }) { file ->
        FileRow(model, file, showFolder, show)
    }

/* ---- Screens ---- */

@Composable
fun HomeScreen(model: AppModel, show: (Overlay) -> Unit, export: () -> Unit) {
    val view = model.view
    val recent = remember(view) { view?.snap?.files.orEmpty().take(RECENT) }
    Scaffold(
        topBar = { if (model.selected.isNotEmpty()) SelectionBar(model, recent, show) },
        floatingActionButton = { AddButton(model, show) },
    ) { pad ->
        if (view == null) return@Scaffold
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = pad.plus(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item("title", FullWidth) {
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("NoteWorks", Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    HomeMenu(model, export)
                }
            }
            item("search", FullWidth) {
                Surface({ model.go(SEARCH) }, Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_search), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Search files and notes", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item("inbox", FullWidth) { InboxCard(view.inbox.size, { model.go(folderScreen(INBOX)) }) { model.go(SORT) } }
            item("projects", FullWidth) { SectionTitle("Projects", "New project") { show(Overlay.EditProject(null)) } }
            if (view.projects.isEmpty()) item("none", FullWidth) {
                Text("A project keeps everything about one subject together, with its own folders, files and notes.", Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Full width on a phone, side by side on a tablet.
            items(view.projects, key = { "p:${it.path}" }, span = { GridItemSpan(minOf(2, maxLineSpan)) }, contentType = { "project" }) {
                ProjectCard(it.path, it.about, view.contents(it.path), { model.go(folderScreen(it.path)) }) { show(Overlay.FolderMenu(it.path)) }
            }
            if (recent.isNotEmpty()) {
                item("recent", FullWidth) { SectionTitle("Recent") }
                files(recent, model, true, show)
            }
        }
    }
}

@Composable
private fun HomeMenu(model: AppModel, export: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        BarIcon(R.drawable.ic_more, "More") { open = true }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Trash") }, { open = false; model.go(TRASH) }, leadingIcon = { Icon(painterResource(R.drawable.ic_trash), null) })
            DropdownMenuItem({ Text("Export everything as zip") }, { open = false; export() }, leadingIcon = { Icon(painterResource(R.drawable.ic_export), null) })
        }
    }
}

@Composable
fun FolderScreen(model: AppModel, path: String, show: (Overlay) -> Unit) {
    val view = model.view
    val files = view?.filesIn?.get(path).orEmpty()
    Scaffold(
        topBar = {
            if (model.selected.isNotEmpty()) SelectionBar(model, files, show)
            else TitleBar(nameOf(path), model, pretty(parentOf(path)).takeIf { parentOf(path).isNotEmpty() }) {
                if (path == INBOX) { if (files.isNotEmpty()) FilledTonalButton({ model.go(SORT) }, Modifier.padding(end = 12.dp)) { Text("Sort") } }
                else {
                    BarIcon(R.drawable.ic_folder_add, "New folder") { show(newFolderPrompt(model)) }
                    BarIcon(R.drawable.ic_more, if (isProject(path)) "Project options" else "Folder options") { show(Overlay.FolderMenu(path)) }
                }
            }
        },
        floatingActionButton = { AddButton(model, show) },
    ) { pad ->
        if (view == null) return@Scaffold
        val subs = view.foldersIn[path].orEmpty().map { it.path }
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = pad.plus(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val about = view.folder[path]?.about.orEmpty()
            if (about.isNotEmpty()) item("about", FullWidth) {
                Text(about, Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // One plain list, as in a file explorer: folders first, then files.
            folders(subs, model, show)
            files(files, model, false, show)
            if (files.isEmpty() && subs.isEmpty()) item("empty", FullWidth) {
                if (path == INBOX) Empty(R.drawable.ic_check, "All sorted", "New files and anything shared to NoteWorks arrive here.")
                else Empty(R.drawable.ic_folder, "Nothing here yet", "Add folders to organise this ${if (isProject(path)) "project" else "folder"}, or tap Add to bring in files and notes.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(model: AppModel, show: (Overlay) -> Unit) {
    val focus = remember { FocusRequester() }
    val q = model.query.trim()
    val view = model.view
    val found = remember(view, q, model.hits) {
        if (q.isEmpty()) emptyList() else view?.snap?.files.orEmpty().filter { nameOf(it.path).contains(q, ignoreCase = true) || it.path in model.hits }
    }
    Scaffold(topBar = {
        if (model.selected.isNotEmpty()) SelectionBar(model, found, show)
        else TextField(
            model.query, model::search, Modifier.statusBarsPadding().fillMaxWidth().padding(16.dp, 8.dp).focusRequester(focus),
            placeholder = { Text("Search files and notes") }, singleLine = true, shape = CircleShape,
            leadingIcon = { BarIcon(R.drawable.ic_back, "Back") { model.back() } },
            trailingIcon = if (model.query.isEmpty()) null else ({ BarIcon(R.drawable.ic_close, "Clear") { model.search("") } }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        )
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().consumeWindowInsets(pad).imePadding(), contentPadding = pad.plus(bottom = 24)) {
            items(found, key = { it.path }) { FileRow(model, it, true, show, model.hits[it.path]) }
            if (found.isEmpty()) item {
                if (q.isEmpty()) Empty(R.drawable.ic_search, "Find anything", "Searches file names and the text in your notes.")
                else Empty(R.drawable.ic_search, "Nothing found", "Text inside PDFs isn’t searched. Try a word from the file’s name.")
            }
        }
    }
    LaunchedEffect(Unit) { if (model.query.isEmpty()) focus.requestFocus() }
}

@Composable
fun SortScreen(model: AppModel, show: (Overlay) -> Unit) {
    val list = model.suggestions
    val view = model.view
    val choice = model.choices
    val folders = view?.snap?.folders.orEmpty().map { it.path }.filter { !noteworks.core.within(it, INBOX) }
    val ready = choice.filterValues { it.isNotEmpty() }
    Scaffold(
        topBar = { TitleBar("Sort Inbox", model) },
        bottomBar = {
            if (ready.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button({ model.sort(ready.toMap()) }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp)) {
                    Text("Move ${count(ready.size, "file")}")
                }
            }
        },
    ) { pad ->
        when {
            list == null || view == null -> Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Empty(R.drawable.ic_check, "All sorted", "Your Inbox is empty.", Modifier.padding(pad))
            folders.isEmpty() -> Column(Modifier.padding(pad), horizontalAlignment = Alignment.CenterHorizontally) {
                Empty(R.drawable.ic_project, "Create a project first", "Then NoteWorks can suggest where each file belongs.")
                Button({ show(Overlay.EditProject(null)) }) { Text("New project") }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pad.plus(bottom = 16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.path }) { s ->
                    val to = choice[s.path].orEmpty()
                    val menu = { show(Overlay.SortMenu(s.path, to, folders) { choice[s.path] = it }) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Options", onClick = menu).padding(start = 8.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FileBadge(s.path)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(stemOf(s.path), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (to.isEmpty()) "Stays in Inbox" else "Move to ${pretty(to)}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (to.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            )
                            if (to.isNotEmpty() && to == s.folder) Text(s.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        BarIcon(R.drawable.ic_more, "Options for ${stemOf(s.path)}", menu)
                    }
                }
            }
        }
    }
}

@Composable
fun TrashScreen(model: AppModel, show: (Overlay) -> Unit) {
    val items = model.view?.snap?.trash.orEmpty()
    Scaffold(topBar = {
        TitleBar("Trash", model) {
            if (items.isNotEmpty()) TextButton({
                show(Overlay.Confirm("Empty trash?", "${count(items.size, "item")} will be permanently deleted from this phone. This can’t be undone.", "Delete permanently") { model.change({ emptyTrash() }) })
            }) { Text("Empty", color = MaterialTheme.colorScheme.error) }
        }
    }) { pad ->
        if (items.isEmpty()) return@Scaffold Empty(R.drawable.ic_trash, "Trash is empty", "Deleted files stay here until you empty the trash.", Modifier.padding(pad))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad.plus(bottom = 16)) {
            items(items, key = { it.id }) { t ->
                Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    if (t.isFolder) Icon(painterResource(R.drawable.ic_folder), "Folder", Modifier.size(46.dp).padding(10.dp)) else FileBadge(t.path)
                    Column(Modifier.weight(1f)) {
                        Text(nameOf(t.path), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("From ${pretty(parentOf(t.path))}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BarIcon(R.drawable.ic_restore, "Restore ${nameOf(t.path)}") { model.change({ restore(t.id) }) { model.say("Restored to ${pretty(parentOf(it))}") } }
                }
            }
        }
    }
}

@Composable
fun NoteScreen(model: AppModel, path: String) {
    val context = LocalContext.current
    val note = model.note?.takeIf { it.path == path }
    Scaffold(topBar = {
        TitleBar(stemOf(path), model, note?.status) {
            BarIcon(R.drawable.ic_share, "Share") { model.saveNoteNow(); context.share(listOf(path)) }
        }
    }) { pad ->
        if (note == null || !note.ready) return@Scaffold
        val focus = remember { FocusRequester() }
        BasicTextField(
            note.text, Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().focusRequester(focus),
            textStyle = LocalTextStyle.current.merge(MaterialTheme.typography.bodyLarge).copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, lineHeight = 27.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            scrollState = rememberScrollState(),
            decorator = { field ->
                Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                    if (note.text.text.isEmpty()) Text("Start writing. Your note saves as you type.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp)
                    field()
                }
            },
        )
        LaunchedEffect(note) {
            if (note.text.text.isEmpty()) focus.requestFocus()
            snapshotFlow { note.text.text.toString() }.collectLatest { delay(700); model.saveNote() }
        }
    }
}

@Composable
fun PageScreen(model: AppModel, path: String) {
    val context = LocalContext.current
    var place by remember { mutableStateOf("") }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        topBar = {
            TitleBar(stemOf(path), model, place) {
                BarIcon(R.drawable.ic_share, "Share") { context.share(listOf(path)) }
                BarIcon(R.drawable.ic_open, "Open in another app") { if (!context.openElsewhere(path)) model.say("No app on this phone can open this file.") }
            }
        },
    ) { pad ->
        AndroidView(
            factory = {
                PageView(it) { page, total -> place = if (total > 1) "Page $page of $total" else "" }.apply {
                    load(path) { locked ->
                        model.back()
                        if (!context.openElsewhere(path)) model.say(if (locked) "This PDF needs a password, and no other app here can open it." else "This file is damaged or can’t be shown.")
                    }
                }
            },
            modifier = Modifier.fillMaxSize().padding(pad),
            onRelease = { it.close() },
        )
    }
}
