package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import com.omiyaplus.railx.platform.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class DoorSystemTest {
    private static PlatformCurve line(int a,int b){return new PlatformCurve(UUID.randomUUID(),new BlockPos(0,64,a),new BlockPos(0,64,b),Direction.SOUTH,Direction.SOUTH,0,0);}
    private static DoorInstance door(Vec3 pos,Vec3 dir){return new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),.5,false,false,pos,dir,"builtin:middle");}
    @Test void builtinHasTexturesBonesAndRealOpenAnimation() {
        DoorAssets.builtins();var m=DoorAssets.model("builtin:middle");
        assertEquals(26,m.cubes.size());assertEquals(6,m.bones.size());assertEquals(24,m.ticks(),.001);assertEquals(6,m.width,1e-5);
        assertTrue(m.solids.size()>5);assertTrue(m.cubes.stream().anyMatch(DoorModel.Cube::glow));
        var d=door(Vec3.ZERO,new Vec3(1,0,0));var close=DoorCollision.boxes(d,m,0,false);var open=DoorCollision.boxes(d,m,1,false);
        AABB portal=new AABB(-2.2,.1,-.1,-1.6,1.2,.1);
        assertTrue(close.stream().anyMatch(b->b.intersects(portal)));assertFalse(open.stream().anyMatch(b->b.intersects(portal)));
    }
    @Test void ss43LeftMiddleAndRightOpenTowardsTheirOwnCabinets(){
        for(String id:List.of(DoorConfig.SS43_END,DoorConfig.SS43_MIDDLE,DoorConfig.SS43_END2)){
            var model=DoorAssets.model(id);
            var unit=door(Vec3.ZERO,new Vec3(1,0,0));
            assertEquals(20,model.ticks(),.001);
            assertEquals(1.25,model.closedBounds.getYsize(),.01);
            for(int side:new int[]{-1,1}){
                double x=side*2.2;
                var portal=new AABB(x-.04,.3,-.07,x+.04,.8,.07);
                boolean leaf=id.equals(DoorConfig.SS43_MIDDLE)||(side<0?id.equals(DoorConfig.SS43_END):id.equals(DoorConfig.SS43_END2));
                assertEquals(leaf,DoorCollision.boxes(unit,model,0,false).stream().anyMatch(b->b.intersects(portal)),id);
                assertFalse(DoorCollision.boxes(unit,model,1,false).stream().anyMatch(b->b.intersects(portal)),id);
            }
        }
    }
    @Test void continuousSpacingAcrossNodesAndNoDuplicateEndDoors(){
        var a=line(0,24);var b=line(24,48);var ds=DoorPaths.place(List.of(b,a),a.start(),DoorConfig.DEFAULT);
        assertEquals(9,ds.size());assertEquals(2,ds.stream().filter(d->d.end).count());
        assertEquals(DoorConfig.SS43_END2,ds.getFirst().model);assertEquals(DoorConfig.SS43_END,ds.getLast().model);
        assertTrue(ds.subList(1,ds.size()-1).stream().allMatch(d->!d.end&&d.model.equals(DoorConfig.SS43_MIDDLE)));
        for(int i=1;i<ds.size();i++)assertEquals(5,ds.get(i).origin.distanceTo(ds.get(i-1).origin),1e-6);
        var reverse=DoorPaths.place(List.of(a,b),b.end(),DoorConfig.DEFAULT);
        assertEquals(ds.stream().map(d->d.origin).toList(),reverse.stream().map(d->d.origin).toList());
    }
    @Test void onlyExplicitNodesJoinAndBranchesSplit(){
        var a=line(0,24);var b=line(24,48);
        var cross=new PlatformCurve(UUID.randomUUID(),new BlockPos(-24,64,24),new BlockPos(24,64,24),Direction.EAST,Direction.EAST,0,0);
        assertEquals(1,DoorPaths.paths(List.of(a,b,cross),a.start()).size());
        var branch=new PlatformCurve(UUID.randomUUID(),a.end(),new BlockPos(24,64,24),Direction.EAST,Direction.EAST,0,0);
        assertEquals(3,DoorPaths.paths(List.of(a,b,branch),a.start()).size());
        var placed=DoorPaths.place(List.of(a,b,branch),a.start(),DoorConfig.DEFAULT);
        assertEquals(3,placed.stream().filter(d->d.end).count(),"only real outer ends, never branch junctions");
        assertTrue(placed.stream().filter(d->!d.end).allMatch(d->d.model.equals(DoorConfig.SS43_MIDDLE)));
    }
    @Test void clampStopsAtContactAndRequiresAnOpenEdge(){
        DoorAssets.builtins();var m=DoorAssets.model("builtin:middle");var d=door(Vec3.ZERO,new Vec3(1,0,0));
        d.motion.phase=1;d.motion.open=false;AABB entity=new AABB(-2,.05,-.3,-1.5,1.8,.3);
        for(int i=0;i<30&&!d.motion.blocked;i++){
            double next=d.motion.next(m.ticks()),safe=DoorCollision.safePhase(d,m,next,List.of(entity));
            if(Math.abs(next-safe)>1e-7)d.motion.blocked=true;d.motion.phase=safe;
        }
        assertTrue(d.motion.blocked);assertTrue(d.motion.phase>0&&d.motion.phase<1);
        var saved=DoorMotion.load(d.motion.save());assertTrue(saved.blocked);assertFalse(saved.command(false));assertTrue(saved.blocked);
        assertTrue(saved.command(true));assertFalse(saved.blocked);saved.command(false);assertTrue(saved.moving());
    }
    @Test void diagonalAndFarCoordinateCollisionAligns(){
        DoorAssets.builtins();var m=DoorAssets.model("builtin:middle");
        for(int i=0;i<128;i++){
            double a=i*Math.PI/128;var dir=new Vec3(Math.cos(a),0,Math.sin(a));
            var d=door(new Vec3(24000000,90,-24000000),dir);
            var p=d.world(new Vec3(-1.8,.5,0));var q=new AABB(p.add(-.02,-.02,-.02),p.add(.02,.02,.02));
            assertTrue(DoorCollision.boxes(d,m,0,false).stream().anyMatch(b->b.intersects(q)),"angle "+i);
            assertFalse(DoorCollision.boxes(d,m,1,false).stream().anyMatch(b->b.intersects(q)),"open angle "+i);
        }
    }
    @Test void savedGroupRetainsIndependentBlockedState(){
        var g=new DoorGroup(UUID.randomUUID(),BlockPos.ZERO,DoorConfig.DEFAULT);g.inputs.put(BlockPos.ZERO,true);
        var d=door(Vec3.ZERO,new Vec3(1,0,0));d.motion.phase=.6;d.motion.blocked=true;g.doors.add(d);
        var restored=DoorGroup.load(g.save());assertEquals(g.id,restored.id);assertTrue(restored.doors.getFirst().motion.blocked);assertEquals(.6,restored.doors.getFirst().motion.phase);
    }
    @Test void modelRejectsExpressionsAndBadResources()throws Exception{
        var source=DoorAssets.read(Path.of("."),"builtin:middle");var root=JsonParser.parseString(new String(source,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        root.getAsJsonArray("textures").get(0).getAsJsonObject().addProperty("source","C:/secret.png");
        assertThrows(IllegalArgumentException.class,()->DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,()->new DoorConfig(Double.NaN,.5,0,3,0,false,2,"builtin:end","builtin:middle","",""));
    }
    @Test void packetAssemblyIsBoundedAndOrdered(){
        byte[] bytes=new byte[50000];new Random(1).nextBytes(bytes);String hash=DoorAssets.hash(bytes);
        var s=new DoorTransfer.Sending(BlockPos.ZERO,hash,false,bytes);var first=s.next();var a=new DoorTransfer.Assembly(first);
        assertNull(a.accept(first));assertThrows(IllegalArgumentException.class,()->a.accept(first));assertArrayEquals(bytes,a.accept(s.next()));
    }
    @Test void validatedDiskCacheRejectsTampering()throws Exception{
        var root=Files.createTempDirectory("omiya-doors-");var bytes=DoorAssets.read(Path.of("."),"builtin:middle");String hash=DoorAssets.hash(bytes);
        try{DoorAssets.store(root,hash,bytes,false);assertArrayEquals(bytes,DoorAssets.read(root,hash));
            Files.writeString(root.resolve(hash+".bin"),"bad");assertThrows(java.io.IOException.class,()->DoorAssets.read(root,hash));}
        finally{Files.deleteIfExists(root.resolve(hash+".bin"));Files.deleteIfExists(root);}
    }
    @Test void clientAnimationUsesFractionalTimeAndClampsExtrapolation(){
        var m=new DoorMotion();m.open=true;m.phase=.2;
        assertEquals(.2+.5/24,m.visual(.5,24),1e-10);assertEquals(.2+5d/24,m.visual(100,24),1e-10);
        m.blocked=true;assertEquals(.2,m.visual(100,24));
    }
    @Test void collisionSkeletonMatchesModelBeforeTexturesArrive(){
        var model=DoorAssets.model("builtin:middle");var proxy=DoorModel.fromProxy(model.collisionProxy());
        assertTrue(proxy.textures.isEmpty());var door=door(new Vec3(14,70,-20),new Vec3(.6,0,.8));
        for(double phase:new double[]{0,.37,1})assertEquals(DoorCollision.boxes(door,model,phase,false),DoorCollision.boxes(door,proxy,phase,false));
        var index=new DoorIndex(id->proxy);index.put(door);
        assertFalse(index.collisions(new AABB(door.origin.add(-10,0,-10),door.origin.add(10,3,10))).isEmpty());
    }
    @Test void rotatingPanelStopsAlongArcAndStepTeleportIsRejected()throws Exception{
        var root=JsonParser.parseString(new String(DoorAssets.read(Path.of("."),"builtin:middle"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        root.add("elements",JsonParser.parseString("""
            [{"uuid":"panel","from":[0,0,-1],"to":[32,32,1],"faces":{}}]
            """));
        root.add("outliner",JsonParser.parseString("""
            [{"uuid":"hinge","origin":[0,0,0],"children":["panel"]}]
            """));
        root.add("animations",JsonParser.parseString("""
            [{"name":"open","length":2,"animators":{"hinge":{"keyframes":[
            {"channel":"rotation","time":0,"data_points":[{"x":0,"y":0,"z":0}]},
            {"channel":"rotation","time":2,"data_points":[{"x":0,"y":90,"z":0}]}]}}}]
            """));
        var model=DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var d=door(Vec3.ZERO,new Vec3(1,0,0));d.motion.phase=1;
        double safe=DoorCollision.safePhase(d,model,0,List.of(new AABB(.97,.2,-1.03,1.03,1.8,-.97)));
        assertTrue(safe>.4&&safe<.65,"arc obstruction detected: "+safe);
        root.getAsJsonArray("animations").get(0).getAsJsonObject().getAsJsonObject("animators").getAsJsonObject("hinge").getAsJsonArray("keyframes").get(0).getAsJsonObject().addProperty("interpolation","step");
        assertThrows(IllegalArgumentException.class,()->DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    @Test void oggValidationChecksPagesHeadersAndChecksum()throws Exception{
        try(var input=DoorSystemTest.class.getResourceAsStream("/assets/create/sounds/desk_bell.ogg")){
            assertNotNull(input);byte[] bytes=input.readAllBytes();DoorAssets.validateSound(bytes);
            bytes[bytes.length-10]^=1;assertThrows(IllegalArgumentException.class,()->DoorAssets.validateSound(bytes));
        }
    }
    @Test void maximumGroupSnapshotFitsPacketQuota(){
        var group=new DoorGroup(UUID.randomUUID(),BlockPos.ZERO,DoorConfig.DEFAULT);
        for(int i=0;i<256;i++)group.doors.add(door(new Vec3(0,64,i*6),new Vec3(0,0,1)));
        for(int i=0;i<1024;i++)group.inputs.put(new BlockPos(i,64,0),false);
        var buffer=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try{buffer.writeNbt(group.snapshot());assertTrue(buffer.readableBytes()<1024*1024);assertNotNull(buffer.readNbt(net.minecraft.nbt.NbtAccounter.create(2*1024*1024)));}
        finally{buffer.release();}
    }
}

