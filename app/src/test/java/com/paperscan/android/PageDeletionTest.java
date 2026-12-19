package com.paperscan.android;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import static org.junit.Assert.*;

public class PageDeletionTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File scan(int count) throws IOException {
        File dir = temp.newFolder("scan-test");
        for (int i = 0; i < count; i++) write(page(dir, i), "image-" + i);
        write(new File(dir, "document.pdf"), "original PDF");
        write(new File(dir, "title.txt"), "My scan");
        write(new File(dir, "ocr.txt"), "old OCR");
        write(new File(dir, "pdf-ocr.txt"), "old PDF OCR");
        write(new File(dir, "searchable-v2-eng.pdf"), "old searchable PDF");
        return dir;
    }

    private static File page(File dir, int n) {
        return new File(dir, String.format(Locale.US, "page-%03d.jpg", n + 1));
    }

    private static void write(File file, String value) throws IOException {
        Files.write(file.toPath(), value.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void writePdf(File source, File target) throws IOException {
        assertEquals("original PDF", read(source));
        write(target, "replacement PDF");
    }

    private void checkDelete(int selected, String first, String second) throws IOException {
        File dir = scan(3);
        PageDeletion.remove(dir, 3, selected, "My scan", PageDeletionTest::writePdf);
        assertEquals(first, read(page(dir, 0)));
        assertEquals(second, read(page(dir, 1)));
        assertFalse(page(dir, 2).exists());
        assertEquals("My scan", read(new File(dir, "title.txt")));
        assertEquals("replacement PDF", read(new File(dir, "document.pdf")));
        assertFalse(new File(dir, "ocr.txt").exists());
        assertFalse(new File(dir, "pdf-ocr.txt").exists());
        assertFalse(new File(dir, "searchable-v2-eng.pdf").exists());
        assertArrayEquals(new String[]{"scan-test"}, temp.getRoot().list());
    }

    @Test public void deleteFirst() throws IOException { checkDelete(0, "image-1", "image-2"); }
    @Test public void deleteMiddle() throws IOException { checkDelete(1, "image-0", "image-2"); }
    @Test public void deleteLast() throws IOException { checkDelete(2, "image-0", "image-1"); }

    @Test public void neverDeleteFinalPage() throws IOException {
        File dir = scan(1);
        try {
            PageDeletion.remove(dir, 1, 0, "My scan", PageDeletionTest::writePdf);
            fail("Expected rejection");
        } catch (IOException expected) {
            assertEquals("image-0", read(page(dir, 0)));
            assertEquals("original PDF", read(new File(dir, "document.pdf")));
        }
    }

    @Test public void failedPdfPreservesOriginal() throws IOException {
        File dir = scan(3);
        try {
            PageDeletion.remove(dir, 3, 1, "My scan", (source, target) -> {
                write(target, "incomplete PDF");
                throw new IOException("Simulated write failure");
            });
            fail("Expected failure");
        } catch (IOException expected) {
            assertEquals("Simulated write failure", expected.getMessage());
            for (int i = 0; i < 3; i++) assertEquals("image-" + i, read(page(dir, i)));
            assertEquals("old OCR", read(new File(dir, "ocr.txt")));
            assertEquals("original PDF", read(new File(dir, "document.pdf")));
            assertArrayEquals(new String[]{"scan-test"}, temp.getRoot().list());
        }
    }

    @Test public void recoverInterruptedSwap() throws IOException {
        File dir = scan(3);
        File backup = new File(temp.getRoot(), "page-delete-backup-scan-test");
        assertTrue(dir.renameTo(backup));
        File stage = temp.newFolder("page-delete-stage-interrupted");
        write(page(stage, 0), "staged image");
        PageDeletion.recover(temp.getRoot());
        assertFalse(backup.exists());
        assertFalse(stage.exists());
        assertEquals("image-1", read(page(dir, 1)));
        assertEquals("original PDF", read(new File(dir, "document.pdf")));
    }

    @Test public void recoverAfterPublicationKeepsReplacement() throws IOException {
        File dir = scan(3);
        File backup = new File(temp.getRoot(), "page-delete-backup-scan-test");
        assertTrue(dir.renameTo(backup));
        assertTrue(dir.mkdir());
        write(page(dir, 0), "remaining page");
        write(new File(dir, "document.pdf"), "replacement PDF");
        PageDeletion.recover(temp.getRoot());
        assertFalse(backup.exists());
        assertEquals("remaining page", read(page(dir, 0)));
        assertEquals("replacement PDF", read(new File(dir, "document.pdf")));
    }

    @Test public void appendInOrder() throws IOException {
        File dir=scan(2);
        PageDeletion.append(dir,2,"My scan",2,(i,f)->write(f,"new-"+i),PageDeletionTest::writePdf);
        assertEquals("image-0",read(page(dir,0)));
        assertEquals("image-1",read(page(dir,1)));
        assertEquals("new-0",read(page(dir,2)));
        assertEquals("new-1",read(page(dir,3)));
        assertEquals("old OCR",read(new File(dir,"ocr.txt")));
        assertFalse(new File(dir,"searchable-v2-eng.pdf").exists());
    }
    @Test public void failedAppendKeepsScan() throws IOException {
        File dir=scan(1);
        assertThrows(IOException.class,()->PageDeletion.append(dir,1,"My scan",1,(i,f)->{},PageDeletionTest::writePdf));
        assertEquals("original PDF",read(new File(dir,"document.pdf")));
        assertFalse(page(dir,1).exists());
        assertTrue(new File(dir,"searchable-v2-eng.pdf").exists());
    }
    @Test public void enforceLimit() throws IOException {
        File dir=scan(20);
        assertThrows(IOException.class,()->PageDeletion.append(dir,20,"My scan",1,(i,f)->write(f,"new"),PageDeletionTest::writePdf));
    }
}
