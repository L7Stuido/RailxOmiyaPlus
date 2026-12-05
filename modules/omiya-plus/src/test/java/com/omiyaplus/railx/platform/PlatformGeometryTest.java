package com.omiyaplus.railx.platform;

import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PlatformGeometryTest {
    private static PlatformCurve curve(BlockPos a,BlockPos b,Direction start,Direction end){return new PlatformCurve(UUID.randomUUID(),a,b,start,end,0,0);}
    @Test void straightSolidMatchesMigratedModelAcrossChunks(){
        var c=curve(new BlockPos(-32,20,-32),new BlockPos(-32,20,32),Direction.SOUTH,Direction.SOUTH);
        var g=new PlatformGeometry(c);assertEquals(64,g.length,1e-8);
        assertEquals(-32.5,g.bounds.minX+.02,1e-7);assertEquals(-30.5,g.bounds.maxX-.02,1e-7);
        var index=new PlatformIndex();index.put(c);
        assertFalse(index.collisions(new AABB(-31.8,20.9,0,-31.2,21.1,.6)).isEmpty());
        assertTrue(index.collisions(new AABB(-30.4,20.9,0,-30.1,21.1,.6)).isEmpty());
        assertTrue(index.collisions(new AABB(-31.8,21.02,0,-31.2,21.1,.6)).isEmpty());
    }
    @Test void curvedDeckSupportsBothEdgesAndCenter(){
        var c=curve(new BlockPos(0,40,0),new BlockPos(24,40,24),Direction.SOUTH,Direction.EAST);
        var g=new PlatformGeometry(c);var index=new PlatformIndex();index.put(c);
        for(double s=1;s<g.length-1;s+=.31)for(double side:new double[]{-.98,0,.98}){
            Vec3 p=g.point(s,side,PlatformGeometry.TOP);
            assertFalse(index.collisions(new AABB(p.x-.01,p.y-.01,p.z-.01,p.x+.01,p.y+.01,p.z+.01)).isEmpty(),"hole at "+s+" / "+side);
        }
        for(double s=1;s<g.length-1;s+=.7){
            Vec3 a=g.point(s,0,0),b=g.point(s+.5,0,0);assertEquals(.5,a.distanceTo(b),.002);
        }
    }
    @Test void sameEndpointsInReverseProduceSamePhysicalCenterline(){
        var a=new BlockPos(-20,8,-30);var b=new BlockPos(10,8,5);
        var forward=curve(a,b,Direction.SOUTH,Direction.EAST);var reverse=curve(b,a,Direction.EAST,Direction.SOUTH);
        for(double t=0;t<1;t+=.01)assertTrue(forward.position(t).distanceTo(reverse.position(1-t))<1e-8);
    }
    @Test void cachedPiecesAreRetainedUntilInputChanges(){
        var c=curve(BlockPos.ZERO,new BlockPos(0,0,32),Direction.SOUTH,Direction.SOUTH);
        var index=new PlatformIndex();index.put(c);var original=index.geometry(c.id());long builds=index.builds;
        index.put(PlatformCurve.load(c.save()));assertSame(original,index.geometry(c.id()));assertEquals(builds,index.builds);
        index.remove(c.id());assertTrue(index.collisions(new AABB(-1,0,15,2,1,16)).isEmpty());
    }
    @Test void persistedGraphSurvivesReloadAndSplitsOnlyOnRemoval(){
        var data=new PlatformData();var a=BlockPos.ZERO;var b=new BlockPos(0,0,16);var c=new BlockPos(0,0,32);
        data.put(curve(a,b,Direction.SOUTH,Direction.SOUTH));data.put(curve(b,c,Direction.SOUTH,Direction.SOUTH));
        var loaded=PlatformData.load(data.snapshot(),null);
        assertEquals(Set.of(a,b,c),loaded.connected(a));assertEquals(2,loaded.curves().size());
        loaded.removeAt(a);assertEquals(Set.of(b,c),loaded.connected(b));assertEquals(Set.of(a),loaded.connected(a));
    }
    @Test void crossingWithoutSharedNodesDoesNotMergeStations(){
        var data=new PlatformData();var a=new BlockPos(-16,0,0);var b=new BlockPos(16,0,0);var c=new BlockPos(0,0,-16);var d=new BlockPos(0,0,16);
        data.put(curve(a,b,Direction.EAST,Direction.EAST));data.put(curve(c,d,Direction.SOUTH,Direction.SOUTH));
        assertEquals(Set.of(a,b),data.connected(a));assertEquals(Set.of(c,d),data.connected(c));
    }
    @Test void constraintsRejectUnsupportedOrUnboundedInput(){
        assertThrows(IllegalArgumentException.class,()->curve(BlockPos.ZERO,new BlockPos(1,0,0),Direction.EAST,Direction.EAST));
        assertThrows(IllegalArgumentException.class,()->curve(BlockPos.ZERO,new BlockPos(0,0,257),Direction.SOUTH,Direction.SOUTH));
        assertThrows(IllegalArgumentException.class,()->curve(BlockPos.ZERO,new BlockPos(0,1,16),Direction.SOUTH,Direction.SOUTH));
        assertThrows(IllegalArgumentException.class,()->curve(BlockPos.ZERO,new BlockPos(0,0,16),Direction.UP,Direction.SOUTH));
    }
    @Test void clientSnapshotRemovalAndWorldIsolation(){
        PlatformClientState.clear();var data=new PlatformData();var c=curve(BlockPos.ZERO,new BlockPos(0,0,16),Direction.SOUTH,Direction.SOUTH);data.put(c);
        PlatformClientState.accept("test:a",data.snapshot());var index=PlatformClientState.get("test:a");var old=index.geometry(c.id());
        PlatformClientState.accept("test:a",data.snapshot());assertSame(old,index.geometry(c.id()));assertNull(PlatformClientState.get("test:b"));
        data.removeAt(BlockPos.ZERO);PlatformClientState.accept("test:a",data.snapshot());assertTrue(PlatformClientState.get("test:a").isEmpty());
        PlatformClientState.clear();assertNull(PlatformClientState.get("test:a"));
    }
}
