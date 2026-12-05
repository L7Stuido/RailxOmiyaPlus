package com.omiyaplus.railx.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiDirection;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class FinePlacement {
    private FinePlacement() {}

    public static int heading(Player player) {
        return FineHeading.snap(player.getLookAngle(), player.getYRot());
    }

    public static FlexiDirection direction(Player player) { return direction(heading(player)); }

    public static FlexiDirection direction(int ordinal) {
        int index = Math.floorMod(ordinal, FineHeading.DIVISIONS);
        // Never extend Known's arrays or change its serialized indices.
        return (index & 1) == 0 ? FlexiDirection.Known.Companion.fromOrdinal(index / 2)
            : new FlexiDirection.FlatImpl(FineHeading.tangent(index));
    }

    public static FlexiDirection exact(Vec3 tangent, Vec3 normal) {
        var t = tangent.normalize();
        var n = normal.normalize();
        if (Math.abs(t.y) < 1e-10 && n.distanceToSqr(new Vec3(0, 1, 0)) < 1e-20) {
            var known = exactKnown(t);
            return known != null ? known : new FlexiDirection.FlatImpl(t);
        }
        return new FlexiDirection.Two(t, n);
    }

    public static FlexiDirection.Known exactKnown(Vec3 normalizedTangent) {
        if (Math.abs(normalizedTangent.y) > 1e-10) return null;
        int ordinal = (int) Math.round(Math.atan2(-normalizedTangent.z, normalizedTangent.x) * 64 / Math.PI);
        var known = FlexiDirection.Known.Companion.fromOrdinal(ordinal);
        return Math.min(known.getTangent().distanceToSqr(normalizedTangent),
            known.getTangent().add(normalizedTangent).lengthSqr()) < 1e-18 ? known : null;
    }
}
