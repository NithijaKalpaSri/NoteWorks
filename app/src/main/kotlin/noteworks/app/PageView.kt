package noteworks.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import noteworks.core.extOf
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.sqrt

private const val MAX_PIXELS = 10_000_000.0

/** Something that can be drawn as a column of pages. Used from one worker thread only. */
private interface Pages {
    val count: Int
    /** Height divided by width. */
    fun ratio(page: Int): Float
    fun render(page: Int, width: Int): Bitmap
    fun close() {}
}

private class PdfPages(file: File) : Pages {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val pdf = try { PdfRenderer(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
    override val count get() = pdf.pageCount
    override fun ratio(page: Int) = pdf.openPage(page).use { it.height.toFloat() / it.width }
    override fun render(page: Int, width: Int): Bitmap = pdf.openPage(page).use {
        val height = (width.toFloat() * it.height / it.width).toInt().coerceAtLeast(1)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            it.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }
    override fun close() = pdf.close()
}

private class ImagePages(file: File) : Pages {
    private val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val pixels = info.size.width.toDouble() * info.size.height
        if (pixels > MAX_PIXELS) {
            val k = sqrt(MAX_PIXELS / pixels)
            decoder.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
    }
    override val count = 1
    override fun ratio(page: Int) = image.height.toFloat() / image.width
    override fun render(page: Int, width: Int) = image
}

/** Scrolls and zooms a PDF or picture. Only pages near the screen are kept in memory. */
class PageView(context: Context, private val onPage: (page: Int, total: Int) -> Unit) : View(context) {
    private val worker = Executors.newSingleThreadExecutor()
    private var pages: Pages? = null
    private var ratios = FloatArray(0)
    private var tops = FloatArray(1)
    private val gap = 8 * resources.displayMetrics.density
    private var zoom = 1f
    private var x = 0f
    private var y = 0f
    private var shown = -1
    private val bitmaps = HashMap<Int, Bitmap>()
    private val pending = HashSet<Int>()
    private val broken = HashSet<Int>()
    @Volatile private var visible = 0..0
    @Volatile private var closed = false
    private val paper = Paint().apply { color = Color.WHITE }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private val scroller = OverScroller(context)

    private val scaling = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomTo(zoom * d.scaleFactor, d.focusX, d.focusY)
            return true
        }
        override fun onScaleEnd(d: ScaleGestureDetector) = invalidate()
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { scroller.forceFinished(true); return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { moveTo(x + dx, y + dy); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(x.toInt(), y.toInt(), -vx.toInt(), -vy.toInt(), 0, maxX().toInt(), 0, maxY().toInt())
            postInvalidateOnAnimation()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean { zoomTo(if (zoom > 1.2f) 1f else 2.5f, e.x, e.y); return true }
    })

    init { contentDescription = "Document pages" }

    /** Opens the file in the background. [failed] receives true when the PDF needs a password. */
    fun load(path: String, failed: (Boolean) -> Unit) = worker.execute {
        try {
            val file = Work.library(context).file(path)
            val opened = if (extOf(path) == "pdf") PdfPages(file) else ImagePages(file)
            pages = opened
            val first = opened.ratio(0)
            post { keepPlace { ratios = FloatArray(opened.count) { first } } }
            // Show the first page at once, then measure the rest of a long document.
            if (opened.count > 1) worker.execute {
                val all = FloatArray(opened.count) { if (closed) first else runCatching { opened.ratio(it) }.getOrDefault(first) }
                post { keepPlace { ratios = all } }
            }
        } catch (e: Exception) {
            post { if (!closed) failed(e is SecurityException) }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        worker.execute { runCatching { pages?.close() } }
        worker.shutdown()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = keepPlace {}

    /** Recomputes the layout while the same part of the same page stays at the top. */
    private fun keepPlace(change: () -> Unit) {
        val page = pageAt(y)
        val within = if (ratios.isEmpty()) 0f else (y / zoom - tops[page]) / (tops[page + 1] - tops[page]).coerceAtLeast(1f)
        change()
        tops = FloatArray(ratios.size + 1)
        for (i in ratios.indices) tops[i + 1] = tops[i] + width * ratios[i] + gap
        if (ratios.isNotEmpty()) moveTo(x, (tops[page] + within * (tops[page + 1] - tops[page])) * zoom)
    }

    private fun pageAt(offset: Float): Int {
        val i = tops.binarySearch(offset / zoom)
        return (if (i >= 0) i else -i - 2).coerceIn(0, (ratios.size - 1).coerceAtLeast(0))
    }
    private fun maxX() = (width * zoom - width).coerceAtLeast(0f)
    private fun maxY() = ((tops.last() - gap) * zoom - height).coerceAtLeast(0f)

    private fun moveTo(nx: Float, ny: Float) {
        x = nx.coerceIn(0f, maxX())
        y = ny.coerceIn(0f, maxY())
        // The page a reader would call current: the one near the top, or the last once there is nothing below.
        val now = if (y > 0 && y >= maxY()) ratios.size - 1 else pageAt(y + height * 0.3f)
        if (now != shown && height > 0) { shown = now; onPage(now + 1, ratios.size) }
        invalidate()
    }

    private fun zoomTo(target: Float, fx: Float, fy: Float) {
        val next = target.coerceIn(1f, 6f)
        val k = next / zoom
        zoom = next
        moveTo((x + fx) * k - fx, (y + fy) * k - fy)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (ratios.isEmpty()) return true
        scaling.onTouchEvent(e)
        if (!scaling.isInProgress) gestures.onTouchEvent(e)
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) moveTo(scroller.currX.toFloat(), scroller.currY.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        if (ratios.isEmpty() || width == 0) return
        visible = pageAt(y)..pageAt(y + height)
        // A document shorter than the screen sits in the middle.
        val inset = ((height - (tops.last() - gap) * zoom) / 2).coerceAtLeast(0f)
        canvas.clipRect(0, 0, width, height)
        for (i in visible) {
            val top = tops[i] * zoom - y + inset
            rect.set(-x, top, width * zoom - x, top + width * ratios[i] * zoom)
            val bitmap = bitmaps[i]
            if (bitmap != null) canvas.drawBitmap(bitmap, null, rect, smooth) else canvas.drawRect(rect, paper)
            request(i)
        }
    }

    private fun request(page: Int) {
        val source = pages ?: return
        // Sharp enough for the zoom level, within a fixed memory budget per page.
        val wanted = minOf(width * zoom, sqrt(MAX_PIXELS / ratios[page]).toFloat()).toInt().coerceAtLeast(1)
        val have = bitmaps[page]
        if (have != null && (have.width >= wanted * 0.95f || source is ImagePages)) return
        if (closed || scaling.isInProgress || page in broken || !pending.add(page)) return
        worker.execute {
            val skipped = page !in visible || closed
            val bitmap = if (skipped) null else runCatching { source.render(page, wanted) }.getOrNull()
            post {
                pending.remove(page)
                if (bitmap != null) {
                    bitmaps[page] = bitmap
                    bitmaps.keys.retainAll { it in visible.first - 1..visible.last + 1 }
                } else if (!skipped) broken.add(page)
                invalidate()
            }
        }
    }
}
