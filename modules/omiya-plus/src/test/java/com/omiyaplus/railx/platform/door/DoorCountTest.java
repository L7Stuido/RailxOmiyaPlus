package com.omiyaplus.railx.platform.door;

import com.omiyaplus.railx.platform.PlatformCurve;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoorCountTest {
    private static PlatformCurve line(int a,int b){return new PlatformCurve(UUID.randomUUID(),new BlockPos(0,64,a),new BlockPos(0,64,b),Direction.SOUTH,Direction.SOUTH,0,0);}
    private static DoorConfig config(int count,double spacing,double shift,boolean reverse){
        var c=DoorConfig.DEFAULT;
        return new DoorConfig(spacing,c.lateral(),c.height(),c.margin(),shift,reverse,c.flashHz(),c.endModel(),c.middleModel(),"","",count);
    }
    private static void centered(List<PlatformCurve> curves,DoorConfig config){
        var root=curves.getFirst().start();var path=DoorPaths.paths(curves,root).getFirst();
        var points=DoorPaths.sample(path,config);double length=points.getLast().distance();
        var doors=DoorPaths.place(curves,root,config);
        assertEquals(config.count(),doors.size());
        double first=(length-(config.count()-1)*config.spacing())/2;
        for(int i=0;i<doors.size();i++)assertTrue(doors.get(i).origin.distanceTo(DoorPaths.at(points,first+i*config.spacing()).position())<1e-8);
        assertEquals(2,doors.stream().filter(d->d.end).count());
        assertTrue(doors.subList(1,doors.size()-1).stream().allMatch(d->!d.end));
        assertNotEquals(doors.getFirst().mirrored,doors.getLast().mirrored);
    }
    @Test void fixedCountCentersAcrossUnequalNodeSpans(){
        var curves=List.of(line(0,18),line(18,60));
        centered(curves,config(5,6,12,false));centered(curves,config(6,6,-12,true));
        var c=config(5,6,0,false);var a=DoorPaths.place(curves,curves.getFirst().start(),c);
        var b=DoorPaths.place(curves,curves.getLast().end(),c);
        assertEquals(a.stream().map(d->d.origin).toList(),b.stream().map(d->d.origin).toList());
    }
    @Test void curvedBaselineUsesArcDistanceAndKeepsFacing(){
        var c=new PlatformCurve(UUID.randomUUID(),new BlockPos(0,64,0),new BlockPos(16,64,64),Direction.SOUTH,Direction.SOUTH,0,0,
            new Vec3(.5,64,.5),new Vec3(.5,64,22),new Vec3(16.5,64,43),new Vec3(16.5,64,64.5));
        centered(List.of(c),config(7,6,9,false));
        var normal=DoorPaths.place(List.of(c),c.start(),config(7,6,0,false));
        var reverse=DoorPaths.place(List.of(c),c.start(),config(7,6,0,true));
        for(int i=0;i<normal.size();i++){
            assertEquals(normal.get(i).origin,reverse.get(i).origin);
            assertEquals(-1,normal.get(i).along.dot(reverse.get(i).along),1e-8);
        }
    }
    @Test void countAndLegacyDefaultsSurviveSaveAndNetworkNbt(){
        var c=config(11,3.5,4,true);assertEquals(c,DoorConfig.load(c.save()));
        var old=c.save();old.remove("Count");assertEquals(0,DoorConfig.load(old).count());
        var g=new DoorGroup(UUID.randomUUID(),BlockPos.ZERO,c);
        assertEquals(c,DoorGroup.load(g.save()).config);
        assertEquals(c,DoorGroup.load(g.snapshot()).config);
    }
    @Test void tooManyDoorsDoNotSilentlyDropCountOrChangeSpacing(){
        var c=line(0,24);
        assertThrows(IllegalArgumentException.class,()->DoorPaths.place(List.of(c),c.start(),config(5,6,0,false)));
        centered(List.of(c),config(4,6,0,false));
        centered(List.of(c),config(2,6,0,false));
    }
    @Test void fixedCountRejectsAmbiguousBranchesInsteadOfMultiplyingCount(){
        var a=line(0,24);var b=line(24,48);
        var branch=new PlatformCurve(UUID.randomUUID(),a.end(),new BlockPos(24,64,24),Direction.EAST,Direction.EAST,0,0);
        assertThrows(IllegalArgumentException.class,()->DoorPaths.place(List.of(a,b,branch),a.start(),config(3,6,0,false)));
    }
    @Test void countBoundsAreEnforcedOnUntrustedConfiguration(){
        for(int n:new int[]{-1,1,257,Integer.MAX_VALUE}){
            var tag=DoorConfig.DEFAULT.save();tag.putInt("Count",n);
            assertThrows(IllegalArgumentException.class,()->DoorConfig.load(tag));
        }
        assertEquals(256,config(256,.5,0,false).count());
    }
    @Test void automaticModeRetainsItsExistingShiftAndCount(){
        var c=line(0,62);var curves=List.of(c);
        var a=DoorPaths.place(curves,c.start(),config(0,6,0,false));
        var b=DoorPaths.place(curves,c.start(),config(0,6,1,false));
        assertEquals(10,a.size());assertEquals(a.size(),b.size());
        assertEquals(1,b.getFirst().origin.subtract(a.getFirst().origin).z,1e-8);
    }
}
