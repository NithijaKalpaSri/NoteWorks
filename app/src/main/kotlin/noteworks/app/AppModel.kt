package noteworks.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.channels.Channel
import noteworks.core.FileItem
import noteworks.core.INBOX
import noteworks.core.Library
import noteworks.core.LibraryException
import noteworks.core.Snapshot
import noteworks.core.Suggestion
import noteworks.core.extOf
import noteworks.core.isNote
import noteworks.core.nameOf
import noteworks.core.parentOf
import java.io.IOException

// Screens are plain strings so the back stack survives Android ending the app.
const val HOME = "folder:"
const val SEARCH = "search"
const val SORT = "sort"
const val TRASH = "trash"
fun folderScreen(path: String) = "folder:$path"

/** The library as last read, with the lookups the screens need already worked out. */
class LibraryView(val snap: Snapshot) {
    val filesIn: Map<String, List<FileItem>> = snap.files.groupBy { parentOf(it.path) }
    val foldersIn = snap.folders.filter { it.path != INBOX }.groupBy { parentOf(it.path) }
    val folder = snap.folders.associateBy { it.path }
    val inbox = filesIn[INBOX].orEmpty()
    private val totals = HashMap<String, Int>().apply {
        for ((folder, files) in filesIn) {
            var f = folder
            while (f.isNotEmpty()) { merge(f, files.size, Int::plus); f = parentOf(f) }
        }
    }
    val projects = foldersIn[""].orEmpty()
    fun total(folder: String) = totals[folder] ?: 0
    fun contents(path: String): String {
        val folders = foldersIn[path].orEmpty().size
        val files = count(total(path), "file")
        return if (folders == 0) files else "${count(folders, "folder")} · $files"
    }
}

class OpenNote(val path: String) {
    val text = TextFieldState()
    var ready by mutableStateOf(false)
    var status by mutableStateOf("")
    var saved: String? = null
}

class Message(val text: String, val action: String? = null, val run: () -> Unit = {})

class AppModel(private val app: Application, private val state: SavedStateHandle) : AndroidViewModel(app) {
    var view by mutableStateOf<LibraryView?>(null)
        private set
    val stack = mutableStateListOf<String>().apply { addAll(state.get<ArrayList<String>>("stack") ?: listOf(HOME)) }
    var query by mutableStateOf("")
        private set
    var hits by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var selected by mutableStateOf<Set<String>>(emptySet())
    var suggestions by mutableStateOf<List<Suggestion>?>(null)
        private set
    /** Where each Inbox file will go. "" leaves it there. Kept here so opening a file doesn't reset it. */
    val choices = mutableStateMapOf<String, String>()
    var note by mutableStateOf<OpenNote?>(null)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    val messages = Channel<Message>(Channel.UNLIMITED)
    private val main = Handler(Looper.getMainLooper())

    init { stack.last().let { if (it.startsWith("note:")) loadNote(it.removePrefix("note:")) else if (it == SORT) loadSuggestions() } }

    fun say(text: String, action: String? = null, run: () -> Unit = {}) { messages.trySend(Message(text, action, run)) }

    /** Runs [work] off the UI thread, then [done] or [failed] on it. */
    fun <T> run(work: Library.() -> T, failed: (String) -> Unit = { say(it) }, bulk: Boolean = false, done: (T) -> Unit = {}) {
        (if (bulk) Work.bulk else Work.io).execute {
            val result = runCatching { Work.library(app).work() }
            main.post { result.fold(done) { failed((it as? LibraryException)?.message ?: "Something went wrong: ${it.message ?: it.javaClass.simpleName}") } }
        }
    }

    /** Like [run], and re-reads the library afterwards whether or not it worked. */
    fun <T> change(work: Library.() -> T, failed: (String) -> Unit = { say(it) }, done: (T) -> Unit = {}) =
        run(work, failed = { failed(it); refresh() }) { done(it); refresh() }

    fun refresh() = run({ LibraryView(snapshot()) }) { next ->
        view = next
        val files = next.snap.files.mapTo(HashSet()) { it.path }
        selected = selected.filterTo(HashSet()) { it in files }
        if (stack.removeAll { s -> s.startsWith("folder:") && s != HOME && s.removePrefix("folder:") !in next.folder }) remember()
    }

    /* ---- Moving between screens ---- */

    private fun remember() { state["stack"] = ArrayList(stack) }

    fun go(screen: String) {
        if (stack.last() == screen) return
        selected = emptySet()
        if (screen == SEARCH) search("")
        if (screen == SORT) loadSuggestions()
        if (screen.startsWith("note:")) loadNote(screen.removePrefix("note:"))
        stack += screen
        remember()
    }

    fun back() {
        if (selected.isNotEmpty()) { selected = emptySet(); return }
        if (stack.size == 1) return
        if (stack.last().startsWith("note:")) saveNote()
        stack.removeAt(stack.lastIndex)
        remember()
        refresh()
    }

