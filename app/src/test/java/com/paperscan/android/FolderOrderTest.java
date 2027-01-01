package com.paperscan.android;
import org.junit.Test;
import static org.junit.Assert.*;
public class FolderOrderTest {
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
