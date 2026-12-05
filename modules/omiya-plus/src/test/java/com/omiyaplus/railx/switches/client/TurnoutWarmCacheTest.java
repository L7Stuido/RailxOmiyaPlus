package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.graph.TrackEdge;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutWarmCacheTest {
    // Geometry-only fixture: no Minecraft client/registry bootstrapping or world.
    private static TurnoutBinding binding(String id)throws Exception{
        var field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);
        var b=(TurnoutBinding)((sun.misc.Unsafe)field.get(null)).allocateInstance(TurnoutBinding.class);
        for(var f:TurnoutBinding.class.getDeclaredFields()){
            f.setAccessible(true);
            if(f.getType()==Map.class)f.set(b,new HashMap<>());
            if(f.getType()==List.class)f.set(b,new ArrayList<>());
            if(f.getType()==String.class)f.set(b,"");
        }
        GeometryCodecTest.set(b,"id",id);GeometryCodecTest.set(b,"nodeId",id);
        GeometryCodecTest.set(b,"edges",new TrackEdge[0]);GeometryCodecTest.set(b,"routes",new RailRoute[0]);GeometryCodecTest.set(b,"paths",new BladePath[0]);
        GeometryCodecTest.set(b,"meshes",new BladeMesh[]{new BladeMesh(),new BladeMesh()});GeometryCodecTest.set(b,"details",new BladeMesh());
        GeometryCodecTest.set(b,"bounds",new AABB(0,0,0,4,2,4));GeometryCodecTest.set(b,"animation",new BladeAnimation(0));GeometryCodecTest.set(b,"style",TurnoutStyle.NORMAL);
        var face=List.of(new Vec3(0,0,0),new Vec3(1,0,0),new Vec3(1,0,1),new Vec3(0,0,1)).stream().map(p->new BladeMesh.Vertex(p,new int[8],"test:steel")).toList();
        b.meshes[0].addMorph(face,face.stream().map(v->new BladeMesh.Vertex(v.position().add(0,0,.2),v.data(),v.texture())).toList());
        b.details.addStatic(face);return b;
    }
    private static TurnoutGeometryCache.Result component(TurnoutBinding... bindings){
        var scene=new TurnoutScene();var b=bindings[0];scene.staticParts.add(new TurnoutScene.StaticPart(b.bounds,b.details));
        scene.movingParts.add(new MovableFrog.Part(b.bounds,b.meshes[0],b.meshes[1],List.of(new MovableFrog.Control(b,0,true)),List.of()));
        return new TurnoutGeometryCache.Result(scene,List.of(bindings),0);
    }
    @Test void unloadedComponentReturnsWithoutGeometryBuildAndKeepsCurrentAnimationOwners()throws Exception{
        var a=binding("A");var b=binding("B");var original=component(a,b);var cache=new TurnoutWarmCache(1024*1024);cache.remember(original);
        var before=a.meshes[0].posed(.75);
        a.meshes[0].addStatic(List.of(new Vec3(9,0,0),new Vec3(10,0,0),new Vec3(9,0,1)).stream().map(p->new BladeMesh.Vertex(p,new int[8])).toList());
        a.meshes[0].clear(); // Editing or clearing a source must not corrupt the snapshot.
        assertTrue(cache.restore(Vec3.ZERO,new HashSet<>(),0,x->null).isEmpty(),"incomplete chunks must not publish masks");
        var restored=cache.restore(Vec3.ZERO,new HashSet<>(),2,TurnoutBinding::detachedGeometry);
        assertEquals(1,restored.size());assertEquals(1,cache.hits);
        var result=restored.getFirst();var owner=result.bindings().getFirst();assertNotSame(a,owner);
        assertSame(owner,result.scene().movingParts.getFirst().controls().getFirst().owner());
        assertEquals(before.stream().map(p->p.stream().map(BladeMesh.Vertex::position).toList()).toList(),owner.meshes[0].posed(.75).stream().map(p->p.stream().map(BladeMesh.Vertex::position).toList()).toList());
        assertTrue(cache.restore(Vec3.ZERO,new HashSet<>(Set.of("A","B")),4,x->{fail("active geometry must not be rebound");return x;}).isEmpty());
    }
    @Test void partialValidationNeverPublishesHalfACompoundAndChangesCanInvalidateIt()throws Exception{
        var cache=new TurnoutWarmCache(1024*1024);cache.remember(component(binding("A"),binding("B")));
        assertTrue(cache.restore(Vec3.ZERO,new HashSet<>(),0,x->x.id.equals("A")?x:null).isEmpty());
        assertTrue(cache.restore(new Vec3(1000,0,0),new HashSet<>(),2,x->{fail("distant geometry must not be inspected");return x;}).isEmpty());
        cache.clear();assertEquals(0,cache.bytes());assertTrue(cache.restore(Vec3.ZERO,new HashSet<>(),4,x->{fail();return x;}).isEmpty());
    }
    @Test void cacheIsBoundedAndNewComponentsReplaceOverlappingOldOnes()throws Exception{
        var first=component(binding("A"));long size=TurnoutWarmCache.cost(first);
        var cache=new TurnoutWarmCache(size+10);cache.remember(first);assertEquals(1,cache.size());
        cache.remember(component(binding("B")));assertEquals(1,cache.size());assertTrue(cache.bytes()<=size+10);
        assertEquals("B",cache.restore(Vec3.ZERO,new HashSet<>(),0,x->x).getFirst().bindings().getFirst().id);
        var larger=new TurnoutWarmCache(1024*1024);larger.remember(first);larger.remember(component(binding("A"),binding("C")));assertEquals(1,larger.size());
        assertEquals(2,larger.restore(Vec3.ZERO,new HashSet<>(),0,x->x).getFirst().bindings().size());
    }
    @Test void curveMasksKeepTheirCutsWhenReboundToNewSources()throws Exception{
        var b=binding("A");var key=new TurnoutBinding.CurveKey(BlockPos.ZERO,new BlockPos(16,0,0));
        var cut=new BitSet();cut.set(3);var ties=new BitSet();ties.set(7);
        b.curves.put(key,new TurnoutBinding.CurveMask(null,new BitSet[]{new BitSet(),new BitSet()},null));
        var result=component(b);result.scene().curves.put(key,new TurnoutBinding.CurveMask(null,new BitSet[]{cut,new BitSet()},null,ties));
        var restored=TurnoutWarmCache.rebind(result,List.of(b.detachedGeometry()));
        assertTrue(restored.scene().curves.get(key).hidden()[0].get(3));assertTrue(restored.scene().curves.get(key).ties().get(7));
    }
}
