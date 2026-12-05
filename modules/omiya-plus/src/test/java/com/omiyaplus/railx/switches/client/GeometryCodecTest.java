package com.omiyaplus.railx.switches.client;

import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.io.*;
import static org.junit.jupiter.api.Assertions.*;

class GeometryCodecTest {
    static TextureAtlasSprite sprite(float u,float v,float width)throws Exception{
        var field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);var unsafe=(sun.misc.Unsafe)field.get(null);
        var contents=(SpriteContents)unsafe.allocateInstance(SpriteContents.class);set(contents,"name",ResourceLocation.parse("test:rail"));
        var sprite=(TextureAtlasSprite)unsafe.allocateInstance(TextureAtlasSprite.class);set(sprite,"contents",contents);set(sprite,"u0",u);set(sprite,"u1",u+width);set(sprite,"v0",v);set(sprite,"v1",v+width);return sprite;
    }
    static void set(Object owner,String name,Object value)throws Exception{var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);}
    @Test void sharedAtlasBorderUsesSourceTextureInsteadOfFirstUvMatch()throws Exception{
        var left=sprite(0,0,.25f);set(left.contents(),"name",ResourceLocation.parse("test:left"));
        var right=sprite(.25f,0,.25f);set(right.contents(),"name",ResourceLocation.parse("test:right"));
        var moved=sprite(.75f,.5f,.1f);set(moved.contents(),"name",ResourceLocation.parse("test:right"));
        var old=new GeometryCodec(Map.of("test:left",left,"test:right",right));var next=new GeometryCodec(Map.of("test:left",left,"test:right",moved));
        int[] data=new int[8];data[4]=Float.floatToRawIntBits(.25f);data[5]=Float.floatToRawIntBits(.125f);
        var bytes=new ByteArrayOutputStream();old.vertex(new DataOutputStream(bytes),new BladeMesh.Vertex(Vec3.ZERO,data,"test:right"));
        var v=next.vertex(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals("test:right",v.texture());assertEquals(.75f,Float.intBitsToFloat(v.data()[4]),1e-6);assertEquals(.55f,Float.intBitsToFloat(v.data()[5]),1e-6);
    }
    @Test void cachedMotionKeepsBothPosesAndRemapsUvAfterAtlasRepacking()throws Exception{
        var old=new GeometryCodec(Map.of("test:rail",sprite(.1f,.2f,.05f)));var next=new GeometryCodec(Map.of("test:rail",sprite(.6f,.7f,.1f)));
        List<BladeMesh.Vertex> vertices=new ArrayList<>();for(var p:List.of(new Vec3(1,0,0),new Vec3(1,1,0),new Vec3(2,1,0),new Vec3(2,0,0))){int[] data=new int[8];data[3]=-1;data[4]=Float.floatToRawIntBits(.125f);data[5]=Float.floatToRawIntBits(.2375f);vertices.add(new BladeMesh.Vertex(p,data));}
        var mesh=new BladeMesh();mesh.addMorph(vertices,vertices.stream().map(v->new BladeMesh.Vertex(v.position().add(0,0,.2),v.data())).toList());
        var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){old.palette(out);mesh.write(out,old);}var restored=new BladeMesh();try(var in=new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))){next.palette(in);restored.read(in,next);}
        for(double opening:new double[]{0,.25,.5,1}){var a=mesh.posed(opening);var b=restored.posed(opening);assertEquals(a.size(),b.size());for(int i=0;i<a.size();i++)for(int j=0;j<4;j++){
            assertEquals(a.get(i).get(j).position(),b.get(i).get(j).position());assertEquals(.65f,Float.intBitsToFloat(b.get(i).get(j).data()[4]),1e-6);assertEquals(.775f,Float.intBitsToFloat(b.get(i).get(j).data()[5]),1e-6);}}
    }
}
