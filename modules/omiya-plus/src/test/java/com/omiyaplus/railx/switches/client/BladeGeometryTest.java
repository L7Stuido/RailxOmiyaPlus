package com.omiyaplus.railx.switches.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class BladeGeometryTest {
    @Test void slopingTreadKeepsBothRimsAcrossTriangleSeamsAndExcludesTheFoot() {
        var frame = path(1).route.at(.25);
        var rail = frame.center();
        var a = new BladeMesh.Vertex(new Vec3(0, .27, -.125), new int[8]);
        var b = new BladeMesh.Vertex(new Vec3(0, .281, .125), new int[8]);
        var c = new BladeMesh.Vertex(new Vec3(1, .281, .125), new int[8]);
        var d = new BladeMesh.Vertex(new Vec3(1, .27, -.125), new int[8]);
        var foot = BladeMesh.read(quad(0, 1, -.15, .15, .003), null, Vec3.ZERO);
        var hits = new java.util.ArrayList<Vec3>();
        TurnoutScene.Prepared.treadSection(List.of(foot, List.of(a,c,d), List.of(a,b,c)), frame, rail, rail, hits);
        var extent = hits.stream().mapToDouble(v -> v.z).summaryStatistics();
        assertEquals(-.125, extent.getMin(), 1e-8);
        assertEquals(.125, extent.getMax(), 1e-8);
        assertTrue(hits.stream().allMatch(v -> v.y >= .27));
    }
	private static BladePath path(int side) {
		return new BladePath(new Vec3[] {Vec3.ZERO, new Vec3(6, 0, 0)}, new Vec3[] {new Vec3(0, 0, 1), new Vec3(0, 0, 1)}, 4, side);
	}
	@Test void toeOpensInwardsAndHeelDoesNotMoveOnEitherSide() {
		for (int side : new int[] {-1, 1}) {
			var path = path(side);
			Vec3 heel = new Vec3(4, 0.34, side * 0.965);
			var fixed = path.motion(heel);
			assertEquals(0, fixed.closed().distanceTo(heel), 1e-10);
			assertEquals(0, fixed.openDirection().lengthSqr(), 1e-12);
			var toe = path.motion(new Vec3(0, 0.34, side * 0.965));
			assertEquals(-side, toe.openDirection().z, 1e-10);
			assertEquals(0.34, toe.closed().y, 1e-10);
		}
	}
	@Test void cantDisplacementStaysInTrackPlane() {
		Vec3 right = new Vec3(0, -0.5, Math.sqrt(0.75));
		Vec3 up = new Vec3(0, Math.sqrt(0.75), 0.5);
		var path = new BladePath(new Vec3[] {Vec3.ZERO, new Vec3(6, 0, 0)}, new Vec3[] {right, right}, 4, 1);
		var motion = path.motion(right.scale(0.965));
		assertEquals(0, motion.openDirection().dot(up), 1e-10);
		assertTrue(motion.openDirection().y > 0);
	}
	@Test void clippingConservesAreaAndInterpolatesUvAtBothCuts() {
		var polygon = BladeMesh.read(quad(-1, 5, 0.9, 1.0, 0.3), null, Vec3.ZERO);
		var before = BladeMesh.clip(polygon, v -> v.position().x, false);
		var middle = BladeMesh.clip(BladeMesh.clip(polygon, v -> v.position().x, true), v -> v.position().x - 4, false);
		var after = BladeMesh.clip(polygon, v -> v.position().x - 4, true);
		assertEquals(area(polygon), area(before) + area(middle) + area(after), 1e-7);
		for (var v : middle) assertEquals((v.position().x + 1) / 6, Float.intBitsToFloat(v.data()[4]), 1e-6);
	}
	@Test void stockRailAndSleepersSurviveWhileMovingRailIsClipped() {
		var mask = new BladeBlockMask(BlockPos.ZERO, path(1));
		var moving = quad(-1, 5, 0.84, 1.09, 0.3);
		var stock = quad(-1, 5, -1.09, -0.84, 0.3);
		var sleeper = quad(0, 1, -1.3, 1.3, 0.13);
		var mesh = new BladeMesh();
		var kept = mask.filter(List.of(moving, stock, sleeper), mesh);
		assertTrue(kept.contains(stock));
		assertTrue(kept.contains(sleeper));
		assertFalse(kept.contains(moving));
		assertFalse(mesh.isEmpty());
		double remaining = kept.stream().filter(q -> q != stock && q != sleeper)
			.mapToDouble(q -> area(BladeMesh.read(q, null, Vec3.ZERO))).sum();
		assertEquals(2 * 0.25, remaining, 1e-6);
	}
	private static double area(List<BladeMesh.Vertex> vertices) {
		double area = 0;
		for (int i = 1; i + 1 < vertices.size(); i++) area += vertices.get(i).position().subtract(vertices.getFirst().position())
			.cross(vertices.get(i + 1).position().subtract(vertices.getFirst().position())).length() / 2;
		return area;
	}
	private static BakedQuad quad(double from, double to, double left, double right, double height) {
		int[] data = new int[32];
		double[][] points = {{from,height,left},{from,height,right},{to,height,right},{to,height,left}};
		for (int i = 0; i < 4; i++) {
			for (int j = 0; j < 3; j++) data[i*8+j] = Float.floatToRawIntBits((float) points[i][j]);
			data[i*8+3] = -1;
			data[i*8+4] = Float.floatToRawIntBits((float) ((points[i][0] - from) / (to - from)));
		}
		return new BakedQuad(data, -1, Direction.UP, null, true);
	}
}
