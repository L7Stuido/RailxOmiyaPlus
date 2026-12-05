package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV4Test {
    static TurnoutLayout.Track track(Vec3 from,Vec3 to){var r=TurnoutGeometryV3Test.line(from,to);return new TurnoutLayout.Track(r,r.length,.096,.14,0);}
    @Test void nearbyGuardsJoinButSeparatedCompoundEndsAndOtherSidesDoNot(){
        var t=track(Vec3.ZERO,new Vec3(50,0,0));var occupancy=GuardNetwork.occupancy(List.of(t),List.of());
        var near=TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(t,1,2,6),new TurnoutLayout.Piece(t,1,7.5,11)),occupancy,3);
        assertEquals(1,near.size());assertEquals(2,near.getFirst().from());assertEquals(11,near.getFirst().to());
        assertEquals(2,TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(t,1,2,7),new TurnoutLayout.Piece(t,1,14,19)),occupancy,3).size());
        assertEquals(2,TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(t,1,2,7),new TurnoutLayout.Piece(t,-1,8,13)),occupancy,3).size());
        assertEquals(2,TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(t,1,2,7),new TurnoutLayout.Piece(t,1,8,13)),occupancy,0).size());
        occupancy.add(new Vec3(7,-.1,0),new Vec3(7,.1,1.5),.1);
        assertEquals(2,TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(t,1,2,6),new TurnoutLayout.Piece(t,1,8,12)),occupancy,3).size());
    }
    @Test void guardMergeRecognizesReversedPhysicalPath(){
        var a=track(Vec3.ZERO,new Vec3(20,0,0));var b=track(new Vec3(20,0,0),Vec3.ZERO);
        var pieces=TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(a,1,2,6),new TurnoutLayout.Piece(b,-1,9,12.5)),GuardNetwork.occupancy(List.of(a),List.of()),3);
        assertEquals(1,pieces.size());assertEquals(11,pieces.getFirst().to(),.001);
    }
    @Test void independentCrossingDetectionRejectsGradeSeparationAndParallelRails(){
        assertTrue(CrossingSurvey.crosses(new Vec3(-5,0,0),new Vec3(5,0,0),new Vec3(-5,0,-3),new Vec3(5,0,3)));
        assertFalse(CrossingSurvey.crosses(new Vec3(-5,0,0),new Vec3(5,0,0),new Vec3(-5,1,-3),new Vec3(5,1,3)));
        assertFalse(CrossingSurvey.crosses(new Vec3(-5,0,0),new Vec3(5,0,0),new Vec3(-5,0,2),new Vec3(5,0,2)));
        var a=track(new Vec3(-20,0,0),new Vec3(20,0,0));var b=track(new Vec3(-20,0,-8),new Vec3(20,0,8));
        var plan=TurnoutLayout.plan(List.of(a,b));assertEquals(4,plan.crossings().size());assertFalse(plan.cuts().isEmpty());
    }
    @Test void centralGuardsFormOneClosedDiamondWithNoInternalEndCaps() throws Exception {
        var a=track(new Vec3(-20,0,0),new Vec3(20,0,0));var b=track(new Vec3(-20,0,-8),new Vec3(20,0,8));
        var plan=TurnoutLayout.plan(List.of(a,b));var network=GuardNetwork.connect(List.of(a,b),plan,3);
        assertEquals(1,network.diamonds());
        var diamond=network.lines().stream().filter(GuardNetwork.Line::closed).findFirst().orElseThrow();
        var clear=GuardNetwork.occupancy(List.of(a,b),plan.cuts());
        for(int i=0;i<diamond.points().size();i++){var p=diamond.points().get(i);var q=diamond.points().get((i+1)%diamond.points().size());assertTrue(clear.free(p.center(),q.center(),.099));}
        var mesh=GuardMesh.build(diamond,TurnoutGeometryV3Test.ph());assertFalse(mesh.isEmpty());
        write("diamond",List.of(a,b),network,mesh);
    }
    @Test void realPhProfileEnvelopeCoversUnroundedTipsAndBases() throws Exception {
        var model=TurnoutGeometryV3Test.ph();
        var cuts=RailSolid.worldVolumes(model,Vec3.ZERO,new Vec3(0,0,1),new Vec3(1,0,0),new Vec3(0,1,0));
        for(var p:model)for(var v:p)assertTrue(cuts.stream().anyMatch(c->c.planes().stream().allMatch(plane->plane.distance(v.position())>=-1e-6)),"profile sliver at "+v.position());
        var remainder=MeshClip.subtract(model,cuts);
        assertTrue(remainder.stream().mapToDouble(TurnoutGeometryV3Test::area).sum()<1e-7,"owner profile left a thin exposed shell");
    }
    @Test void insideWingConnectsToFixedBladeContinuation() throws Exception {
        Vec3[] p=new Vec3[193],r=new Vec3[193];
        for(int i=0;i<p.length;i++){double s=i/4d;p[i]=new Vec3(s,0,4*Math.pow(s/48,2));r[i]=new Vec3(1,0,8*s/(48*48d)).normalize().cross(new Vec3(0,1,0));}
        var a=track(Vec3.ZERO,new Vec3(48,0,0));var b=new RailRoute(p,r);
        var d=TurnoutDimensions.solve(a.route(),b,.096,.14,.62);assertNotNull(d);
        a=new TurnoutLayout.Track(a.route(),48,.096,.14,d.bladeLength(),1,"toe");
        var branch=new TurnoutLayout.Track(b,b.length,.096,.14,d.bladeLength(),-1,"toe");
        var plan=TurnoutLayout.plan(List.of(a,branch));var network=GuardNetwork.connect(List.of(a,branch),plan,3);
        assertTrue(network.attachments()>=2,"both inner wings should connect: "+network.attachments());
        write("turnout",List.of(a,branch),network,List.of());
    }
    @Test void realProfileTrimCoversPitchedCantedAndTranslatedMergeWithoutInternalCaps() throws Exception {
        var ph=TurnoutGeometryV3Test.ph();
        var transform=new org.joml.Matrix4f().rotateY(.43f).rotateZ(.12f).rotateX(.07f).scale(1,1,8);
        var origin=new Vec3(20_000_000,111,20_000_000);
        List<List<BladeMesh.Vertex>> world=ph.stream().map(p->p.stream().map(v->{var a=v.position();
            var b=transform.transformPosition(new org.joml.Vector3f((float)a.x,(float)a.y,(float)a.z));
            return new BladeMesh.Vertex(new Vec3(b.x,b.y,b.z).add(origin),v.data());}).toList()).toList();
        var x=transform.transformDirection(new org.joml.Vector3f(1,0,0)).normalize();
        var y=transform.transformDirection(new org.joml.Vector3f(0,1,0)).normalize();
        var z=transform.transformDirection(new org.joml.Vector3f(0,0,1)).normalize();
        var solid=RailSolid.worldVolumes(world,origin,new Vec3(z.x,z.y,z.z),new Vec3(x.x,x.y,x.z),new Vec3(y.x,y.y,y.z));
        assertTrue(solid.size()<64,"float noise exploded the profile clipping bands: "+solid.size());
        assertTrue(GuardMesh.trimAttachment(world,solid).stream().mapToDouble(TurnoutGeometryV3Test::area).sum()<1e-7,"buried merge faces remain");
        var exposed=world.stream().map(p->p.stream().map(v->new BladeMesh.Vertex(v.position().add(x.x*.3,x.y*.3,x.z*.3),v.data())).toList()).toList();
        assertEquals(exposed.stream().mapToDouble(TurnoutGeometryV3Test::area).sum(),GuardMesh.trimAttachment(exposed,solid).stream().mapToDouble(TurnoutGeometryV3Test::area).sum(),1e-7);
    }
    static void write(String name,List<TurnoutLayout.Track> tracks,GuardNetwork.Result network,List<List<BladeMesh.Vertex>> mesh)throws Exception{
        List<List<double[]>> rails=new ArrayList<>();for(var t:tracks)for(int side:new int[]{-1,1}){List<double[]> line=new ArrayList<>();for(double s=0;s<=t.limit();s+=.1){var p=t.route().rail(s,side);line.add(new double[]{p.x,p.y,p.z});}rails.add(line);}
        var lines=network.lines().stream().map(l->Map.of("closed",l.closed(),"attached",l.attachedTo()!=null,"attachedEnd",l.attachedEnd()!=null,"points",l.points().stream().map(p->new double[]{p.center().x,p.center().y,p.center().z}).toList())).toList();
        List<List<double[]>> footprints=new ArrayList<>();
        for(var l:network.lines())for(int i=1;i<l.points().size()+(l.closed()?1:0);i++){var a=l.points().get(i-1);var b=l.points().get(i%l.points().size());
            footprints.add(List.of(a.center().add(a.lateral().scale(l.track().width())),b.center().add(b.lateral().scale(l.track().width())),
                b.center().add(b.lateral().scale(-l.track().width())),a.center().add(a.lateral().scale(-l.track().width()))).stream().map(v->new double[]{v.x,v.y,v.z}).toList());}
        var channels=TurnoutLayout.plan(tracks).cuts().stream().map(c->List.of(
            c.origin().add(c.along().scale(-c.halfLength())).add(c.inward().scale(c.inner())),c.origin().add(c.along().scale(c.halfLength())).add(c.inward().scale(c.inner())),
            c.origin().add(c.along().scale(c.halfLength())).add(c.inward().scale(c.outer())),c.origin().add(c.along().scale(-c.halfLength())).add(c.inward().scale(c.outer())))
            .stream().map(v->new double[]{v.x,v.y,v.z}).toList()).toList();
        Files.createDirectories(Path.of("build/geometry-v4"));
        Files.writeString(Path.of("build/geometry-v4/"+name+".json"),new com.google.gson.Gson().toJson(Map.of("rails",rails,"guards",lines,"footprints",footprints,"channels",channels,"mesh",mesh.stream().map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList())));
    }
}
