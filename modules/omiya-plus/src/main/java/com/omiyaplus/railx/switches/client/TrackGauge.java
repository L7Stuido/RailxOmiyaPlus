package com.omiyaplus.railx.switches.client;

import com.simibubi.create.content.trains.track.TrackMaterial;

/** Track centre spacing used by turnout geometry. Railways stores the gauge in
 * its TrackType rather than exposing it through Create's TrackMaterial API. */
final class TrackGauge {
    static final double STANDARD_HALF = .965;
    // S&R SegmentAngles adjusts Create's .965 render offset, not the outline box.
    static final double NARROW_HALF = STANDARD_HALF - 7 / 16d;
    static final double WIDE_HALF = STANDARD_HALF + .5;

    private TrackGauge() {}

    static boolean supported(TrackMaterial material) {
        String id = String.valueOf(material.trackType.id).toLowerCase(java.util.Locale.ROOT);
        return !id.contains("monorail") && (material.trackType == TrackMaterial.TrackType.STANDARD
            || id.contains("narrow") || id.contains("wide") || id.contains("universal"));
    }

    static double half(TrackMaterial material) {
        String id = String.valueOf(material.trackType.id).toLowerCase(java.util.Locale.ROOT);
        if (id.contains("narrow")) return NARROW_HALF;
        if (id.contains("wide")) return WIDE_HALF;
        if (id.contains("universal") && !material.id.getPath().equals("phantom")) return NARROW_HALF;
        return STANDARD_HALF;
    }
}