    /** Opens a file inside the app, or hands it to another app. */
    fun open(path: String, context: Context) = when {
        isNote(path) -> go("note:$path")
        extOf(path) == "pdf" || extOf(path) in IMAGES -> go("page:$path")
        context.openElsewhere(path) -> Unit
        else -> say("No app on this phone can open ${nameOf(path)}.")
    }

    /** The folder new things go into from the current screen. */
    val target get() = stack.last().takeIf { it.startsWith("folder:") }?.removePrefix("folder:").orEmpty()

    fun search(text: String) {
        query = text
        hits = emptyMap()
        val q = text.trim()
        if (q.isNotEmpty()) run({ searchNotes(q) }) { if (query.trim() == q) hits = it }
    }

    /* ---- Notes ---- */

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun loadNote(path: String) {
        val open = OpenNote(path)
        note = open
        run({ readNote(path) }, failed = { say(it); if (stack.last() == "note:$path") back() }) { text ->
            open.saved = text
            open.text.edit { replace(0, length, text); selection = androidx.compose.ui.text.TextRange(0) }
            open.text.undoState.clearHistory()
            open.ready = true
        }
    }

    fun saveNote() {
        val open = note ?: return
        val text = open.text.text.toString()
        if (!open.ready || text == open.saved) return
        open.saved = text
        open.status = "Saving…"
        run({ writeNote(open.path, text) }, failed = { open.saved = null; open.status = "Not saved"; say("Your note wasn’t saved. $it") }) { open.status = "Saved" }
    }

    /** Android may end the app once it leaves the screen, so this waits for the write. */
    fun saveNoteNow() {
        saveNote()
        runCatching { Work.io.submit {}.get() }
    }

    /* ---- Changing the library ---- */

    fun trash(paths: List<String>) = change({ paths.map { trash(it) } }) { ids ->
        selected = emptySet()
        val what = if (paths.size == 1) nameOf(paths[0]) else "${paths.size} files"
        say("Moved $what to trash", "Undo") { change({ ids.forEach { restore(it) } }) }
    }

    fun move(paths: List<String>, folder: String) = change({ paths.forEach { move(it, folder) } }) {
        selected = emptySet()
        say("Moved to ${pretty(folder)}")
    }

    /** Creates or edits a project. [path] is null for a new one. */
    fun saveProject(path: String?, name: String, about: String, reply: (String?) -> Unit) = change({
        val saved = if (path == null) createFolder("", name) else rename(path, name)
        setAbout(saved, about)
        saved
    }, reply) { saved ->
        reply(null)
        when {
            stack.last() == SORT -> loadSuggestions()
            path == null -> go(folderScreen(saved))
            // An open project has a new path after renaming.
            saved != path && stack.last() == folderScreen(path) -> { back(); go(folderScreen(saved)) }
        }
    }

    fun loadSuggestions() {
        suggestions = null
        run({ suggest() }) { list ->
            choices.clear()
            list.forEach { choices[it.path] = it.folder.orEmpty() }
            suggestions = list
        }
    }

    fun sort(choices: Map<String, String>) = change({ for ((path, folder) in choices) move(path, folder) }) {
        if (stack.last() == SORT) back()
        say("Sorted ${count(choices.size, "file")}")
    }

    /* ---- Files coming in and going out ---- */

    fun receive(intent: Intent) {
        val streams: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty().filterNotNull()
            else -> return
        }
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (streams.isNotEmpty()) add(streams, INBOX)
        else if (!text.isNullOrBlank()) {
            val name = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() } ?: text.trim().lineSequence().first().take(50)
            change({ add(text.byteInputStream(), INBOX, "$name.md") }) { say("Saved to Inbox", "Open") { go("note:$it") } }
        }
    }

    fun add(uris: List<Uri>, folder: String) {
        // Only files another app hands over. A file:// link could point at this app's own data.
        val files = uris.filter { it.scheme == "content" }
        if (files.isEmpty()) return say("Those files can’t be added.")
        busy = "Adding ${count(files.size, "file")}…"
        val resolver = app.contentResolver
        run({
            files.count { uri -> runCatching { (resolver.openInputStream(uri) ?: throw IOException()).use { add(it, folder, nameFrom(uri)) } }.isSuccess }
        }, bulk = true, failed = { busy = null; say(it) }) { added ->
            busy = null
            when {
                added < files.size -> say("Added $added of ${count(files.size, "file")}. The others couldn’t be read.")
                folder == INBOX -> say("Added ${count(added, "file")} to Inbox", "Sort") { go(SORT) }
                else -> say("Added ${count(added, "file")} to ${nameOf(folder)}")
            }
            refresh()
        }
    }

    fun export(uri: Uri) {
        busy = "Exporting your library…"
        run({ exportZip(app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("the file couldn’t be created")) }, bulk = true, failed = { busy = null; say(it) }) {
            busy = null
            say("Export finished")
        }
    }

    private fun nameFrom(uri: Uri): String {
        val shown = runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "File"
        if ('.' in shown) return shown
        val ext = app.contentResolver.getType(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        return if (ext == null) shown else "$shown.$ext"
    }
}

fun pretty(path: String) = if (path.isEmpty()) "Home" else path.replace("/", " › ")
fun count(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
