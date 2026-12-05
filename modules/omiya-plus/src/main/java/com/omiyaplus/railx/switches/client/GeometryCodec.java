package com.omiyaplus.railx.switches.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.*;
import java.io.*;
import java.util.*;

/** Disk vertices store sprite identifiers and sprite-local UVs, never atlas locations. */
final class GeometryCodec {
    final List<TextureAtlasSprite> sprites;
    final Map<String,Integer> indices=new HashMap<>();
    GeometryCodec(Map<String,TextureAtlasSprite> sprites){this.sprites=new TreeMap<>(sprites).values().stream().toList();for(int i=0;i<this.sprites.size();i++)indices.put(this.sprites.get(i).contents().name().toString(),i);}
    void palette(DataOutput out)throws IOException{out.writeInt(sprites.size());for(var s:sprites)out.writeUTF(s.contents().name().toString());}
    void palette(DataInput in)throws IOException{if(count(in,4096)!=sprites.size())throw new IOException("Resource palette changed");for(var s:sprites)if(!in.readUTF().equals(s.contents().name().toString()))throw new IOException("Resource palette changed");}
    static int count(DataInput in,int max)throws IOException{int n=in.readInt();if(n<0||n>max)throw new IOException("Invalid geometry count");return n;}
    static void vector(DataOutput out,Vec3 p)throws IOException{out.writeDouble(p.x);out.writeDouble(p.y);out.writeDouble(p.z);}
    static Vec3 vector(DataInput in)throws IOException{double x=in.readDouble(),y=in.readDouble(),z=in.readDouble();if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IOException("Invalid geometry coordinate");return new Vec3(x,y,z);}
    static void box(DataOutput out,AABB b)throws IOException{vector(out,new Vec3(b.minX,b.minY,b.minZ));vector(out,new Vec3(b.maxX,b.maxY,b.maxZ));}
    static AABB box(DataInput in)throws IOException{return new AABB(vector(in),vector(in));}
    private int sprite(float u,float v)throws IOException{
        for(int i=0;i<sprites.size();i++){var s=sprites.get(i);if(u>=s.getU0()-.000001&&u<=s.getU1()+.000001&&v>=s.getV0()-.000001&&v<=s.getV1()+.000001)return i;}
        throw new IOException("Vertex has no source sprite");
    }
    void vertex(DataOutput out,BladeMesh.Vertex v)throws IOException{
        vector(out,v.position());int[] data=v.data();out.writeInt(data.length);
        float u=Float.intBitsToFloat(data[4]),w=Float.intBitsToFloat(data[5]);
        Integer index=v.texture()==null?sprite(u,w):indices.get(v.texture());if(index==null)throw new IOException("Missing source sprite: "+v.texture());var s=sprites.get(index);
        out.writeInt(index);out.writeInt(Math.round((u-s.getU0())/(s.getU1()-s.getU0())*1_000_000));out.writeInt(Math.round((w-s.getV0())/(s.getV1()-s.getV0())*1_000_000));
        for(int i=0;i<data.length;i++)if(i!=4&&i!=5)out.writeInt(data[i]);
    }
    BladeMesh.Vertex vertex(DataInput in)throws IOException{
        Vec3 pos=vector(in);int stride=count(in,32);if(stride<6)throw new IOException("Invalid vertex stride");
        int index=count(in,sprites.size()-1);var s=sprites.get(index);int[] data=new int[stride];float u=in.readInt()/1_000_000f,v=in.readInt()/1_000_000f;
        data[4]=Float.floatToRawIntBits(s.getU(u));data[5]=Float.floatToRawIntBits(s.getV(v));
        for(int i=0;i<stride;i++)if(i!=4&&i!=5)data[i]=in.readInt();return new BladeMesh.Vertex(pos,data,s.contents().name().toString());
    }
    void quad(DataOutput out,BakedQuad q)throws IOException{
        out.writeInt(q.getTintIndex());out.writeInt(q.getDirection().ordinal());out.writeBoolean(q.isShade());out.writeBoolean(q.hasAmbientOcclusion());
        out.writeUTF(q.getSprite().contents().name().toString());for(var v:BladeMesh.read(q,null,Vec3.ZERO))vertex(out,v);
    }
    BakedQuad quad(DataInput in)throws IOException{
        int tint=in.readInt(),face=count(in,5);boolean shade=in.readBoolean(),ao=in.readBoolean();String name=in.readUTF();
        var sprite=sprites.stream().filter(s->s.contents().name().toString().equals(name)).findFirst().orElseThrow(()->new IOException("Missing sprite"));
        int[] data=null;for(int i=0;i<4;i++){var v=vertex(in);int n=v.data().length;if(data==null)data=new int[n*4];if(data.length!=n*4)throw new IOException("Mixed stride");System.arraycopy(v.data(),0,data,i*n,n);}
        return new BakedQuad(data,tint,Direction.values()[face],sprite,shade,ao);
    }
}
