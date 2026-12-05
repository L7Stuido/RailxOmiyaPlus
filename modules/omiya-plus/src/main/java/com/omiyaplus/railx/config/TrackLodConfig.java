package com.omiyaplus.railx.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class TrackLodConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED, CULL;
    public static final ModConfigSpec.IntValue SLEEPERS, RAILS;

    static {
        var builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Use simplified distant curve models in both normal and shader rendering.")
            .translation("railxomiyaplus.lod.enabled").define("enabled", true);
        CULL = builder.comment("Cull back-facing turnout geometry. Cached sections use GPU face culling.")
            .translation("railxomiyaplus.lod.cull_turnout_faces").define("cull_turnout_faces", true);
        SLEEPERS = builder.comment("Distance in blocks to simplify sleepers.")
            .translation("railxomiyaplus.lod.sleeper_distance").defineInRange("sleeper_distance", 40, 8, 2048);
        RAILS = builder.comment("Distance in blocks to simplify steel rails.")
            .translation("railxomiyaplus.lod.rail_distance").defineInRange("rail_distance", 80, 8, 2048);
        SPEC = builder.build();
    }

    private TrackLodConfig() {}
}
