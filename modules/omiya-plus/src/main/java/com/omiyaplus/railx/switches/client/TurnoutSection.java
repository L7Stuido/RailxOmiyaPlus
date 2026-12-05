package com.omiyaplus.railx.switches.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Immutable, local-space geometry. Only the renderer owns GL objects and reads the level. */
final class TurnoutSection {
    enum Detail { STRUCTURE, SEAT, FASTENER }

    final Vec3 origin;
    final AABB bounds;
    final Detail detail;
    final BlockPos[] samples;
    private final List<Quad> faces;
    final TurnoutSection distant;

    private record Quad(BladeMesh.Vertex[] vertices, Vec3[] points, Vec3 normal, float shade, int lightIndex) {}

    private TurnoutSection(Accumulator batch) {
        origin = Vec3.atLowerCornerOf(batch.origin);
        bounds = batch.bounds.inflate(.001);
        detail = batch.detail;
        samples = batch.lightIndices.keySet().toArray(BlockPos[]::new);
        faces = List.copyOf(batch.faces);
        var compact = detail == Detail.STRUCTURE ? compactFans(faces) : faces;
        distant = compact == faces ? this : new TurnoutSection(this, compact);
    }

    private TurnoutSection(TurnoutSection full,List<Quad> compact) {
        origin=full.origin;
        bounds=full.bounds;
        detail=full.detail;
        samples=full.samples;
        faces=compact;
        distant=this;
    }

    /** Two neighboring triangles in a clipping fan map to the same GPU diagonal in a quad.
     * Keep seams if their corner attributes, lighting sample, orientation or texture differ. */
    private static List<Quad> compactFans(List<Quad> faces) {
        List<Quad> compact=null;
        for (int i=0;i<faces.size();i++) {
            Quad a=faces.get(i);
            if (i+1<faces.size()) {
                Quad b=faces.get(i+1);
                if (a.points[2].equals(a.points[3]) && b.points[2].equals(b.points[3])
                    && a.lightIndex==b.lightIndex && a.normal.dot(b.normal)>.9999999
                    && sameCorner(a,0,b,0) && sameCorner(a,2,b,1)) {
                    if (compact==null) compact=new ArrayList<>(faces.subList(0,i));
                    compact.add(new Quad(new BladeMesh.Vertex[]{a.vertices[0],a.vertices[1],a.vertices[2],b.vertices[2]},
                        new Vec3[]{a.points[0],a.points[1],a.points[2],b.points[2]},a.normal,a.shade,a.lightIndex));
                    i++;
                    continue;
                }
            }
            if (compact!=null) compact.add(a);
        }
        return compact==null ? faces : List.copyOf(compact);
    }

    private static boolean sameCorner(Quad a,int i,Quad b,int j) {
        var va=a.vertices[i];
        var vb=b.vertices[j];
        return a.points[i].equals(b.points[j]) && Objects.equals(va.texture(),vb.texture())
            && va.data()[3]==vb.data()[3] && va.data()[4]==vb.data()[4] && va.data()[5]==vb.data()[5];
    }

    int faceCount() { return faces.size(); }

    boolean inLod(double distanceSquared, int fastenerDistance, int seatDistance) {
        return switch (detail) {
            case STRUCTURE -> true;
            case FASTENER -> distanceSquared <= (double)fastenerDistance * fastenerDistance;
            case SEAT -> distanceSquared <= (double)seatDistance * seatDistance;
        };
    }

    void emit(VertexConsumer out, int[] lights, Vec3 relativeTo) {
        for (var face : faces) {
            for (int i=0; i<4; i++) {
                var p = face.points[i];
                var data = face.vertices[i].data();
                int color = data[3];
                float shade = face.shade;
                out.addVertex((float)(p.x-relativeTo.x), (float)(p.y-relativeTo.y), (float)(p.z-relativeTo.z))
                    .setColor((int)((color&255)*shade), (int)(((color>>>8)&255)*shade),
                        (int)(((color>>>16)&255)*shade), color>>>24)
                    .setUv(Float.intBitsToFloat(data[4]), Float.intBitsToFloat(data[5]))
                    .setLight(lights[face.lightIndex])
                    .setNormal((float)face.normal.x, (float)face.normal.y, (float)face.normal.z);
            }
        }
    }

    /** A crossing face has exactly one owner, whose bounds include every corner. */
    static final class Builder {
        private record Key(BlockPos section, Detail detail) {}
        private final Map<Key,Accumulator> batches = new LinkedHashMap<>();

        void add(BladeMesh mesh, double opening, Detail detail) {
            mesh.visitPose(opening, (vertices, points) -> {
                Vec3 normal = BladeMesh.faceNormal(points);
                BlockPos sample = BladeMesh.lightPosition(points, normal);
                Vec3 p = points[0];
                BlockPos origin = BlockPos.containing(p.x,p.y,p.z);
                origin = new BlockPos(origin.getX() & ~15, origin.getY() & ~15, origin.getZ() & ~15);
                var key = new Key(origin,detail);
                var batch = batches.computeIfAbsent(key, k -> new Accumulator(k.section,k.detail));
                for (Vec3 corner : points) batch.bounds = batch.bounds == null
                    ? new AABB(corner,corner) : batch.bounds.minmax(new AABB(corner,corner));
                int light = batch.lightIndices.computeIfAbsent(sample, s -> batch.lightIndices.size());
                batch.faces.add(new Quad(vertices,points,normal,BladeMesh.shade(normal),light));
            });
        }

        List<TurnoutSection> finish() { return batches.values().stream().map(TurnoutSection::new).toList(); }
    }

    private static final class Accumulator {
        final BlockPos origin;
        final Detail detail;
        final Map<BlockPos,Integer> lightIndices = new LinkedHashMap<>();
        final List<Quad> faces = new ArrayList<>();
        AABB bounds;
        Accumulator(BlockPos origin, Detail detail) { this.origin = origin; this.detail = detail; }
    }
}
