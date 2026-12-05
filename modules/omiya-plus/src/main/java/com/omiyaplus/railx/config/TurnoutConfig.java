package com.omiyaplus.railx.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class TurnoutConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED, FROGS, SHOW_POINT_MACHINES;
    public static final ModConfigSpec.IntValue ANIMATION_TICKS, FASTENER_DISTANCE, SEAT_DISTANCE;
    public static final ModConfigSpec.BooleanValue LOD;
    public static final ModConfigSpec.DoubleValue LENGTH, RATIO, THROW, FLANGEWAY, GUARD_JOIN_DISTANCE;
    static {
        var b = new ModConfigSpec.Builder(); b.push("switch_blades");
        ENABLED = b.comment("Generate turnouts from track topology; no switch machine required.").define("enabled", true);
        SHOW_POINT_MACHINES = b.comment("Show the animated point machine at each switch toe.")
            .translation("railxomiyaplus.turnout.show_point_machines").define("show_point_machines", true);
        ANIMATION_TICKS = b.comment("Client playback duration in 50ms units, independent of server TPS/time synchronization. 8 = 0.4 seconds; 0 = instant.")
            .defineInRange("animation_ticks", 8, 0, 40);
        // New key intentionally ignores the old fixed length=4 setting.
        LENGTH = b.comment("Maximum local route survey distance, not a fixed blade length.").defineInRange("survey_length", 128.0, 8, 256);
        RATIO = b.comment("Blade length as a fraction of toe-to-frog length, extended if heel clearance needs it.").defineInRange("blade_length_ratio", 0.62, 0.25, 0.85);
        THROW = b.comment("Minimum toe opening; local clearance may require more.").defineInRange("throw", 0.20, 0.08, 0.5);
        FLANGEWAY = b.comment("Visual wheel-flange channel width, in blocks.").defineInRange("flangeway", 0.14, 0.06, 0.3);
        FROGS = b.comment("Generate fixed check rails and cut flange channels at rail intersections.").define("frogs_and_guard_rails", true);
        GUARD_JOIN_DISTANCE = b.comment("Maximum clear gap for joining guards on the same physical rail, in blocks. Opposite ends of a compound crossing remain separate.").defineInRange("guard_join_distance", 3.0, 0, 8);
        LOD = b.translation("railxomiyaplus.turnout.lod").define("turnout_lod", true);
        FASTENER_DISTANCE = b.comment("Keep 3D switch bearer fasteners within this distance (blocks).")
            .translation("railxomiyaplus.turnout.fastener_distance").defineInRange("fastener_distance",40,8,192);
        SEAT_DISTANCE = b.comment("Keep the raised rail seat overlays within this distance, at least as far as fasteners.")
            .translation("railxomiyaplus.turnout.seat_distance").defineInRange("seat_distance",80,8,192);
        b.pop(); SPEC = b.build();
    }
    private TurnoutConfig() {}
}
