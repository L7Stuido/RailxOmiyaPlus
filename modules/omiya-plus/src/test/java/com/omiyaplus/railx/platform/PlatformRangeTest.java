package com.omiyaplus.railx.platform;

import com.omiyaplus.railx.config.PlatformRenderConfig;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PlatformRangeTest {
    private PlatformCurve line(int length){
        return new PlatformCurve(UUID.randomUUID(),new BlockPos(0,60,0),new BlockPos(0,60,length),Direction.SOUTH,Direction.SOUTH,0,0,
            new Vec3(.5,60,1),new Vec3(.5,60,length/3d),new Vec3(.5,60,length*2/3d),new Vec3(.5,60,length));
    }
    @Test void fullLengthNativeCurveKeepsCollisionAndSaveAtDistantMiddle(){
        var c=line(256);var index=new PlatformIndex();index.put(c);var g=index.geometry(c.id());
        assertEquals(255,g.length,1e-8);assertEquals(c,PlatformCurve.load(c.save()));
        for(double s:new double[]{1,64,128,192,254}){
            var p=g.point(s,0,PlatformGeometry.TOP);
            assertFalse(index.collisions(new AABB(p.add(-.01,-.01,-.01),p.add(.01,.01,.01))).isEmpty());
        }
        assertThrows(IllegalArgumentException.class,()->line(257));
        assertDoesNotThrow(()->new PlatformGeometry(line(65)));
        long builds=index.builds;index.put(PlatformCurve.load(c.save()));assertEquals(builds,index.builds);
    }
    @Test void longBendAndDoorSamplingRemainContinuous(){
        var c=new PlatformCurve(UUID.randomUUID(),BlockPos.ZERO,new BlockPos(180,0,180),Direction.SOUTH,Direction.EAST,0,0,
            new Vec3(.5,0,1),new Vec3(.5,0,100),new Vec3(80,0,180.5),new Vec3(180,0,180.5));
        var g=new PlatformGeometry(c);assertTrue(g.length>192);assertTrue(g.length<384);
        var points=DoorPaths.sample(DoorPaths.paths(List.of(c),c.start()).getFirst(),DoorConfig.DEFAULT);
        assertTrue(points.size()>2000);assertTrue(points.getLast().distance()>192);
        var doors=DoorPaths.place(List.of(c),c.start(),DoorConfig.DEFAULT);
        assertTrue(doors.size()>32);assertTrue(doors.getFirst().mirrored);assertFalse(doors.getLast().mirrored);
        for(double s=1;s<g.length-1;s+=7)assertEquals(.5,g.point(s,0,0).distanceTo(g.point(s+.5,0,0)),.002);
    }
    @Test void distanceFollowsChunkSliderOrIndependentBlockOverride(){
        assertEquals(64,PlatformRenderConfig.blocks(0,4));assertEquals(128,PlatformRenderConfig.blocks(0,8));
        assertEquals(256,PlatformRenderConfig.blocks(0,16));assertEquals(512,PlatformRenderConfig.blocks(0,32));
        for(int chunks:new int[]{4,8,16,32})assertEquals(320,PlatformRenderConfig.blocks(320,chunks));
        assertEquals(4096,PlatformRenderConfig.blocks(4096,8));
    }
}
