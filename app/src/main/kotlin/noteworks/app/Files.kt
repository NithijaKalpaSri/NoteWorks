package noteworks.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import noteworks.core.Library
import noteworks.core.extOf
import noteworks.core.nameOf
import java.io.File
import java.util.concurrent.Executors

/** One library and two worker threads for the whole app. Nothing touches the disk on the UI thread. */
object Work {
    @Volatile private var library: Library? = null
    val io = Executors.newSingleThreadExecutor()!!
    /** Long copies run here so they never delay saving a note. */
    val bulk = Executors.newSingleThreadExecutor()!!

    fun library(context: Context): Library = library ?: synchronized(this) {
        library ?: Library(File(context.applicationContext.filesDir, "library")).also { library = it }
    }
}

val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")

fun mimeOf(path: String): String = when (val ext = extOf(path)) {
    "md" -> "text/plain"
    else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
}

private fun Context.uriFor(path: String): Uri = Uri.Builder().scheme("content").authority("$packageName.files").path(path).build()

/** Returns false when no installed app can handle the file. */
fun Context.openElsewhere(path: String) = launch(Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(path), mimeOf(path)))

fun Context.share(paths: List<String>): Boolean {
    val uris = paths.map(::uriFor)
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType(mimeOf(paths[0])).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    send.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return launch(Intent.createChooser(send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

private fun Context.launch(intent: Intent) = try {
    startActivity(intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (e: ActivityNotFoundException) {
    false
}

/** Lets an app the person picks read one file. It is not exported and never allows writing. */
class ShareProvider : ContentProvider() {
    private fun path(uri: Uri) = uri.path.orEmpty().trim('/')
    override fun onCreate() = true
    override fun getType(uri: Uri) = mimeOf(path(uri))
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        return ParcelFileDescriptor.open(Work.library(context!!).file(path(uri)), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): MatrixCursor {
        val file = Work.library(context!!).file(path(uri))
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            addRow(columns.map { when (it) { OpenableColumns.DISPLAY_NAME -> nameOf(path(uri)); OpenableColumns.SIZE -> file.length(); else -> null } })
        }
    }
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
