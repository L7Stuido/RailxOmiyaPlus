package com.omiyaplus.railx.placement;

import net.minecraft.world.phys.Vec3;

/** Rail axes are unsigned: 128 steps over a half turn give 1.40625 degrees. */
public final class FineHeading {
    public static final int DIVISIONS = 128;
    public static final double STEP = Math.PI / DIVISIONS;
    private FineHeading() {}

    public static double angle(Vec3 tangent) { return Math.atan2(-tangent.z,tangent.x); }

    public static double unsigned(double angle) {
        double value = angle % Math.PI;
        return value < 0 ? value + Math.PI : value;
    }

    /** Old K ordinals stay intact; the inserted axes are K0.5 ... K63.5. */
    public static String label(double angle) {
        if (!Double.isFinite(angle)) return null;
        int step = snap(angle);
        double error = Math.abs(unsigned(angle) - step * STEP);
        if (Math.min(error, Math.PI - error) > 1e-6) return null;
        return "K" + step / 2 + (step % 2 == 0 ? "" : ".5");
    }

    public static int snap(Vec3 look, float yaw) {
        double angle = look.x * look.x + look.z * look.z < 1e-12
            ? Math.toRadians(-yaw - 90.0) : Math.atan2(-look.z, look.x);
        return snap(angle);
    }

    public static int snap(double angle) {
        double unsigned = angle % Math.PI;
        if (unsigned < 0) unsigned += Math.PI;
        return (int) Math.round(unsigned / STEP) % DIVISIONS;
    }

    public static Vec3 tangent(int ordinal) {
        double angle = Math.floorMod(ordinal, DIVISIONS) * STEP;
        return new Vec3(Math.cos(angle), 0, -Math.sin(angle));
    }

    public static int contextKey(int heading, boolean flexible, boolean extend, boolean girder) {
        return heading | (flexible ? 256 : 0) | (extend ? 512 : 0) | (girder ? 1024 : 0);
    }
}
