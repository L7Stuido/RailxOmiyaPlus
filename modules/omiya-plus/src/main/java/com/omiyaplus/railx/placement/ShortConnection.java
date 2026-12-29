package com.omiyaplus.railx.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlacementInfo;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlacementInfo.TrackEnd;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Orient the selected axes into the gap when their line intersection is outside it. */
public final class ShortConnection {
    private ShortConnection() {}

    public static FlexiPlacementInfo resolve(Level level, FlexiPlacementInfo info) {
        var from = info.getCurveFrom();
        var to = info.getCurveTo();
        Vec3 chord = to.getEnd().subtract(from.getEnd());
        boolean flipFrom = pointsOutward(from.getTangent(), to.getTangent(), chord);
        boolean flipTo = pointsOutward(to.getTangent(), from.getTangent(), chord.scale(-1));
        if (!flipFrom && !flipTo) return info;

        // Reverse the entire tangent (including grade), never the track's up normal.
        // Re-query the block so half-block starts, height and X/Z offsets stay exact.
        var first = flipFrom ? reverse(level, from) : from;
        var second = flipTo ? reverse(level, to) : to;
        Vec3 gap = second.getEnd().subtract(first.getEnd());
        if (!facesGap(first.getTangent(), second.getTangent(), gap)) return info;
        return new FlexiPlacementInfo(info.getMaterial(), info.getTrackItem(), first, second);
    }

    static boolean pointsOutward(Vec3 here, Vec3 there, Vec3 gap) {
        // Only intervene when both tangents point along the gap in the same
        // direction. Perpendicular ends have no unambiguous sign.
        return projection(here, gap) < 0 && projection(there, gap) < 0;
    }

    static boolean facesGap(Vec3 first, Vec3 second, Vec3 gap) {
        return first.dot(second) <= 0 && projection(first, gap) > 0 && projection(second, gap) < 0;
    }

    private static double projection(Vec3 tangent, Vec3 gap) {
        return tangent.x * gap.x + tangent.z * gap.z;
    }

    private static TrackEnd reverse(Level level, TrackEnd end) {
        Vec3 tangent = end.getTangent().scale(-1);
        Vec3 point = end.getBlock().getCurveStart(level, end.getPos(), end.getState(), tangent);
        return new TrackEnd(end.getState(), end.getPos(), point, tangent, end.getNormal());
    }
}
