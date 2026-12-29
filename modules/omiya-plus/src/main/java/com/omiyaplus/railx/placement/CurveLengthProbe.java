package com.omiyaplus.railx.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlacementInfo;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.world.phys.Vec3;

/** Marker on the starts of a throwaway connection. Only its runtime length is used. */
public final class CurveLengthProbe extends Couple<Vec3> {
    public static final int LIMIT = 1000;
    public static final String MESSAGE = "create.track.railxomiyaplus.curve_too_long";

    private CurveLengthProbe(Vec3 start, Vec3 end) {
        super(start, end);
    }

    public static boolean tooLong(BezierConnection curve) {
        return tooLong(curve, curve.starts.getFirst(), curve.axes.getFirst());
    }

    static boolean tooLong(BezierConnection curve, Vec3 start, Vec3 axis) {
        // The far end gets secondary(). With asymmetry correction disabled, its
        // handle length can differ. Both directions require their own marked starts.
        Vec3 end = curve.starts.getSecond();
        Vec3 otherAxis = curve.axes.getSecond();
        var forward = new BezierConnection(curve.bePositions, new CurveLengthProbe(start, end),
                Couple.create(axis, otherAxis), curve.normals, curve.isPrimary(), curve.hasGirder, curve.getMaterial());
        if (forward.getLength() > LIMIT) return true;
        var reverse = new BezierConnection(curve.bePositions.swap(), new CurveLengthProbe(end, start),
                Couple.create(otherAxis, axis), curve.normals.swap(), !curve.isPrimary(), curve.hasGirder, curve.getMaterial());
        return reverse.getLength() > LIMIT;
    }

    public static boolean tooLong(FlexiPlacementInfo info) {
        if (info.getCurve() != null) return tooLong(info.getCurve());
        // RailX build 18 drops the connection when its own estimate exceeds 10,000.
        // Recover the same inputs for the actual Create calculation before returning an error.
        if (info.getCurveStub() == null) return false;
        var from = info.getCurveFrom();
        var to = info.getCurveTo();
        var candidate = new BezierConnection(Couple.create(from.getPos(), to.getPos()),
                Couple.create(from.getEnd(), to.getEnd()), Couple.create(from.getTangent(), to.getTangent()),
                Couple.create(from.getNormal(), to.getNormal()), true, info.getHasGirder(), info.getMaterial());
        return tooLong(candidate);
    }
}
