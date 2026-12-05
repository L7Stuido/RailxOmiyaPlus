package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Locate the two inner switch points behind the acute crossing of a four-end slip. */
final class SlipBladeClearance {
    static void fit(List<TurnoutBinding> bindings) {
        var forks = bindings.stream().filter(b -> !b.crossingOnly && b.bladeStart > 0).toList();
        for (int i = 0; i < forks.size(); i++) {
            var a = forks.get(i);
            for (int j = i + 1; j < forks.size(); j++) {
                var b = forks.get(j);
                if (a.graph != b.graph || !sameFarEnds(a, b)) continue;
                int ai = a.sharedLead(0) ? 0 : 1, bi = b.sharedLead(0) ? 0 : 1;
                if (!a.sharedLead(ai) || !b.sharedLead(bi)) continue;
                var fitted = fit(a.paths[ai], b.paths[bi]);
                a.paths[ai] = fitted[0];
                b.paths[bi] = fitted[1];
            }
        }
    }

    private static boolean sameFarEnds(TurnoutBinding a, TurnoutBinding b) {
        var a0 = a.routes[0].spans.getLast().edge().node2;
        var a1 = a.routes[1].spans.getLast().edge().node2;
        var b0 = b.routes[0].spans.getLast().edge().node2;
        var b1 = b.routes[1].spans.getLast().edge().node2;
        return a0 != a1 && ((a0 == b0 && a1 == b1) || (a0 == b1 && a1 == b0));
    }

    static BladePath[] fit(BladePath a, BladePath b) {
        var ta = a.route.at(a.start);
        var tb = b.route.at(b.start);
        var toeA = a.route.rail(a.start, a.side);
        var toeB = b.route.rail(b.start, b.side);
        if (ta.forward().dot(tb.forward()) < .7 || toeA.distanceToSqr(toeB) > 2.25)
            return new BladePath[]{a, b};
        Vec3 heelA = a.route.rail(a.start + a.length, a.side);
        Vec3 heelB = b.route.rail(b.start + b.length, b.side);
        Vec3 center = toeA.lerp(toeB, .5);
        Vec3 axis = heelA.lerp(heelB, .5).subtract(center).normalize();
        Vec3 across = axis.cross(ta.up().add(tb.up())).normalize();
        if (heelA.subtract(heelB).dot(across) < 0) across = across.scale(-1);
        return new BladePath[]{clear(a, center, across), clear(b, center, across.scale(-1))};
    }

    private static BladePath clear(BladePath path, Vec3 center, Vec3 outward) {
        // Work back from the fixed heel. Keep room for the metal and the complete
        // throw even when the adjacent switch is operated independently.
        double margin = path.halfWidth * 2.1 + Math.max(path.throwDistance, path.gap) + .02;
        double heel = path.start + path.length;
        for (double s = heel; s >= path.start; s -= .0625) {
            if (path.route.rail(s, path.side).subtract(center).dot(outward) >= margin) continue;
            double toe = Math.min(s + .0625, heel - .25);
            return toe > path.start ? path.startingAt(toe) : path;
        }
        return path;
    }

    private SlipBladeClearance() {}
}
