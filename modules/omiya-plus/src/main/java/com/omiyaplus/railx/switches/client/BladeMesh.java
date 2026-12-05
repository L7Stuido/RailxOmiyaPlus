package com.omiyaplus.railx.switches.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Reuses the loaded rail model's vertices and atlas UVs, including resource-pack rails. */
public final class BladeMesh {
	private List<Face> faces = new ArrayList<>();
	private List<ClippedSolid> solids = new ArrayList<>();
	private boolean shared;
	private double lastOpening = Double.NaN;
	private long lastLightTick = Long.MIN_VALUE;
	private static Level lightLevel;
	private static long lightTick = Long.MIN_VALUE;
	private static final java.util.Map<BlockPos, Integer> LIGHT = new java.util.HashMap<>();
	static void clearLightCache() { LIGHT.clear(); lightLevel = null; lightTick = Long.MIN_VALUE; }
	public boolean isEmpty() { return faces.isEmpty() && solids.isEmpty(); }
	public int faceCount() { return faces.size() + solids.stream().mapToInt(s -> s.source.faceCount()).sum(); }
	public void clear() { if(shared){faces=new ArrayList<>();solids=new ArrayList<>();shared=false;}else{faces.clear();solids.clear();} lastOpening = Double.NaN; lastLightTick = Long.MIN_VALUE; }
	/** Completed geometry is shared only by client-thread session snapshots. */
	void shareFrom(BladeMesh source) { if(source==this)return;clear();faces=source.faces;solids=source.solids;shared=source.shared=true; }
	private void writable(){if(shared){faces=new ArrayList<>(faces);solids=new ArrayList<>(solids);shared=false;}}
	long retainedBytes() { return 1024L*faces.size()+solids.stream().mapToLong(s->java.util.Arrays.stream(s.poses).mapToLong(BladeMesh::retainedBytes).sum()+s.source.faces.size()*1024L).sum(); }
	void write(java.io.DataOutput out, GeometryCodec codec) throws java.io.IOException {
		out.writeInt(faces.size());
		for(var face:faces)for(int i=0;i<4;i++){codec.vertex(out,face.vertices[i]);GeometryCodec.vector(out,face.motion[i].closed());GeometryCodec.vector(out,face.motion[i].openDirection());}
		out.writeInt(solids.size());
		for(var solid:solids){out.writeDouble(solid.travel);for(var pose:solid.poses)pose.write(out,codec);}
	}
	void read(java.io.DataInput in, GeometryCodec codec) throws java.io.IOException {
		clear();int count=GeometryCodec.count(in,500000);
		for(int n=0;n<count;n++){Vertex[] v=new Vertex[4];BladePath.Motion[] m=new BladePath.Motion[4];
			for(int i=0;i<4;i++){v[i]=codec.vertex(in);m[i]=new BladePath.Motion(GeometryCodec.vector(in),GeometryCodec.vector(in));}faces.add(new Face(v,m));}
		int clipped=GeometryCodec.count(in,50000);
		for(int n=0;n<clipped;n++){double travel=in.readDouble();if(!Double.isFinite(travel)||travel<=0)throw new java.io.IOException("Invalid travel");
			BladeMesh[] poses=new BladeMesh[9];for(int i=0;i<9;i++){poses[i]=new BladeMesh();poses[i].read(in,codec);}solids.add(new ClippedSolid(poses,travel));}
	}
    /** Produces one exact display pose, without touching the immediate renderer's mutable state. */
    void visitPose(double opening, java.util.function.BiConsumer<Vertex[],Vec3[]> visitor) {
        for(var solid:solids) solid.at(opening).visitPose(0,visitor);
        for(var face:faces){
            Vec3[] points=new Vec3[4];
            for(int i=0;i<4;i++){
                var motion=face.motion[i];
                points[i]=opening==0 || motion.openDirection().lengthSqr()==0 ? motion.closed()
                    : motion.closed().add(motion.openDirection().scale(opening));
            }
            visitor.accept(face.vertices,points);
        }
    }

