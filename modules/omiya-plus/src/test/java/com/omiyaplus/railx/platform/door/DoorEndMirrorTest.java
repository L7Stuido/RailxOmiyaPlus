package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import com.omiyaplus.railx.platform.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class DoorEndMirrorTest {
    private static PlatformCurve line(int a,int b){return new PlatformCurve(UUID.randomUUID(),new BlockPos(0,64,a),new BlockPos(0,64,b),Direction.SOUTH,Direction.SOUTH,0,0);}
    private static DoorConfig reversed(){var c=DoorConfig.DEFAULT;return new DoorConfig(c.spacing(),c.lateral(),c.height(),c.margin(),c.shift(),true,c.flashHz(),c.endModel(),c.middleModel(),"","");}
    @Test void twoEndsMirrorAcrossMultipleNodesAndReverseKeepsOpeningsInward(){
        var a=line(0,24);var b=line(24,48);var curves=List.of(a,b);var doors=DoorPaths.place(curves,a.start(),DoorConfig.DEFAULT);
        assertTrue(doors.getFirst().mirrored);assertFalse(doors.getLast().mirrored);
        assertTrue(doors.subList(1,doors.size()-1).stream().noneMatch(d->d.mirrored||d.end));
        var flip=DoorPaths.reposition(curves,doors,reversed());
        assertFalse(flip.getFirst().mirrored);assertTrue(flip.getLast().mirrored);
        for(int i:new int[]{0,doors.size()-1}){
            int direction=i==0?1:-1;
            assertEquals(0,doors.get(i).world(new Vec3(direction,0,0)).distanceTo(flip.get(i).world(new Vec3(-direction,0,0))),1e-8);
            assertEquals(doors.get(i).motion.phase,flip.get(i).motion.phase,1e-8);
        }
    }
    @Test void xReflectionDoesNotTurnPlatformFacingSideAround(){
        var along=new Vec3(.6,0,.8);var origin=new Vec3(20,70,-30);
        var d=new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),.5,false,true,origin,along,"builtin:end",true);
        var local=new Vec3(2,.5,.25);var expected=origin.add(along.scale(-2)).add(-.8*.25,.5,.6*.25);
        assertEquals(expected,d.world(local));
        var matrix=d.transform().transformPosition(local.toVector3f());
        assertTrue(expected.distanceTo(origin.add(matrix.x,matrix.y,matrix.z))<1e-6);
        assertEquals(-1,d.transform().determinant3x3(),1e-6);
        var loaded=DoorInstance.load(d.save());assertTrue(loaded.mirrored);assertEquals(d.world(local),loaded.world(local));
    }
    @Test void oldSavesUpgradeEndsWithoutMovingOrResettingDoors(){
        var a=line(0,48);var legacyConfig=new DoorConfig(6,.72,0,3,0,false,2,"builtin:end","builtin:middle","","");
        var placed=DoorPaths.place(List.of(a),a.start(),legacyConfig);var old=new ArrayList<DoorInstance>();
        for(var d:placed){var nbt=d.save();nbt.remove("Mirrored");var legacy=DoorInstance.load(nbt);legacy.motion.phase=.4;old.add(legacy);}
        var updated=DoorPaths.mirrorEnds(List.of(a),old,legacyConfig);
        assertTrue(updated.getFirst().mirrored);assertFalse(updated.getLast().mirrored);
        for(int i=0;i<old.size();i++){assertEquals(old.get(i).id,updated.get(i).id);assertEquals(old.get(i).origin,updated.get(i).origin);assertSame(old.get(i).motion,updated.get(i).motion);}
        assertEquals(updated,DoorPaths.mirrorEnds(List.of(a),updated,DoorConfig.DEFAULT));
    }
    @Test void branchJunctionsRemainMiddleModelsAndOnlyOuterEndsMirror(){
        var a=line(0,24);var b=line(24,48);var branch=new PlatformCurve(UUID.randomUUID(),a.end(),new BlockPos(24,64,24),Direction.EAST,Direction.EAST,0,0);
        var curves=List.of(a,b,branch);var doors=DoorPaths.place(curves,a.start(),DoorConfig.DEFAULT);
        assertEquals(3,doors.stream().filter(d->d.end).count());assertTrue(doors.stream().filter(d->!d.end).noneMatch(d->d.mirrored));
        assertEquals(doors,DoorPaths.mirrorEnds(curves,doors,DoorConfig.DEFAULT));
    }
    @Test void mirroredAnimatedCollisionAndAntiPinchFollowTheReflectedLeaf()throws Exception{
        var root=JsonParser.parseString(new String(DoorAssets.read(Path.of("."),"builtin:end"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        root.add("elements",JsonParser.parseString("""
            [{"uuid":"panel","from":[-48,0,-2],"to":[-16,32,2],"faces":{}}]
            """));
        root.add("outliner",JsonParser.parseString("""
            [{"uuid":"slide","origin":[0,0,0],"children":["panel"]}]
            """));
        root.add("animations",JsonParser.parseString("""
            [{"name":"open","length":1,"animators":{"slide":{"keyframes":[
            {"channel":"position","time":0,"data_points":[{"x":0,"y":0,"z":0}]},
            {"channel":"position","time":1,"data_points":[{"x":32,"y":0,"z":0}]}]}}}]
            """));
        var model=DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var d=new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),.5,false,true,Vec3.ZERO,new Vec3(1,0,0),"builtin:end",true);
        var right=new AABB(1.4,.1,-.1,1.6,1.8,.1);var left=right.move(-3,0,0);
        assertTrue(DoorCollision.boxes(d,model,0,false).stream().anyMatch(b->b.intersects(right)));
        assertFalse(DoorCollision.boxes(d,model,0,false).stream().anyMatch(b->b.intersects(left)));
        assertFalse(DoorCollision.boxes(d,model,1,false).stream().anyMatch(b->b.intersects(right)));
        d.motion.phase=1;assertTrue(DoorCollision.safePhase(d,model,0,List.of(right))>0);
        assertEquals(0,DoorCollision.safePhase(d,model,0,List.of(left)),1e-8);
        var proxy=DoorModel.fromProxy(model.collisionProxy());assertEquals(DoorCollision.boxes(d,model,.4,false),DoorCollision.boxes(d,proxy,.4,false));
    }
}
