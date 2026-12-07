package com.omiyaplus.railx.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client draw limits; zero follows the current chunk render-distance slider. */
public final class PlatformRenderConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue PLATFORM_DISTANCE, DOOR_DISTANCE, STATION_LOD;
    static {
        var b=new ModConfigSpec.Builder();b.push("rendering");
        PLATFORM_DISTANCE=b.comment("Platform draw distance in blocks (metres). 0 = current client chunk render distance x 16; updates live.")
            .defineInRange("platform_distance",0,0,4096);
        DOOR_DISTANCE=b.comment("Screen-door and editor model draw distance in blocks (metres). 0 = current client chunk render distance x 16; updates live.")
            .defineInRange("door_distance",0,0,4096);
        STATION_LOD=b.comment("Station facility detail distance in blocks. Beyond this distance, small surfaces and belt motion are simplified.")
            .defineInRange("station_facility_lod",48,8,256);
        b.pop();SPEC=b.build();
    }
    public static int blocks(int configured,int renderChunks){return configured>0?configured:Math.max(1,renderChunks)*16;}
    private PlatformRenderConfig(){}
}