	public void addStatic(List<Vertex> polygon) { addFaces(polygon, null); }
	/** Geometry diagnostics use the exact vertex motions consumed by render(). */
	List<List<Vertex>> posed(double opening) {
		List<List<Vertex>> result=new ArrayList<>();
		for(var solid:solids)result.addAll(solid.at(opening).posed(0));
		for(var face:faces){List<Vertex> p=new ArrayList<>();for(int i=0;i<4;i++)p.add(new Vertex(face.motion[i].closed().add(face.motion[i].openDirection().scale(opening)),face.vertices[i].data,face.vertices[i].texture));result.add(p);}
		return result;
	}
	void addMorph(List<Vertex> closed,List<Vertex> open) {
		writable();
		if(closed.size()!=open.size())throw new IllegalArgumentException("Mismatched rail poses");
		for(int i=1;i+1<closed.size();i++) {
			int[] indices={0,i,i+1,i+1};Vertex[] vertices=new Vertex[4];BladePath.Motion[] motions=new BladePath.Motion[4];
			for(int j=0;j<4;j++){int index=indices[j];vertices[j]=closed.get(index);
				motions[j]=new BladePath.Motion(vertices[j].position,open.get(index).position.subtract(vertices[j].position));}
			faces.add(new Face(vertices,motions));
		}
	}
	public void addSolid(List<List<Vertex>> polygons, BladePath path, List<FlangeCut> cuts) {
		writable();
		if (polygons.isEmpty()) return;
		if (path == null) { MeshClip.subtract(polygons, cuts).forEach(this::addStatic); return; }
		var relevant = cuts.stream().filter(c -> c.affects(path)).filter(c -> polygons.stream().anyMatch(p -> p.stream().anyMatch(v ->
			c.bounds().inflate(path.throwDistance + path.halfWidth * 2 + 0.1).contains(v.position)))).toList();
		if (relevant.isEmpty()) { polygons.forEach(p -> add(p, path)); return; }
		BladeMesh source = new BladeMesh(); polygons.forEach(p -> source.add(p, path));
		solids.add(new ClippedSolid(source, relevant, path.throwDistance));
	}
	private static final class ClippedSolid {
		final BladeMesh source; final BladeMesh[] poses = new BladeMesh[9]; final double travel;
		ClippedSolid(BladeMesh[] poses,double travel){this.source=new BladeMesh();this.travel=travel;System.arraycopy(poses,0,this.poses,0,9);}
		ClippedSolid(BladeMesh source, List<FlangeCut> cuts, double travel) {
			this.source = source; this.travel = travel;
			for (int step = 0; step < poses.length; step++) poses[step] = bake(source, cuts, travel * step / (poses.length - 1));
		}
		BladeMesh at(double opening) { return poses[Math.clamp((int) Math.round(opening / travel * (poses.length - 1)), 0, poses.length - 1)]; }
		private static BladeMesh bake(BladeMesh source, List<FlangeCut> cuts, double next) {
			List<List<Vertex>> posed = new ArrayList<>();
			for (Face face : source.faces) {
				List<Vertex> polygon = new ArrayList<>();
				for (int i = 0; i < 3; i++) polygon.add(new Vertex(face.motion[i].closed().add(face.motion[i].openDirection().scale(next)), face.vertices[i].data,face.vertices[i].texture));
				posed.add(polygon);
			}
			BladeMesh rendered = new BladeMesh(); MeshClip.subtract(posed, cuts).forEach(rendered::addStatic); return rendered;
		}
	}

	public void add(List<Vertex> polygon, BladePath path) {
		if (polygon.size() < 3) return;
		// Subdivide the original faces for bending, without introducing gaps at the heel.
		List<Vertex> remainder = polygon;
		double min = polygon.stream().mapToDouble(v -> path.project(v.position).distance()).min().orElse(0);
		double max = polygon.stream().mapToDouble(v -> path.project(v.position).distance()).max().orElse(0);
		for (double s = Math.max(path.start, Math.floor(min * 4) / 4); s <= Math.min(path.start+path.length, max); s += 0.25) {
			final double plane = s;
			var low = clip(remainder, v -> path.project(v.position).distance() - plane, false);
			addFaces(low, path);
			remainder = clip(remainder, v -> path.project(v.position).distance() - plane, true);
			if (remainder.size() < 3) return;
		}
		addFaces(remainder, path);
	}

	private void addFaces(List<Vertex> polygon, BladePath path) {
		writable();
		if (path == null && polygon.size() == 4 && convexQuad(polygon)) {
			Vertex[] vertices = polygon.toArray(Vertex[]::new);
			faces.add(new Face(vertices, java.util.Arrays.stream(vertices).map(v -> new BladePath.Motion(v.position, Vec3.ZERO)).toArray(BladePath.Motion[]::new)));
			return;
		}
		for (int i = 1; i < polygon.size() - 1; i++) {
			Vertex[] vertices = {polygon.getFirst(), polygon.get(i), polygon.get(i + 1), polygon.get(i + 1)};
			if (vertices[1].position.subtract(vertices[0].position).cross(vertices[2].position.subtract(vertices[0].position)).lengthSqr() < 1e-14) continue;
			faces.add(new Face(vertices, java.util.Arrays.stream(vertices).map(v -> path == null
				? new BladePath.Motion(v.position, Vec3.ZERO) : path.motion(v.position)).toArray(BladePath.Motion[]::new)));
		}
	}
	private static boolean convexQuad(List<Vertex> p) {
		Vec3 n = p.get(1).position.subtract(p.get(0).position).cross(p.get(2).position.subtract(p.get(0).position));
		if (n.lengthSqr() < 1e-14) return false;
		for (int i = 0; i < 4; i++) {
			Vec3 a = p.get(i).position, b = p.get((i + 1) % 4).position, c = p.get((i + 2) % 4).position;
			if (b.subtract(a).cross(c.subtract(b)).dot(n) < -1e-12) return false;
		}
		return true;
	}

