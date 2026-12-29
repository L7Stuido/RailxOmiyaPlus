package com.omiyaplus.railx.performance;

import com.simibubi.create.content.trains.graph.TrackEdge;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Create 6.0.10 curve/curve intersection, with an ordered XZ broad phase. */
public final class CurveIntersectionSolver {
    private static final int LEAF_SIZE = 8;
    private static final int PAGE_SIZE = 65536;
    private static final double PADDING = 1e-7;

    private CurveIntersectionSolver() {}

    /** A null result asks the caller to run the original operation. */
    @Nullable
    public static Collection<double[]> intersect(TrackEdge a, TrackEdge b, @Nullable RailRebuild rebuild) {
        if (!a.isTurn() || !b.isTurn() || a.getClass() != TrackEdge.class || b.getClass() != TrackEdge.class)
            return null;
        if (a.isInterDimensional() || b.isInterDimensional()) return List.of();
        Vec3 startA = a.node1.getLocation().getLocation();
        Vec3 startB = b.node1.getLocation().getLocation();
        if (startA.y != a.node2.getLocation().getLocation().y || startA.y != startB.y
                || startA.y != b.node2.getLocation().getLocation().y) return List.of();

        // getTurn attaches the current ROP layout before reading either curve's effective bounds.
        var first = a.getTurn();
        var second = b.getTurn();
        if (!first.getBounds().intersects(second.getBounds())) return List.of();

        int n = first.getSegmentCount();
        int m = second.getSegmentCount();
        if (n <= 0 || m <= 0) return List.of();
        double lengthA = a.getLength();
        double lengthB = b.getLength();
        if (rebuild != null) rebuild.pair(a, b, n, m, lengthA, lengthB);
        if (!Double.isFinite(lengthA) || !Double.isFinite(lengthB) || lengthA <= 0 || lengthB <= 0)
            return null;

        // The first point is the graph node. Subsequent points use half-block distance
        // offsets, not getSegmentT: Create rounds down and ROP slip curves round up.
        var hits = new ArrayList<Hit>();
        Vec3 previous = startB;
        for (int base = 0; base < m; ) {
            int size = Math.min(PAGE_SIZE, m - base);
            Vec3[] points = new Vec3[size + 1];
            points[0] = previous;
            for (int j = 1; j <= size; j++)
                points[j] = b.getPosition(null, ((base + j) * 0.5) / lengthB);
            Range root = new Range(points, 0, size);
            Vec3 p = startA;
            long tested = 0;
            for (int i = 0; i < n; i++) {
                Vec3 q = a.getPosition(null, ((i + 1) * 0.5) / lengthA);
                tested += root.query(points, base, p, q, i, hits);
                p = q;
            }
            if (rebuild != null) rebuild.exactTests += tested;
            previous = points[size];
            base += size;
        }

        // Very long curves are paged to bound scratch space. Stable sorting restores
        // Create's i-then-j order across pages, including duplicate endpoint hits.
        if (m > PAGE_SIZE) hits.sort(Comparator.comparingInt(Hit::row));
        if (hits.isEmpty()) return List.of();
        var result = new ArrayList<double[]>(hits.size());
        for (Hit hit : hits) result.add(hit.distances());
        return result;
    }

    private record Hit(int row, double[] distances) {}

    /** Children cover contiguous runs of segments and share exactly one endpoint. */
    private static final class Range {
        private final int from, to;
        private final double minX, minZ, maxX, maxZ;
        private final Range left, right;

        Range(Vec3[] points, int from, int to) {
            this.from = from;
            this.to = to;
            if (to - from > LEAF_SIZE) {
                int mid = (from + to) >>> 1;
                left = new Range(points, from, mid);
                right = new Range(points, mid, to);
                minX = Math.min(left.minX, right.minX);
                minZ = Math.min(left.minZ, right.minZ);
                maxX = Math.max(left.maxX, right.maxX);
                maxZ = Math.max(left.maxZ, right.maxZ);
                return;
            }

            left = right = null;
            double x0 = points[from].x, x1 = x0;
            double z0 = points[from].z, z1 = z0;
            for (int j = from + 1; j <= to; j++) {
                x0 = Math.min(x0, points[j].x);
                x1 = Math.max(x1, points[j].x);
                z0 = Math.min(z0, points[j].z);
                z1 = Math.max(z1, points[j].z);
            }
            minX = x0;
            maxX = x1;
            minZ = z0;
            maxZ = z1;
        }

        int query(Vec3[] points, int base, Vec3 p, Vec3 q, int i, List<Hit> hits) {
            double x0 = Math.min(p.x, q.x) - PADDING, x1 = Math.max(p.x, q.x) + PADDING;
            double z0 = Math.min(p.z, q.z) - PADDING, z1 = Math.max(p.z, q.z) + PADDING;
            if (maxX < x0 || minX > x1 || maxZ < z0 || minZ > z1) return 0;
            if (left != null)
                return left.query(points, base, p, q, i, hits) + right.query(points, base, p, q, i, hits);

            int tested = 0;
            for (int j = from; j < to; j++) {
                Vec3 r = points[j], s = points[j + 1];
                if (Math.max(r.x, s.x) < x0 || Math.min(r.x, s.x) > x1
                        || Math.max(r.z, s.z) < z0 || Math.min(r.z, s.z) > z1) continue;
                tested++;
                double[] hit = VecHelper.intersectRanged(p, r, q, s, Axis.Y);
                if (hit == null) continue;
                hit[0] += i * 0.5;
                hit[1] += (base + j) * 0.5;
                hits.add(new Hit(i, hit));
            }
            return tested;
        }
    }
}
