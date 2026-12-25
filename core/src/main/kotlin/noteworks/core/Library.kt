package noteworks.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val INBOX = "Inbox"

/** A problem worth showing to the person using the app, in plain words. */
class LibraryException(message: String) : IOException(message)

class FileItem(val path: String, val size: Long, val modified: Long)
/** A folder. One at the top level is a project, and [about] is its description. */
class FolderItem(val path: String, val keywords: List<String>, val about: String)
/** What is remembered about a folder besides its files. */
data class Info(val keywords: List<String> = emptyList(), val about: String = "")
class TrashItem(val id: String, val path: String, val isFolder: Boolean, val deleted: Long, internal val info: Map<String, Info>)
class Suggestion(val path: String, val folder: String?, val why: String)
class Snapshot(val folders: List<FolderItem>, val files: List<FileItem>, val trash: List<TrashItem>)

fun nameOf(path: String) = path.substringAfterLast('/')
fun parentOf(path: String) = path.substringBeforeLast('/', "")
fun extOf(path: String) = nameOf(path).substringAfterLast('.', "").lowercase()
fun stemOf(path: String) = nameOf(path).let { if ('.' in it) it.substringBeforeLast('.') else it }
fun isNote(path: String) = extOf(path).let { it == "md" || it == "txt" }
/** Projects are the top-level folders other than Inbox. */
fun isProject(path: String) = path.isNotEmpty() && '/' !in path && path != INBOX
fun within(path: String, folder: String) = path == folder || path.startsWith("$folder/")

/**
 * The library is a tree of ordinary folders. Names follow the same rules as the PC app
 * so an exported library opens there unchanged. App data sits in `.noteworks`.
 */
class Library(private val root: File) {
    private val system = File(root, ".noteworks")
    private val trashDir = File(system, "trash")
    private val tmpDir = File(system, "tmp")
    private val dataFile = File(system, "data.tsv")
    private val info = sortedMapOf<String, Info>()
    private val trash = mutableListOf<TrashItem>()

    init {
        File(root, INBOX).mkdirs()
        trashDir.mkdirs()
        tmpDir.deleteRecursively()
        tmpDir.mkdirs()
        load()
    }

    /* ---- Saved data: one tab-separated record per line. Names can't contain tabs. ---- */

    private fun load() {
        if (!dataFile.exists()) return
        val extra = HashMap<String, MutableMap<String, Info>>()
        fun box(id: String) = extra.getOrPut(id) { HashMap() }
        val rows = dataFile.readLines().map { it.split('\t') }
        for (r in rows) when (r[0]) {
            "K" -> info[r[1]] = (info[r[1]] ?: Info()).copy(keywords = r[2].split(','))
            "A" -> info[r[1]] = (info[r[1]] ?: Info()).copy(about = r[2])
            "S" -> box(r[1])[r[2]] = (box(r[1])[r[2]] ?: Info()).copy(keywords = r[3].split(','))
            "B" -> box(r[1])[r[2]] = (box(r[1])[r[2]] ?: Info()).copy(about = r[3])
        }
        for (r in rows) if (r[0] == "T") trash += TrashItem(r[1], r[4], r[2] == "folder", r[3].toLong(), extra[r[1]].orEmpty())
    }

    private fun save() {
        val text = buildString {
            for ((path, i) in info) {
                if (i.keywords.isNotEmpty()) append("K\t$path\t${i.keywords.joinToString(",")}\n")
                if (i.about.isNotEmpty()) append("A\t$path\t${i.about}\n")
            }
            for (t in trash) {
                append("T\t${t.id}\t${if (t.isFolder) "folder" else "file"}\t${t.deleted}\t${t.path}\n")
                for ((suffix, i) in t.info) {
                    if (i.keywords.isNotEmpty()) append("S\t${t.id}\t$suffix\t${i.keywords.joinToString(",")}\n")
                    if (i.about.isNotEmpty()) append("B\t${t.id}\t$suffix\t${i.about}\n")
                }
            }
        }
        val tmp = File(system, "data.tmp")
        tmp.writeText(text)
        relocate(tmp, dataFile)
    }

