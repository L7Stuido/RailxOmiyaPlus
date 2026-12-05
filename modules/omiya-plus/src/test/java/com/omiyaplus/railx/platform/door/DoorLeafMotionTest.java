package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoorLeafMotionTest {
    static DoorModel model(){DoorAssets.builtins();return DoorAssets.model("builtin:middle");}
    static DoorInstance door(){var d=new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),.5,false,false,Vec3.ZERO,new Vec3(1,0,0),"builtin:middle");d.motion.phase=1;return d;}
    static AABB obstacle(double x){return new AABB(x-.2,.05,-.3,x+.2,1.8,.3);}
    static void close(DoorInstance d,DoorModel m,List<AABB> obstacles){for(int i=0;i<40;i++)d.motion.advance(d,m,obstacles);}
    @Test void eitherLeafCanStopWithoutStoppingItsSibling(){
        var m=model();assertEquals(2,m.movingParts.size());
        for(double x:new double[]{-1.8,1.8}){
            var d=door();close(d,m,List.of(obstacle(x)));
            assertEquals(1,d.motion.parts().values().stream().filter(p->p.blocked&&p.phase>0&&p.phase<1).count());
            assertEquals(1,d.motion.parts().values().stream().filter(p->!p.blocked&&p.phase==0).count());
            assertFalse(d.motion.moving());assertTrue(d.motion.blocked);
            assertTrue(DoorCollision.boxes(d,m,d.motion.phases(m,0)).stream().anyMatch(b->b.intersects(obstacle(-x))),"unobstructed leaf closes physically");
            assertFalse(DoorCollision.boxes(d,m,d.motion.phases(m,0)).stream().anyMatch(b->b.intersects(obstacle(x))),"stopped leaf does not penetrate entity");
        }
    }
    @Test void bothLeavesAndEmptyDoorBehaveIndependently(){
        var m=model();var both=door();close(both,m,List.of(obstacle(-1.8),obstacle(1.8)));
        assertTrue(both.motion.parts().values().stream().allMatch(p->p.blocked&&p.phase>0));
        var empty=door();close(empty,m,List.of());assertTrue(empty.motion.parts().values().stream().allMatch(p->!p.blocked&&p.phase==0));
    }
    @Test void latchSurvivesSaveAndRemovalUntilOpenThenClose(){
        var m=model();var d=door();close(d,m,List.of(obstacle(-1.8)));
        var expected=d.motion.phases(m,0);d.motion=DoorMotion.load(d.motion.save());
        assertEquals(expected,d.motion.phases(m,0));close(d,m,List.of());assertEquals(expected,d.motion.phases(m,0));
        assertFalse(d.motion.command(false));assertEquals(expected,d.motion.phases(m,0));
        assertTrue(d.motion.command(true));for(int i=0;i<40;i++)d.motion.advance(d,m,List.of());
        assertTrue(d.motion.parts().values().stream().allMatch(p->!p.blocked&&p.phase==1));
        d.motion.command(false);close(d,m,List.of());assertTrue(d.motion.parts().values().stream().allMatch(p->p.phase==0&&!p.blocked));
    }
    @Test void clientMotionPacketKeepsAsymmetryAndExtrapolatesOnlyFreeLeaf(){
        var m=model();var d=door();while(!d.motion.blocked)d.motion.advance(d,m,List.of(obstacle(-1.8)));
        var group=new DoorGroup(UUID.randomUUID(),BlockPos.ZERO,DoorConfig.DEFAULT);group.doors.add(d);
        try{
            DoorClientState.accept(new DoorPackets.State("test",0,0,new net.minecraft.nbt.CompoundTag()));
            DoorClientState.accept(new DoorPackets.State("test",0,1,group.snapshot()));
            DoorClientState.accept(new DoorPackets.State("test",1,3,group.motionSnapshot()));
            var motion=DoorClientState.GROUPS.get(group.id).doors.getFirst().motion;
            var a=motion.phases(m,0);var b=motion.phases(m,2.5);
            for(int root:m.movingParts){if(motion.parts().get(root).blocked)assertEquals(a.get(root),b.get(root));else assertTrue(b.get(root)<a.get(root));}
            var proxy=DoorModel.fromProxy(m.collisionProxy());assertEquals(m.movingParts,proxy.movingParts);
            assertEquals(DoorCollision.boxes(d,m,a),DoorCollision.boxes(d,proxy,a));
        }finally{DoorClientState.clear();}
    }
    @Test void cachedCollisionInvalidatesWhenOnlyFreeLeafChanges(){
        var m=model();var d=door();while(!d.motion.blocked)d.motion.advance(d,m,List.of(obstacle(-1.8)));
        var index=new DoorIndex();index.put(d);var bounds=DoorCollision.bounds(d,m);
        var old=index.collisions(bounds).stream().map(s->s.bounds()).toList();double summary=d.motion.phase;
        close(d,m,List.of());assertEquals(summary,d.motion.phase,"aggregate remains at blocked leaf");
        assertNotEquals(old,index.collisions(bounds).stream().map(s->s.bounds()).toList(),"free leaf must update despite unchanged aggregate");
    }
    @Test void genericMeshLeavesHaveTheSameIndependentContact()throws Exception{
        try(var stream=getClass().getResourceAsStream("/door-mesh-generic.bbmodel")){
            var m=DoorModel.parse(stream.readAllBytes());var d=door();close(d,m,List.of(obstacle(1.8)));
            assertEquals(1,d.motion.parts().values().stream().filter(p->p.blocked).count());
            assertEquals(1,d.motion.parts().values().stream().filter(p->p.phase==0&&!p.blocked).count());
        }
    }
    @Test void staticAnimatedParentDoesNotJoinLeavesAndMovingParentKeepsRigidChildrenTogether()throws Exception{
        var root=JsonParser.parseString(new String(DoorAssets.read(Path.of("."),"builtin:middle"),StandardCharsets.UTF_8)).getAsJsonObject();
        var old=root.getAsJsonArray("outliner");var parent=new JsonObject();parent.addProperty("uuid","parent");parent.add("children",old);var list=new JsonArray();list.add(parent);root.add("outliner",list);
        var keys=JsonParser.parseString("""
            {"keyframes":[{"channel":"position","time":0,"data_points":[{"x":0,"y":0,"z":0}]},
            {"channel":"position","time":1.2,"data_points":[{"x":0,"y":0,"z":0}]}]}
            """).getAsJsonObject();
        root.getAsJsonArray("animations").get(0).getAsJsonObject().getAsJsonObject("animators").add("parent",keys);
        var staticParent=DoorModel.parse(root.toString().getBytes(StandardCharsets.UTF_8));assertEquals(2,staticParent.movingParts.size());
        keys.getAsJsonArray("keyframes").get(1).getAsJsonObject().getAsJsonArray("data_points").get(0).getAsJsonObject().addProperty("z",1);
        var movingParent=DoorModel.parse(root.toString().getBytes(StandardCharsets.UTF_8));assertEquals(1,movingParent.movingParts.size());
    }
    @Test void legacyMotionMigratesAndMalformedPartArraysAreRejected(){
        var m=model();var old=new DoorMotion();old.phase=.4;old.blocked=true;
        var restored=DoorMotion.load(old.save());restored.prepare(m);
        assertTrue(restored.parts().values().stream().allMatch(p->p.phase==.4&&p.blocked));
        var invalid=restored.save();invalid.putIntArray("Parts",new int[]{4,4});
        assertThrows(IllegalArgumentException.class,()->DoorMotion.load(invalid));
        var bad=restored.save();bad.putLongArray("PartPhases",new long[]{Double.doubleToLongBits(Double.NaN),0});
        assertThrows(IllegalArgumentException.class,()->DoorMotion.load(bad));
    }
}
