package com.omiyaplus.railx.switches.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryCacheTest {
    @TempDir Path directory;
    @Test void aNewCacheInstanceRestoresDiskDataAndRejectsTruncatedEntries()throws Exception{
        var first=new TurnoutGeometryCache(directory);byte[] data=new byte[1024*1024];new java.util.Random(12).nextBytes(data);
        first.put("one",data);assertArrayEquals(data,first.read("one"));assertEquals(0,first.diskHits);
        var afterRestart=new TurnoutGeometryCache(directory);assertArrayEquals(data,afterRestart.read("one"));assertEquals(1,afterRestart.diskHits);
        Files.write(directory.resolve("v"+TurnoutGeometryCache.VERSION+"/one.gz"),new byte[]{1,2,3});
        assertThrows(IOException.class,()->new TurnoutGeometryCache(directory).read("one"));
    }
    @Test void memoryBudgetEvictsOldEntriesWithoutLosingTheirDiskCopy()throws Exception{
        var cache=new TurnoutGeometryCache(directory);byte[] a=new byte[35*1024*1024];a[0]=1;cache.put("old",a);byte[] b=a.clone();b[0]=2;cache.put("new",b);
        assertTrue(cache.storedBytes<=TurnoutGeometryCache.MEMORY_LIMIT);assertEquals(1,cache.read("old")[0]);assertEquals(1,cache.diskHits);assertEquals(2,cache.read("new")[0]);assertTrue(cache.storedBytes<=TurnoutGeometryCache.MEMORY_LIMIT);
    }
}
