package noteworks.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipInputStream

class LibraryTest {
    private val root: File = Files.createTempDirectory("noteworks-core").toFile()
    private var lib = Library(root)

    @After fun clean() { root.deleteRecursively() }

    private fun add(name: String, folder: String = INBOX, text: String = "x") = lib.add(ByteArrayInputStream(text.toByteArray()), folder, name)
    private fun paths() = lib.snapshot().files.map { it.path }.sorted()
    private fun fails(block: () -> Unit) { assertThrows(LibraryException::class.java) { block() } }

    @Test fun addingNeverOverwrites() {
        assertEquals("Inbox/a.pdf", add("a.pdf", text = "one"))
        assertEquals("Inbox/A (2).pdf", add("A.pdf", text = "two"))
        assertEquals("one", File(root, "Inbox/a.pdf").readText())
    }

    @Test fun failedCopyLeavesNothingBehind() {
        val broken = object : InputStream() { override fun read(): Int = throw IOException("cut off") }
        assertThrows(IOException::class.java) { lib.add(broken, INBOX, "a.pdf") }
        assertTrue(paths().isEmpty())
        assertEquals(0, File(root, ".noteworks/tmp").list()!!.size)
    }

    @Test fun pathsOutsideTheLibraryAreRefused() {
        for (p in listOf("../x", "Inbox/../../x", ".noteworks/data.tsv", "..\\x")) {
            fails { lib.trash(p) }
            fails { lib.file(p) }
        }
        assertEquals("Inbox/_.._evil.txt", add("/../evil.txt"))
        assertEquals("Inbox/Untitled", add(".."))
    }

    @Test fun longNamesAreShortenedAndKeepTheirType() {
        val name = nameOf(add("සිංහල".repeat(60) + ".pdf"))
        assertTrue(name.endsWith(".pdf") && name.toByteArray().size <= 200)
    }

    @Test fun folderChangesKeepKeywordsAcrossRestart() {
        lib.createFolder("", "Bills"); lib.createFolder("Bills", "Power"); lib.createFolder("", "Home")
        lib.setKeywords("Bills/Power", listOf("CEB", "ceb", " "))
        add("jan.pdf", "Bills/Power")
        lib.rename("Bills", "bills")
        assertEquals("Home/bills", lib.move("bills", "Home"))
        fails { lib.move("Home", "Home/bills") }
        val id = lib.trash("Home/bills")
        lib = Library(root)
        assertFalse(lib.snapshot().folders.any { it.path == "Home/bills" })
        lib.restore(id)
        lib = Library(root)
        assertEquals(listOf("ceb"), lib.snapshot().folders.first { it.path == "Home/bills/Power" }.keywords)
        assertEquals(listOf("Home/bills/Power/jan.pdf"), paths())
    }

    @Test fun projectDescriptionsFollowRenameTrashAndRestart() {
        lib.createFolder("", "Thesis"); lib.setAbout("Thesis", "Final year\n\tresearch  ")
        lib.setKeywords("Thesis", listOf("survey"))
        lib.rename("Thesis", "Research")
        lib = Library(root)
        val id = lib.trash("Research")
        lib = Library(root)
        lib.restore(id)
        lib = Library(root)
        val project = lib.snapshot().folders.first { it.path == "Research" }
        assertEquals("Final year research", project.about)
        assertEquals(listOf("survey"), project.keywords)
        lib.setAbout("Research", "")
        assertEquals("", Library(root).snapshot().folders.first { it.path == "Research" }.about)
        assertTrue(isProject("Research") && !isProject(INBOX) && !isProject("Research/Data"))
    }

    @Test fun librariesSavedByVersion1StillLoad() {
        lib.createFolder("", "Bills")
        File(root, ".noteworks/data.tsv").writeText("K\tBills\tceb,water\n")
        assertEquals(listOf("ceb", "water"), Library(root).snapshot().folders.first { it.path == "Bills" }.keywords)
    }

    @Test fun restoreRecreatesFoldersAndAvoidsClashes() {
        lib.createFolder("", "Work")
        add("a.txt", "Work", "old")
        val old = lib.trash("Work/a.txt")
        add("a.txt", "Work", "new")
        assertEquals("Work/a (2).txt", lib.restore(old))
        val new = lib.trash("Work/a.txt")
        lib.trash("Work")
        assertEquals("Work/a.txt", lib.restore(new))
        assertEquals("new", lib.readNote("Work/a.txt"))
    }

    @Test fun inboxIsProtectedAndEmptyingTrashKeepsTheRest() {
        fails { lib.trash("inbox") }
        fails { lib.rename(INBOX, "x") }
        add("keep.pdf"); lib.trash(add("drop.pdf")); lib.emptyTrash()
        assertEquals(listOf("Inbox/keep.pdf"), paths())
        assertTrue(lib.snapshot().trash.isEmpty())
        assertEquals(0, File(root, ".noteworks/trash").list()!!.size)
    }

    @Test fun notesSaveAndSearch() {
        val p = lib.createNote(INBOX, "Ideas")
        lib.writeNote(p, "Buy a සිංහල dictionary")
        assertEquals("Buy a සිංහල dictionary", lib.readNote(p))
        assertEquals(setOf(p), lib.searchNotes("DICTIONARY").keys)
        fails { lib.createNote(INBOX, "a/b") }
        File(root, "Inbox/old.txt").writeBytes(byteArrayOf(0x63, 0xE9.toByte()))
        fails { lib.readNote("Inbox/old.txt") }
    }

    @Test fun suggestionsMatchThePcApp() {
        for (f in listOf("Uni", "Invoices", "Money")) lib.createFolder("", f)
        add("Physics thermodynamics lecture 1.pdf", "Uni")
        lib.setKeywords("Money", listOf("bank statement"))
        for (n in listOf("Invoice_Dialog.pdf", "bank-statement-march.pdf", "thermodynamics lecture 2.pdf", "IMG_2231.png")) add(n)
        assertEquals(
            mapOf("Inbox/Invoice_Dialog.pdf" to "Invoices", "Inbox/bank-statement-march.pdf" to "Money", "Inbox/thermodynamics lecture 2.pdf" to "Uni", "Inbox/IMG_2231.png" to null),
            lib.suggest().associate { it.path to it.folder },
        )
    }

    @Test fun exportHoldsFilesButNotAppData() {
        lib.createFolder("", "Empty"); add("a.txt", text = "hello"); lib.trash(add("gone.txt"))
        val bytes = ByteArrayOutputStream().also { lib.exportZip(it) }.toByteArray()
        val names = ArrayList<String>()
        ZipInputStream(bytes.inputStream()).use { z -> generateSequence { z.nextEntry }.forEach { names += it.name } }
        assertEquals(listOf("Empty/", "Inbox/", "Inbox/a.txt"), names.sorted())
    }
}
