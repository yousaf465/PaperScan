package com.paperscan.android;
import org.junit.Test;
import static org.junit.Assert.*;
public class FolderOrderTest {
    @Test public void pdfFolders(){
        assertTrue(FolderOrder.pdf("Old.PDF"));
        assertFalse(FolderOrder.pdf(".hidden.pdf"));
        assertFalse(FolderOrder.pdf("file.pdf.jpg"));
        assertEquals("Scan",FolderOrder.partTitle("Scan",0,20));
        assertEquals("Scan (pages 21–25)",FolderOrder.partTitle("Scan",20,25));
    }
    @Test public void numericPages(){
        assertTrue(FolderOrder.compare("scan-p2.jpg","scan-p10.jpg")<0);
        assertTrue(FolderOrder.compare("page-001.png","page-02.png")<0);
        assertEquals(0,FolderOrder.compare("1.jpg","1.jpg"));
    }
    @Test public void supportedFiles(){
        assertTrue(FolderOrder.accept("Scan.JPEG"));
        assertTrue(FolderOrder.accept("Scan.PNG"));
        assertFalse(FolderOrder.accept("scan.pdf"));
        assertFalse(FolderOrder.accept(".hidden.jpg"));
    }
}
