package com.paperscan.android;
import org.junit.Test;
import static org.junit.Assert.*;
public class ScanExportTest {
    @Test public void reduceOversizedFiles(){
        assertEquals(1000000,ScanExport.LIMIT);
        for(long bytes:new long[]{1000000,2000000,50000000}){
            int edge=2200;
            for(int i=0;i<15&&edge>320;i++){
                int next=ScanExport.nextEdge(edge,bytes);
                assertTrue(next<edge);
                edge=next;
            }
            assertEquals(320,edge);
        }
    }
}
