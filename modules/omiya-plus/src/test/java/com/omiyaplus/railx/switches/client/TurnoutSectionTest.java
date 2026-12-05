package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutSectionTest {
    private static BladeMesh.Vertex corner(double x,double z) {
        int[] data=new int[8];
        data[3]=-1;
        return new BladeMesh.Vertex(new Vec3(x,1,z),data,"test:rail");
    }
    @Test void crossingFacesHaveOneOwnerAndConservativeBoundsAtNegativeCoordinates() {
        var mesh=new BladeMesh();
        var polygon=List.of(corner(-.1,0),corner(-.1,1),corner(.9,1),corner(.9,0));
        mesh.addStatic(polygon);
        var builder=new TurnoutSection.Builder();
        builder.add(mesh,0,TurnoutSection.Detail.STRUCTURE);
        var sections=builder.finish();
        assertEquals(1,sections.size());
        var section=sections.getFirst();
        assertEquals(-16,section.origin.x);
        polygon.forEach(p->assertTrue(section.bounds.contains(p.position())));
        assertTrue(section.inLod(190*190,8,8));
    }
    @Test void tierSelectionOnlyRemovesOptionalGeometry() {
        var mesh=new BladeMesh();
        mesh.addStatic(List.of(corner(0,0),corner(0,.5),corner(.5,.5)));
        var builder=new TurnoutSection.Builder();
        for(var detail:TurnoutSection.Detail.values()) builder.add(mesh,0,detail);
        var sections=builder.finish();
        assertEquals(3,sections.stream().filter(s->s.inLod(40*40,40,80)).count());
        assertEquals(2,sections.stream().filter(s->s.inLod(60*60,40,80)).count());
        assertEquals(1,sections.stream().filter(s->s.inLod(81*81,40,80)).count());
    }
    @Test void distantQuadUsesTheSameDiagonalAndPreservesUvSeams() {
        var a=corner(.1,.1); var b=corner(.1,.4); var c=corner(.4,.4); var d=corner(.4,.1);
        var mesh=new BladeMesh();
        mesh.addStatic(List.of(a,b,c));
        mesh.addStatic(List.of(a,c,d));
        var builder=new TurnoutSection.Builder();
        builder.add(mesh,0,TurnoutSection.Detail.STRUCTURE);
        var section=builder.finish().getFirst();
        assertEquals(2,section.faceCount());
        assertEquals(1,section.distant.faceCount());
        var shifted=corner(.1,.1);
        shifted.data()[4]=Float.floatToRawIntBits(.75f);
        mesh.clear();
        mesh.addStatic(List.of(a,b,c));
        mesh.addStatic(List.of(shifted,c,d));
        builder=new TurnoutSection.Builder();
        builder.add(mesh,0,TurnoutSection.Detail.STRUCTURE);
        assertEquals(2,builder.finish().getFirst().distant.faceCount());
    }
}
