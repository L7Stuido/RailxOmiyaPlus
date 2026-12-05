package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.DoorInstance;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One lightmap value per door, averaged along the closed model's footprint. */
final class DoorAmbientLight {
    static int sample(Level level, DoorInstance door, AABB bounds) {
        var center = bounds.getCenter();
        double radius = bounds.getXsize() / 3;
        var middle = position(door, center.x, center.z);
        var left = position(door, center.x - radius, center.z);
        var right = position(door, center.x + radius, center.z);
        int midLight = LevelRenderer.getLightColor(level, middle);
        int leftLight = left.equals(middle) ? midLight : LevelRenderer.getLightColor(level, left);
        int rightLight = right.equals(middle) ? midLight : LevelRenderer.getLightColor(level, right);
        return average(leftLight, midLight, rightLight);
    }

    static BlockPos position(DoorInstance door, double x, double z) {
        return BlockPos.containing(door.world(new Vec3(x, 1, z)));
    }

    static int average(int a, int b, int c) {
        // UV2 has 16 coordinate units per light level. Keep the intermediate precision.
        int block = ((a & 0xffff) + (b & 0xffff) + (c & 0xffff) + 1) / 3;
        int sky = ((a >>> 16) + (b >>> 16) + (c >>> 16) + 1) / 3;
        return (sky << 16) | block;
    }
}
