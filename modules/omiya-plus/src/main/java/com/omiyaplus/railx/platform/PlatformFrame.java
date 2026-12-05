package com.omiyaplus.railx.platform;

import net.minecraft.world.phys.Vec3;

public record PlatformFrame(Vec3 right,Vec3 up,Vec3 forward) {
    public static PlatformFrame of(Vec3 tangent,Vec3 normal) {
        Vec3 forward=tangent.normalize(),right=normal.cross(forward).normalize();
        return new PlatformFrame(right,forward.cross(right).normalize(),forward);
    }
    public Vec3 transform(double x,double y,double z) { return right.scale(x).add(up.scale(y)).add(forward.scale(z)); }
}