	public void render(Level level, PoseStack.Pose pose, VertexConsumer consumer, Vec3 origin, double opening) {
		if (lightLevel != level || lightTick != level.getGameTime()) { LIGHT.clear(); lightLevel = level; lightTick = level.getGameTime(); }
		for (ClippedSolid solid : solids) solid.at(opening).render(level, pose, consumer, origin, 0);
		boolean updatePose = lastOpening != opening;
		boolean updateLight = lastLightTick == Long.MIN_VALUE || level.getGameTime() - lastLightTick >= 5;
		boolean cull = com.omiyaplus.railx.lod.TrackFaceCulling.active();
        for (Face face : faces) {
            if (updatePose) {
				for (int i = 0; i < 4; i++) face.posed[i] = face.motion[i].closed().add(face.motion[i].openDirection().scale(opening));
				face.normal = faceNormal(face.posed);
				face.shade = shade(face.normal);
			}
			Vec3 pointOnFace = face.posed[0];
            if (cull && face.normal.x * (origin.x - pointOnFace.x) + face.normal.y * (origin.y - pointOnFace.y)
                    + face.normal.z * (origin.z - pointOnFace.z) < -0.0001) {
                face.needsLight = true;
                continue;
            }
            if (updateLight || face.needsLight) face.light = LIGHT.computeIfAbsent(lightPosition(face.posed, face.normal), p -> LevelRenderer.getLightColor(level, p));
			face.needsLight = false;
            Vec3 normal = face.normal;
			float shade = face.shade;
			for (int i = 0; i < 4; i++) {
				Vertex v = face.vertices[i];
				Vec3 point = face.posed[i];
				int color = v.data[3];
				consumer.addVertex(pose.pose(), (float) (point.x - origin.x), (float) (point.y - origin.y), (float) (point.z - origin.z))
					.setColor((int) ((color & 255) * shade), (int) (((color >>> 8) & 255) * shade),
						(int) (((color >>> 16) & 255) * shade), color >>> 24)
					.setUv(Float.intBitsToFloat(v.data[4]), Float.intBitsToFloat(v.data[5]))
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(face.light)
					.setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
			}
		}
		lastOpening = opening;
		if (updateLight) lastLightTick = level.getGameTime();
	}
	static BlockPos lightPosition(Vec3[] vertices, Vec3 normal) {
		// PH sleeper bottoms extend below the support surface. Sampling the first
		// bottom vertex reads the opaque support block and blackens the whole side.
		Vec3 center = Vec3.ZERO;
		for (var p : vertices) center = center.add(p);
		return BlockPos.containing(center.scale(1d / vertices.length).add(normal.scale(.03)).add(0, .25, 0));
	}
    static Vec3 faceNormal(Vec3[] quad) {
        // The diagonal cross is the sum of both triangle normals, including
        // when clipping leaves three almost collinear corners or a repeated last corner.
        Vec3 area = quad[2].subtract(quad[0]).cross(quad[3].subtract(quad[1]));
        double length = area.length();
        return length > 1e-14 ? area.scale(1 / length) : Vec3.ZERO;
    }
	static float shade(Vec3 normal) {
		return (float)(.6*normal.x*normal.x + .8*normal.z*normal.z + (normal.y>=0?1:.5)*normal.y*normal.y);
	}

	private static final class Face {
        boolean needsLight = true;
		final Vertex[] vertices;
		final BladePath.Motion[] motion;
		final Vec3[] posed = new Vec3[4];
		Vec3 normal;
		float shade;
		int light;
		Face(Vertex[] vertices, BladePath.Motion[] motion) { this.vertices = vertices; this.motion = motion; }
	}

	public record Vertex(Vec3 position, int[] data, String texture) {
		public Vertex(Vec3 position, int[] data) { this(position, data, null); }
		Vertex lerp(Vertex other, double t) {
			int[] out = data.clone();
			for (int offset : new int[] {4, 5}) {
				float a = Float.intBitsToFloat(data[offset]), b = Float.intBitsToFloat(other.data[offset]);
				out[offset] = Float.floatToRawIntBits((float) (a + (b - a) * t));
			}
			return new Vertex(position.lerp(other.position, t), out, texture);
		}
	}

