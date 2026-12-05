package com.omiyaplus.railx.platform;

import com.omiyaplus.railx.placement.FineHeading;
import com.omiyaplus.railx.platform.client.PlatformRenderTransform;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.joml.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PlatformNativeGeometryTest {
    @Test void everyFineAxisHasMatchingNodeCollision() {
        for(int heading=0;heading<128;heading++) {
            Vec3 t=FineHeading.tangent(heading),r=new Vec3(t.z,0,-t.x);
            var shape=PlatformNodeShape.create(t,Vec3.ZERO);
            for(double along:new double[]{-.49,0,.49})for(double side:new double[]{-.99,0,.99}) {
                Vec3 p=new Vec3(.5,.5,.5).add(t.scale(along)).add(r.scale(side));
                assertTrue(shape.toAabbs().stream().anyMatch(b->b.inflate(.001).contains(p)),"missing deck at "+heading);
            }
            Vec3 outside=new Vec3(.5,.5,.5).add(r.scale(1.1));
            assertFalse(shape.toAabbs().stream().anyMatch(b->b.contains(outside)),"collision too wide at "+heading);
        }
    }
    @Test void nativeControlsAndEndSeamsSurviveSaveAndCache() {
        Vec3 a=new Vec3(.5,30,1),b=new Vec3(24,30,24.5),p=new Vec3(.5,30,14),q=new Vec3(11,30,24.5);
        var c=new PlatformCurve(UUID.randomUUID(),new BlockPos(0,30,0),new BlockPos(24,30,24),Direction.SOUTH,Direction.EAST,1,0,a,p,q,b);
        var loaded=PlatformCurve.load(c.save());assertEquals(c,loaded);
        var g=new PlatformGeometry(c);assertEquals(a,g.point(0,0,0));assertEquals(b,g.point(g.length,0,0));
        assertEquals(0,g.startInset());assertEquals(0,g.endInset());
        var index=new PlatformIndex();index.put(c);long builds=index.builds;index.put(loaded);assertEquals(builds,index.builds);
        for(double s=.01;s<g.length;s+=.37) {
            Vec3 top=g.point(s,0,PlatformGeometry.TOP);
            assertFalse(index.collisions(new AABB(top.x-.01,top.y-.01,top.z-.01,top.x+.01,top.y+.01,top.z+.01)).isEmpty());
        }
    }
    @Test void oldVersionOneSnapshotRetainsGeometryAndReceipt() {
        var c=new PlatformCurve(UUID.randomUUID(),BlockPos.ZERO,new BlockPos(0,0,32),Direction.SOUTH,Direction.SOUTH,1,31);
        var data=new PlatformData();data.put(c);var tag=data.snapshot();tag.putInt("Version",1);
        var restored=PlatformData.load(tag,null).curves().iterator().next();
        assertEquals(c,restored);assertFalse(restored.nativeCurve());assertEquals(.5,new PlatformGeometry(restored).startInset());
    }
    @Test void viewRotationAndCameraTranslationAreAppliedExactlyOnce() {
        Vec3 origin=new Vec3(29999980,60,-29999980),camera=origin.add(9,5,12);
        for(float yaw:new float[]{0,.4f,1.57f,3.14f})for(float pitch:new float[]{-.6f,0,.7f}) {
            Matrix4f view=new Matrix4f().rotateX(pitch).rotateY(yaw);
            Matrix4f saved=new Matrix4f(view);
            Vector3f local=new Vector3f(3,1,5);
            Vector3f actual=PlatformRenderTransform.modelView(view,origin,camera).transformPosition(new Vector3f(local));
            Vector3f expected=view.transformPosition(new Vector3f(-6,-4,-7));
            assertTrue(expected.distance(actual)<1e-5,"mesh must rotate with the world view");assertEquals(saved,view);
        }
    }
    @Test void postPlacementHeightEditKeepsSolidBelowTheChangedMesh() {
        var c=new PlatformCurve(UUID.randomUUID(),new BlockPos(0,20,0),new BlockPos(0,20,24),Direction.SOUTH,Direction.SOUTH,0,0,
            new Vec3(.5,20.5,1),new Vec3(.5,20.5,8),new Vec3(.5,20,16),new Vec3(.5,20,24));
        var index=new PlatformIndex();index.put(c);var geometry=index.geometry(c.id());
        for(double s=.1;s<geometry.length-.1;s+=1)for(double x:new double[]{-.9,0,.9}) {
            Vec3 p=geometry.point(s,x,PlatformGeometry.TOP);
            assertFalse(index.collisions(new AABB(p.x-.01,p.y-.01,p.z-.01,p.x+.01,p.y+.01,p.z+.01)).isEmpty());
        }
        assertEquals(c,PlatformCurve.load(c.save()));
    }
    @Test void batchedLineAndDirectMeshAgreeAtEveryViewAngle() {
        Vec3 origin=new Vec3(29999980,60,-29999980),camera=origin.add(9,5,12);
        for(float yaw:new float[]{0,.4f,1.57f,3.14f})for(float pitch:new float[]{-.6f,0,.7f}) {
            var view=new Matrix4f().rotateX(pitch).rotateY(yaw);
            var line=PlatformRenderTransform.cameraRelative(origin,camera).transformPosition(new Vector3f(3,1,5));
            view.transformPosition(line); // BufferUploader supplies this view after emitting vertices.
            var mesh=PlatformRenderTransform.modelView(view,origin,camera).transformPosition(new Vector3f(3,1,5));
            assertTrue(line.distance(mesh)<1e-5,"line and solid must share one camera transform");
            assertTrue(new Matrix4f(view).transformPosition(new Vector3f(line)).distance(mesh)>.1||yaw==0&&pitch==0,
                "the old extra view transform must be detected");
        }
    }
}
