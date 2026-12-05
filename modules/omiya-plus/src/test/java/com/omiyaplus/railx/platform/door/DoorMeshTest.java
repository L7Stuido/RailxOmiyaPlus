package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoorMeshTest {
    static byte[] fixture()throws Exception{try(var input=DoorMeshTest.class.getResourceAsStream("/door-mesh-generic.bbmodel")){return Objects.requireNonNull(input).readAllBytes();}}
    static DoorInstance instance(){return new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),.5,false,false,Vec3.ZERO,new Vec3(1,0,0),"builtin:middle");}
    @Test void genericMeshImportsUvGroupsAndAnimatedCollision()throws Exception{
        var model=DoorModel.parse(fixture());
        assertEquals(26,model.meshes.size());assertEquals(6,model.bones.size());assertEquals(312,model.meshes.stream().mapToInt(m->m.triangles().size()).sum());
        assertEquals(6,model.width,1e-5);assertEquals(24,model.ticks(),1e-5);
        assertTrue(model.meshes.stream().flatMap(m->m.triangles().stream()).anyMatch(t->t.a().u()!=t.b().u()||t.a().v()!=t.b().v()));
        var portal=new AABB(-2.2,.1,-.1,-1.6,1.2,.1);var door=instance();
        assertTrue(DoorCollision.boxes(door,model,0,false).stream().anyMatch(b->b.intersects(portal)));
        assertFalse(DoorCollision.boxes(door,model,1,false).stream().anyMatch(b->b.intersects(portal)));
        door.motion.phase=1;double safe=DoorCollision.safePhase(door,model,0,List.of(portal));assertTrue(safe>0&&safe<1);
        var proxy=DoorModel.fromProxy(model.collisionProxy());
        for(double phase:new double[]{0,.4,1})assertEquals(DoorCollision.boxes(door,model,phase,false),DoorCollision.boxes(door,proxy,phase,false));
    }
    @Test void concaveMeshKeepsItsCutoutAndTriangleArea(){
        var source=JsonParser.parseString("""
            {"vertices":{"a":[0,0,0],"b":[32,0,0],"c":[32,16,0],"d":[16,16,0],"e":[16,32,0],"f":[0,32,0]},
             "faces":{"face":{"vertices":["a","b","c","d","e","f"],"texture":null}}}
            """).getAsJsonObject();
        var mesh=DoorMesh.parse(source,0,List.of(),false,true);assertEquals(4,mesh.triangles().size());
        double area=mesh.triangles().stream().mapToDouble(t->new org.joml.Vector3f(t.b().position()).sub(t.a().position()).cross(new org.joml.Vector3f(t.c().position()).sub(t.a().position())).length()/2).sum();
        assertEquals(3,area,1e-6);
        var boxes=DoorMeshCollision.boxes(mesh,new long[2]);
        assertFalse(boxes.stream().anyMatch(b->b.intersects(new AABB(1.2,1.2,-.05,1.8,1.8,.05))));
        assertTrue(boxes.stream().anyMatch(b->b.intersects(new AABB(.2,.2,-.05,.8,.8,.05))));
    }
    @Test void meshOriginIsLocalAndTextureUuidUsesDeclaredUvResolution()throws Exception{
        var root=JsonParser.parseString(new String(fixture(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        var element=root.getAsJsonArray("elements").get(0).getAsJsonObject();
        element.add("origin",JsonParser.parseString("[16,8,4]"));element.add("rotation",JsonParser.parseString("[0,90,0]"));
        var mesh=DoorMesh.parse(element,0,DoorAssets.model("builtin:middle").textures,false,true);
        var transformed=mesh.local().transformPosition(new org.joml.Vector3f(1,0,0));
        assertEquals(1,transformed.x,1e-6);assertEquals(.5,transformed.y,1e-6);assertEquals(-.75,transformed.z,1e-6);
        var texture=root.getAsJsonArray("textures").get(0).getAsJsonObject();texture.addProperty("uuid","tex-main");texture.addProperty("uv_width",32);texture.addProperty("uv_height",64);
        for(var e:root.getAsJsonArray("elements"))for(var entry:e.getAsJsonObject().getAsJsonObject("faces").entrySet())entry.getValue().getAsJsonObject().addProperty("texture","tex-main");
        var model=DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(32,model.textures.getFirst().uvWidth());assertEquals(64,model.textures.getFirst().uvHeight());
    }
    @Test void malformedMeshIsRejectedBeforeGpuUpload()throws Exception{
        var root=JsonParser.parseString(new String(fixture(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        var element=root.getAsJsonArray("elements").get(0).getAsJsonObject();element.getAsJsonObject("vertices").remove("0");
        assertThrows(IllegalArgumentException.class,()->DoorModel.parse(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
