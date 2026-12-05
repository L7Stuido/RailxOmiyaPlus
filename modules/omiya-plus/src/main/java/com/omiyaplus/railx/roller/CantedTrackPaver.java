package com.omiyaplus.railx.roller;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.BezierConnection;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import net.createmod.catnip.data.Pair;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/** Builds a roller height profile from the complete, potentially canted, track surface. */
public final class CantedTrackPaver {
	private static final double EPSILON = 1.0e-6;
	/** Extra samples keep the swept strip close to the Bezier arc instead of its coarse chord. */
	private static final int CURVE_SUBDIVISIONS = 8;

	private CantedTrackPaver() {}

	public static void pave(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to) {
		double start = Math.min(from, to);
        double end = Math.max(from, to);
        if (edge.isTurn()) {
			paveCurve(task, edge.getTurn(), start, end);
		} else {
			paveStraight(task, graph, edge, start, end);
		}
	}

	private static void paveStraight(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to) {
		Vec3 direction = VecHelper.clampComponentWise(
			edge.node2.getLocation().getLocation().subtract(edge.node1.getLocation().getLocation()), 1.0f
		);
		double stepLength = direction.length();
		if (stepLength <= EPSILON) return;

		int steps = (int) Math.round((to - from) / stepLength);
		if (steps <= 0) return;

		Object2DoubleOpenHashMap<Pair<Integer, Integer>> yLevels = new Object2DoubleOpenHashMap<>();
		double radius = -task.getHorizontalInterval().getFirst();
		double r1 = radius - .575;
		double r2 = radius + .575;
		double edgeLength = edge.getLength();

		for (int i = 0; i < steps; i++) {
			double distance0 = Mth.clamp(from + i * stepLength, 0.0, edgeLength);
			double distance1 = Mth.clamp(from + (i + 1) * stepLength, 0.0, edgeLength);
			double t0 = edgeLength <= EPSILON ? 0.0 : distance0 / edgeLength;
			double t1 = edgeLength <= EPSILON ? 0.0 : distance1 / edgeLength;

			Vec3 point0 = edge.getPosition(graph, t0).add(0.0, 3.0 / 16.0, 0.0);
			Vec3 point1 = edge.getPosition(graph, t1).add(0.0, 3.0 / 16.0, 0.0);
			Vec3 normal0 = edge.getNormal(graph, t0).normalize();
			Vec3 normal1 = edge.getNormal(graph, t1).normalize();
			Vec3 horizontal0 = normal0.cross(direction).normalize();
			Vec3 horizontal1 = normal1.cross(direction).normalize();

			Vec3 base0 = point0.add(normal0.scale(-1.175));
			Vec3 base1 = point1.add(normal1.scale(-1.175));
			addSegment(
				yLevels,
				base0.add(horizontal0.scale(r2)),
				base1.add(horizontal1.scale(r2)),
				base1.add(horizontal1.scale(r1)),
				base0.add(horizontal0.scale(r1)),
				0,
				0
			);
		}

		writeHeights(task, yLevels, 0);
	}

	private static void paveCurve(PaveTask task, BezierConnection curve, double from, double to) {
		Object2DoubleOpenHashMap<Pair<Integer, Integer>> yLevels = new Object2DoubleOpenHashMap<>();
		BlockPos blockEntityPosition = curve.bePositions.getFirst();
		double radius = -task.getHorizontalInterval().getFirst();
		double r1 = radius - .575;
		double r2 = radius + .575;

		Vec3 start = curve.starts.getFirst()
			.subtract(Vec3.atLowerCornerOf(blockEntityPosition))
			.add(0.0, 3.0 / 16.0, 0.0);
		Vec3 end = curve.starts.getSecond()
			.subtract(Vec3.atLowerCornerOf(blockEntityPosition))
			.add(0.0, 3.0 / 16.0, 0.0);
		Vec3 startHandle = curve.axes.getFirst().scale(curve.getHandleLength()).add(start);
		Vec3 endHandle = curve.axes.getSecond().scale(curve.getHandleLength()).add(end);

		int segmentCount = curve.getSegmentCount();
		float[] lookup = curve.getStepLUT();
		float localFrom = (float) (from / curve.getLength());
		float localTo = (float) (to / curve.getLength());
		var slip = com.omiyaplus.railx.switches.SlipRegistry.curve(curve);
		Vec3 localOrigin = Vec3.atLowerCornerOf(blockEntityPosition).scale(-1).add(0, 3 / 16d, 0);

		for (int i = 0; i < segmentCount; i++) {
			float segmentT0 = i * lookup[i] / segmentCount;
			float segmentT1 = (i + 1) == segmentCount ? 1.0f : (i + 1) * lookup[i + 1] / segmentCount;
			if (segmentT1 < localFrom || segmentT0 > localTo) continue;

			// A single Bezier chord underestimates the outer radius of a turn. Subdivide it
			// so every rasterized column follows the actual swept rail strip.
			for (int subdivision = 0; subdivision < CURVE_SUBDIVISIONS; subdivision++) {
				float u0 = (float) subdivision / CURVE_SUBDIVISIONS;
				float u1 = (float) (subdivision + 1) / CURVE_SUBDIVISIONS;
				float t = segmentT0 + (segmentT1 - segmentT0) * u0;
				float t1 = segmentT0 + (segmentT1 - segmentT0) * u1;

				Vec3 point = slip == null ? VecHelper.bezier(start, end, startHandle, endHandle, t) : slip.position(t).add(localOrigin);
				Vec3 normal = interpolateNormal(curve, t);
				Vec3 tangent = slip == null ? VecHelper.bezierDerivative(start, end, startHandle, endHandle, t).normalize() : slip.tangent(t);
				Vec3 horizontal = normal.cross(tangent).normalize();
				point = point.add(normal.scale(-1.175));

				Vec3 point1 = slip == null ? VecHelper.bezier(start, end, startHandle, endHandle, t1) : slip.position(t1).add(localOrigin);
				Vec3 normal1 = interpolateNormal(curve, t1);
				Vec3 tangent1 = slip == null ? VecHelper.bezierDerivative(start, end, startHandle, endHandle, t1).normalize() : slip.tangent(t1);
				Vec3 horizontal1 = normal1.cross(tangent1).normalize();
				point1 = point1.add(normal1.scale(-1.175));

				addSegment(
					yLevels,
					point.add(horizontal.scale(r2)),
					point1.add(horizontal1.scale(r2)),
					point1.add(horizontal1.scale(r1)),
					point.add(horizontal.scale(r1)),
					blockEntityPosition.getX(),
					blockEntityPosition.getZ()
				);
			}
		}

		writeHeights(task, yLevels, blockEntityPosition.getY());
	}

