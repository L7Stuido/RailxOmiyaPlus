package com.omiyaplus.railx.switches.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Conservative swept rail envelopes, used only while rebuilding a turnout. */
final class RailClearance {
    record Steel(Vec3 a, Vec3 b, double radius) {}
    private final Map<Long, List<Steel>> steel = new HashMap<>();
    private final Map<Long, List<FlangeCut>> channels = new HashMap<>();
    private final double margin;
    RailClearance() { this(.01); }
    RailClearance(double margin) { this.margin = margin; }
    void add(Vec3 a, Vec3 b, double radius) {
        var segment = new Steel(a, b, radius);
        for (BlockPos p : cells(new AABB(a, b).inflate(radius))) steel.computeIfAbsent(p.asLong(), k -> new ArrayList<>()).add(segment);
    }
    void reserve(FlangeCut cut) {
        for (BlockPos p : cells(cut.bounds())) channels.computeIfAbsent(p.asLong(), k -> new ArrayList<>()).add(cut);
    }
    boolean free(Vec3 a, Vec3 b, double radius) {
        Set<Steel> checked = new HashSet<>(); Set<FlangeCut> cuts = new HashSet<>();
        for (BlockPos p : cells(new AABB(a, b).inflate(radius))) {
            for (Steel s : steel.getOrDefault(p.asLong(), List.of())) if (checked.add(s)
                && distanceSquared(a, b, s.a, s.b) < Math.pow(radius + s.radius + margin, 2)) return false;
            for (FlangeCut cut : channels.getOrDefault(p.asLong(), List.of()))
                if (cuts.add(cut) && cut.intersects(a, b, radius + margin)) return false;
        }
        return true;
    }
    private static Iterable<BlockPos> cells(AABB b) {
        return BlockPos.betweenClosed(BlockPos.containing(b.minX / 2, b.minY / 2, b.minZ / 2),
            BlockPos.containing(b.maxX / 2, b.maxY / 2, b.maxZ / 2));
    }
    static double distanceSquared(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 u = b.subtract(a), v = d.subtract(c), w = a.subtract(c);
        double aa = u.lengthSqr(), bb = u.dot(v), cc = v.lengthSqr(), dd = u.dot(w), ee = v.dot(w);
        if (aa < 1e-12) return a.distanceToSqr(c.add(v.scale(cc < 1e-12 ? 0 : Math.clamp(ee / cc, 0, 1))));
        if (cc < 1e-12) return c.distanceToSqr(a.add(u.scale(Math.clamp(-dd / aa, 0, 1))));
        double denominator = aa * cc - bb * bb;
        double s = denominator < 1e-12 ? 0 : Math.clamp((bb * ee - cc * dd) / denominator, 0, 1);
        double t = (bb * s + ee) / cc;
        if (t < 0) { t = 0; s = Math.clamp(-dd / aa, 0, 1); }
        else if (t > 1) { t = 1; s = Math.clamp((bb - dd) / aa, 0, 1); }
        return a.add(u.scale(s)).distanceToSqr(c.add(v.scale(t)));
    }
}
