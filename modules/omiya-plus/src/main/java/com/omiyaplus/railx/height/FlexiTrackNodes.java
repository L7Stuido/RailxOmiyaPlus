package com.omiyaplus.railx.height;

import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Shared encoding for discovered graph nodes and optional physics compatibility. */
public final class FlexiTrackNodes {
    private FlexiTrackNodes() {}

    public static int heightPixels(double height) {
        return Mth.clamp((int) Math.round(height * 16), -16, 16);
    }

    public static TrackNodeLocation curveEnd(ResourceKey<Level> dimension, Vec3 actualStart,
                                              int heightPixels, int smoothingPixels) {
        var location = new TrackNodeLocation(actualStart.subtract(0, heightPixels / 16d, 0)).in(dimension);
        // The constructor may encode a remaining Y fraction as native YO rather than railx:D.
        location.yOffsetPixels += heightPixels + smoothingPixels;
        return location;
    }
}