    /* ---- Paths ---- */

    private fun resolve(path: String): File {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.any { it.startsWith('.') || BAD_CHARS.containsMatchIn(it) }) throw LibraryException("That path isn’t allowed.")
        return parts.fold(root) { dir, part -> File(dir, part) }
    }

    fun file(path: String): File = resolve(path).also { if (!it.isFile) throw LibraryException("“${nameOf(path)}” no longer exists.") }

    private fun existing(path: String): File {
        if (path.isEmpty()) throw LibraryException("Choose a file or folder.")
        if (path.equals(INBOX, ignoreCase = true)) throw LibraryException("Inbox is where new files arrive, so it can’t be changed.")
        return resolve(path).also { if (!it.exists()) throw LibraryException("“${nameOf(path)}” no longer exists.") }
    }

    private fun folder(path: String): File = resolve(path).also { if (!it.isDirectory) throw LibraryException("That folder no longer exists.") }

    // Windows ignores letter case in names, so "Bills" and "bills" must clash here too.
    private fun taken(dir: File, name: String) = dir.list().orEmpty().any { it.equals(name, ignoreCase = true) }

    private fun freeName(dir: File, name: String): String {
        if (!taken(dir, name)) return name
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val stem = name.removeSuffix(ext)
        var n = 2
        while (taken(dir, "$stem ($n)$ext")) n++
        return "$stem ($n)$ext"
    }

    private fun relocate(from: File, to: File) {
        if (!from.renameTo(to)) {
            // Only Windows (where the tests run) refuses to rename over an existing file.
            if (!(to.isFile && to.delete() && from.renameTo(to))) throw LibraryException("Couldn’t move “${from.name}”.")
        }
    }

    /* ---- Reading ---- */

    @Synchronized
    fun snapshot(): Snapshot {
        val folders = ArrayList<FolderItem>()
        val files = ArrayList<FileItem>()
        fun walk(dir: File, prefix: String) {
            for (f in dir.listFiles().orEmpty()) {
                if (f.name.startsWith('.')) continue
                val path = prefix + f.name
                if (f.isDirectory) {
                    folders += (info[path] ?: Info()).let { FolderItem(path, it.keywords, it.about) }
                    walk(f, "$path/")
                } else files += FileItem(path, f.length(), f.lastModified())
            }
        }
        walk(root, "")
        folders.sortBy { it.path.lowercase() }
        files.sortByDescending { it.modified }
        return Snapshot(folders, files, trash.toList())
    }

    fun readNote(path: String): String {
        val f = file(path)
        if (f.length() > MAX_NOTE) throw LibraryException("This text file is too large to edit here.")
        try {
            return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(f.readBytes())).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            throw LibraryException("This file isn’t UTF-8 text, so it can’t be edited here.")
        }
    }

    /** Paths of notes whose text contains [query], with a short extract. */
    fun searchNotes(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val hits = HashMap<String, String>()
        for (item in snapshot().files) {
            if (!isNote(item.path) || item.size > MAX_NOTE) continue
            val text = try { resolve(item.path).readText() } catch (e: IOException) { continue }
            val at = text.indexOf(query.trim(), ignoreCase = true)
            if (at >= 0) hits[item.path] = text.substring(maxOf(0, at - 30), minOf(text.length, at + 80)).replace(Regex("\\s+"), " ").trim()
        }
        return hits
    }

    /* ---- Changing ---- */

    @Synchronized
    fun createFolder(parent: String, name: String): String {
        val dir = folder(parent)
        val clean = checkName(name)
        if (taken(dir, clean)) throw LibraryException("“$clean” already exists here.")
        if (!File(dir, clean).mkdir()) throw LibraryException("Couldn’t create the folder.")
        return join(parent, clean)
    }

    @Synchronized
    fun setKeywords(path: String, words: List<String>) {
        existing(path)
        val clean = words.map { it.replace(Regex("[\\s,]+"), " ").trim().lowercase() }.filter { it.isNotEmpty() }.distinct().take(50)
        describe(path, (info[path] ?: Info()).copy(keywords = clean))
    }

    @Synchronized
    fun setAbout(path: String, text: String) {
        existing(path)
        describe(path, (info[path] ?: Info()).copy(about = text.replace(Regex("\\s+"), " ").trim().take(300)))
    }

    private fun describe(path: String, next: Info) {
        if (next == Info()) info.remove(path) else info[path] = next
        save()
    }

    private fun rekey(from: String, to: String) {
        val moved = info.filterKeys { within(it, from) }
        if (moved.isEmpty()) return
        info.keys.removeAll(moved.keys)
        for ((key, i) in moved) info[to + key.substring(from.length)] = i
        save()
    }

    @Synchronized
    fun rename(path: String, name: String): String {
        val from = existing(path)
        val clean = checkName(name)
        if (clean == from.name) return path
        if (!clean.equals(from.name, ignoreCase = true) && taken(from.parentFile!!, clean)) throw LibraryException("“$clean” already exists here.")
        relocate(from, File(from.parentFile, clean))
        return join(parentOf(path), clean).also { rekey(path, it) }
    }

    @Synchronized
    fun move(path: String, folder: String): String {
        val from = existing(path)
        val dir = folder(folder)
        if (within(folder, path)) throw LibraryException("A folder can’t be moved into itself.")
        if (parentOf(path) == folder) return path
        val target = join(folder, freeName(dir, from.name))
        relocate(from, resolve(target))
        rekey(path, target)
        return target
    }

    /** Copies [input] into [folder]. A partly copied file never appears in the library. */
    fun add(input: InputStream, folder: String, name: String): String {
        val tmp = File(tmpDir, UUID.randomUUID().toString())
        try {
            tmp.outputStream().use { input.copyTo(it, 128 * 1024) }
            synchronized(this) {
                val dir = folder(folder)
                val target = join(folder, freeName(dir, safeName(name)))
                relocate(tmp, resolve(target))
                return target
            }
        } finally {
            tmp.delete()
        }
    }

    fun createNote(folder: String, title: String): String {
        checkName(title)
        return add(ByteArray(0).inputStream(), folder, "${title.trim()}.md")
    }

    @Synchronized
    fun writeNote(path: String, text: String) {
        val target = file(path)
        val tmp = File(tmpDir, UUID.randomUUID().toString())
        tmp.writeText(text)
        relocate(tmp, target)
    }

    @Synchronized
    fun trash(path: String): String {
        val from = existing(path)
        val item = TrashItem(
            UUID.randomUUID().toString(), path, from.isDirectory, System.currentTimeMillis(),
            info.filterKeys { within(it, path) }.mapKeys { it.key.substring(path.length) },
        )
        val box = File(trashDir, item.id)
        box.mkdir()
        try {
            relocate(from, File(box, from.name))
        } catch (e: IOException) {
            box.delete()
            throw e
        }
        info.keys.removeAll { within(it, path) }
        trash.add(0, item)
        save()
        return item.id
    }

    @Synchronized
    fun restore(id: String): String {
        val item = trash.find { it.id == id } ?: throw LibraryException("That item is no longer in the trash.")
        val parent = parentOf(item.path)
        val dir = resolve(parent)
        dir.mkdirs()
        val target = join(parent, freeName(dir, nameOf(item.path)))
        relocate(File(File(trashDir, id), nameOf(item.path)), resolve(target))
        File(trashDir, id).delete()
        for ((suffix, i) in item.info) info[target + suffix] = i
        trash.remove(item)
        save()
        return target
    }

    @Synchronized
    fun emptyTrash() {
        for (item in trash.toList()) {
            File(trashDir, item.id).deleteRecursively()
            trash.remove(item)
        }
        save()
    }

    /** Writes every folder and file to a zip that can be unpacked into the PC app's library. */
    fun exportZip(out: OutputStream) {
        val snap = snapshot()
        ZipOutputStream(out.buffered(128 * 1024)).use { zip ->
            zip.setLevel(1)
            for (f in snap.folders) {
                zip.putNextEntry(ZipEntry("${f.path}/"))
                zip.closeEntry()
            }
            for (f in snap.files) {
                zip.putNextEntry(ZipEntry(f.path).apply { time = f.modified })
                resolve(f.path).inputStream().use { it.copyTo(zip, 128 * 1024) }
                zip.closeEntry()
            }
        }
    }

    /** Proposes a folder for each Inbox file, scored the same way as in the PC app. */
    fun suggest(): List<Suggestion> {
        val snap = snapshot()
        val byFolder = snap.files.groupBy { parentOf(it.path) }
        class Target(val path: String, val keywords: List<String>, val name: Set<String>, val filed: Set<String>)
        val targets = snap.folders.filter { !within(it.path, INBOX) }.map { f ->
            Target(f.path, f.keywords, usefulWords(nameOf(f.path)), byFolder[f.path].orEmpty().flatMapTo(HashSet()) { usefulWords(stemOf(it.path)) })
        }
        return byFolder[INBOX].orEmpty().map { f ->
            val phrase = " ${words(stemOf(f.path)).joinToString(" ")} "
            val tokens = usefulWords(stemOf(f.path))
            var best = 0
            var folder: String? = null
            var why = ""
            for (t in targets) {
                val key = t.keywords.filter { k -> words(k).let { it.isNotEmpty() && " ${it.joinToString(" ")} " in phrase } }
                val name = tokens.filter { it in t.name }
                val filed = tokens.filter { it in t.filed }
                val score = key.size * 4 + name.size * 3 + minOf(filed.size, 3)
                val deeper = score == best && folder != null && within(t.path, folder)
                if (score >= 2 && (score > best || deeper)) {
                    best = score
                    folder = t.path
                    why = when {
                        key.isNotEmpty() -> "Keyword “${key[0]}”"
                        name.isNotEmpty() -> if (isProject(t.path)) "Matches the project’s name" else "Matches the folder’s name"
                        else -> "Similar to files already there"
                    }
                }
            }
            Suggestion(f.path, folder, why)
        }
    }

    companion object {
        private const val MAX_NOTE = 5L * 1024 * 1024
        private val BAD_CHARS = Regex("[<>:\"/\\\\|?*\\x00-\\x1f]")
        private val RESERVED = Regex("^(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?$", RegexOption.IGNORE_CASE)
        private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")
        private val STOP = setOf("the", "and", "for", "with", "from", "pdf", "doc", "docx", "file", "new", "copy", "final", "scan", "note", "untitled", "img", "image", "document")

        private fun join(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"
        private fun words(text: String) = WORD.findAll(text.lowercase()).map { if (it.value.length > 3) it.value.removeSuffix("s") else it.value }.toList()
        private fun usefulWords(text: String) = words(text).filterTo(LinkedHashSet()) { w -> w.length > 2 && !w.all(Char::isDigit) && w !in STOP }

        fun checkName(input: String): String {
            val name = input.trim()
            throw LibraryException(when {
                name.isEmpty() -> "Enter a name."
                name.toByteArray().size > 200 -> "That name is too long."
                BAD_CHARS.containsMatchIn(name) -> "Names can’t contain < > : \" / \\ | ? *"
                name.startsWith('.') || name.endsWith('.') -> "Names can’t start or end with a dot."
                RESERVED.matches(name) -> "Windows reserves the name “$name”."
                else -> return name
            })
        }

        /** Makes a name from another app usable instead of refusing the file. */
        fun safeName(input: String): String {
            var name = input.replace(BAD_CHARS, "_").trim().trim('.').trim()
            if (name.isEmpty()) name = "Untitled"
            if (RESERVED.matches(name)) name = "_$name"
            val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > 10) "" else ".$it" }
            var stem = name.removeSuffix(ext)
            while ((stem + ext).toByteArray().size > 200) stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
            return stem.trim() + ext
        }
    }
}