    /** A milled head samples the narrower strip of its original face. The web keeps its side UVs. */
    static Vertex taperedVertex(List<Vertex> face, Vertex v, double x, Vec3 position) {
        double dx = x - v.position.x;
        if (Math.abs(dx) < 1e-9) return new Vertex(position,v.data,v.texture);
        var a = face.getFirst();
        for (int i=1; i+1<face.size(); i++) {
            var b=face.get(i); var c=face.get(i+1);
            Vec3 ab=b.position.subtract(a.position), ac=c.position.subtract(a.position);
            Vec3 normal=ab.cross(ac);
            if (normal.lengthSqr()<1e-16) continue;
            if (Math.abs(normal.y)<.65*normal.length()) break;
            double determinant=ab.x*ac.z-ac.x*ab.z;
            int[] data = v.data.clone();
            for (int k=4;k<=5;k++) {
                float base=Float.intBitsToFloat(a.data[k]);
                double slope=((Float.intBitsToFloat(b.data[k])-base)*ac.z
                    -(Float.intBitsToFloat(c.data[k])-base)*ab.z)/determinant;
                float min=base, max=base;
                for(var corner:face){
                    float value=Float.intBitsToFloat(corner.data[k]);
                    min=Math.min(min,value);max=Math.max(max,value);
                }
                data[k]=Float.floatToRawIntBits((float)Math.clamp(Float.intBitsToFloat(v.data[k])+slope*dx,min,max));
            }
            return new Vertex(position,data,v.texture);
        }
        return new Vertex(position,v.data,v.texture);
    }

	public static List<Vertex> read(BakedQuad quad, Matrix4f transform, Vec3 origin) {
		int[] data = quad.getVertices();
		int stride = data.length / 4;
		List<Vertex> result = new ArrayList<>(4);
		for (int i = 0; i < 4; i++) {
			int[] vertex = java.util.Arrays.copyOfRange(data, i * stride, (i + 1) * stride);
			Vector3f p = new Vector3f(Float.intBitsToFloat(vertex[0]), Float.intBitsToFloat(vertex[1]), Float.intBitsToFloat(vertex[2]));
			if (transform != null) transform.transformPosition(p);
			result.add(new Vertex(new Vec3(p.x, p.y, p.z).add(origin), vertex, quad.getSprite()==null?null:quad.getSprite().contents().name().toString()));
		}
		return result;
	}

	/** Sutherland-Hodgman clipping preserves boundary positions and interpolated UVs. */
	public static List<Vertex> clip(List<Vertex> input, ToDoubleFunction<Vertex> distance, boolean positive) {
		if (input.isEmpty()) return List.of();
		List<Vertex> out = new ArrayList<>();
		Vertex previous = input.getLast();
		double a = distance.applyAsDouble(previous) * (positive ? 1 : -1);
		for (Vertex current : input) {
			double b = distance.applyAsDouble(current) * (positive ? 1 : -1);
			boolean insideA = positive ? a >= 0 : a > 0;
			boolean insideB = positive ? b >= 0 : b > 0;
			if (insideA != insideB) out.add(previous.lerp(current, a / (a - b)));
			if (insideB) out.add(current);
			previous = current;
			a = b;
		}
		if (out.size() < 3) return List.of();
		for (int i = 1; i + 1 < out.size(); i++)
			if (out.get(i).position.subtract(out.getFirst().position).cross(out.get(i + 1).position.subtract(out.getFirst().position)).lengthSqr() > 1e-14) return out;
		return List.of();
	}

	public static void bake(List<BakedQuad> output, List<Vertex> polygon, BakedQuad source, Vec3 origin) {
		for (int i = 1; i + 1 < polygon.size(); i++) {
			Vertex[] vertices = {polygon.getFirst(), polygon.get(i), polygon.get(i + 1), polygon.get(i + 1)};
			int stride = source.getVertices().length / 4;
			int[] data = new int[stride * 4];
			for (int j = 0; j < 4; j++) {
				System.arraycopy(vertices[j].data, 0, data, j * stride, stride);
				Vec3 p = vertices[j].position.subtract(origin);
				data[j * stride] = Float.floatToRawIntBits((float) p.x);
				data[j * stride + 1] = Float.floatToRawIntBits((float) p.y);
				data[j * stride + 2] = Float.floatToRawIntBits((float) p.z);
			}
			output.add(new BakedQuad(data, source.getTintIndex(), source.getDirection(), source.getSprite(), source.isShade(), source.hasAmbientOcclusion()));
		}
	}

	public static List<BakedQuad> quads(BakedModel model, BlockState state) {
		List<BakedQuad> result = new ArrayList<>();
		for (int face = -1; face < 6; face++) {
			result.addAll(model.getQuads(state, face == -1 ? null : Direction.values()[face], RandomSource.create(42), ModelData.EMPTY, null));
		}
		return result;
	}
}