	private static Vec3 interpolateNormal(BezierConnection curve, float t) {
		Vec3 first = curve.normals.getFirst();
		Vec3 second = curve.normals.getSecond();
		return first.equals(second) ? first : VecHelper.slerp(t, first, second);
	}

	private static void addSegment(
		Object2DoubleOpenHashMap<Pair<Integer, Integer>> yLevels,
		Vec3 a3,
		Vec3 b3,
		Vec3 c3,
		Vec3 d3,
		int xOffset,
		int zOffset
	) {
		Vec2 a = new Vec2((float) a3.x, (float) a3.z);
		Vec2 b = new Vec2((float) b3.x, (float) b3.z);
		Vec2 c = new Vec2((float) c3.x, (float) c3.z);
		Vec2 d = new Vec2((float) d3.x, (float) d3.z);
		AABB bounds = new AABB(a3, b3).minmax(new AABB(c3, d3));

		for (int x = Mth.floor(bounds.minX); x <= bounds.maxX; x++) {
			for (int z = Mth.floor(bounds.minZ); z <= bounds.maxZ; z++) {
				Vec2 sample = new Vec2(x + .5f, z + .5f);
				boolean firstTriangle = isInTriangle(a, b, c, sample);
				if (!firstTriangle && !isInTriangle(a, c, d, sample)) continue;

				double y = firstTriangle
					? interpolateY(a3, b3, c3, sample)
					: interpolateY(a3, c3, d3, sample);
				Pair<Integer, Integer> key = Pair.of(x + xOffset, z + zOffset);
				if (!yLevels.containsKey(key) || yLevels.getDouble(key) > y) yLevels.put(key, y);
			}
		}
	}

	private static void writeHeights(
		PaveTask task,
		Object2DoubleOpenHashMap<Pair<Integer, Integer>> yLevels,
		int yOffset
	) {
		for (Map.Entry<Pair<Integer, Integer>, Double> entry : yLevels.object2DoubleEntrySet()) {
			double y = entry.getValue();
			int blockY = Mth.floor(y);
			double fraction = Math.floor((y - blockY) * 16.0) / 16.0;
			task.put(entry.getKey().getFirst(), entry.getKey().getSecond(), blockY + yOffset + (float) fraction);
		}
	}

	private static double interpolateY(Vec3 a, Vec3 b, Vec3 c, Vec2 point) {
		double abX = b.x - a.x;
		double abZ = b.z - a.z;
		double acX = c.x - a.x;
		double acZ = c.z - a.z;
		double apX = point.x - a.x;
		double apZ = point.y - a.z;
		double denominator = abX * acZ - acX * abZ;
		if (Math.abs(denominator) <= EPSILON) return (a.y + b.y + c.y) / 3.0;

		double weightB = (apX * acZ - acX * apZ) / denominator;
		double weightC = (abX * apZ - apX * abZ) / denominator;
		return a.y + weightB * (b.y - a.y) + weightC * (c.y - a.y);
	}

	private static boolean isInTriangle(Vec2 a, Vec2 b, Vec2 c, Vec2 point) {
		float pcx = point.x - c.x;
		float pcy = point.y - c.y;
		float cbx = c.x - b.x;
		float cby = c.y - b.y;
		float denominator = cby * (a.x - c.x) + cbx * (a.y - c.y);
		float s = cby * pcx + cbx * pcy;
		float t = (c.y - a.y) * pcx + (a.x - c.x) * pcy;
		return denominator < 0
			? s <= 0 && t <= 0 && s + t >= denominator
			: s >= 0 && t >= 0 && s + t <= denominator;
	}
}
