package com.omiyaplus.railx.placement;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShortConnectionTest {
    @Test void ss43SpruceTurnoutUsesEastEndInBothClickOrders() {
        Vec3 a = new Vec3(48.016671585567, 0.5, 10.213060687758);
        Vec3 west = new Vec3(-0.41107781507, 0.5625, -0.012552298816);
        Vec3 tangentA = new Vec3(-0.9816931346442557, 0, -0.1904693922716594);
        Vec3 tangentB = new Vec3(-0.9913554755051972, 0, -0.1312033581348602);
        assertTrue(ShortConnection.pointsOutward(tangentB, tangentA, a.subtract(west)));
        assertFalse(ShortConnection.pointsOutward(tangentA, tangentB, west.subtract(a)));

        Vec3 east = west.subtract(tangentB);
        Vec3 towardA = tangentB.scale(-1);
        assertTrue(ShortConnection.facesGap(tangentA, towardA, east.subtract(a)));
        assertTrue(ShortConnection.facesGap(towardA, tangentA, a.subtract(east)));
        var up = new Vec3(0, 1, 0);
        var track = new BezierConnection(Couple.create(new BlockPos(48, 0, 10), new BlockPos(0, 1, 0)),
                Couple.create(a, east), Couple.create(tangentA, towardA), Couple.create(up, up), true, false, null);
        assertEquals(48.51682352, track.getLength(), 1e-6);
        assertEquals(48.51673514, track.secondary().getLength(), 1e-6);
        assertFalse(CurveLengthProbe.tooLong(track));
    }

    @Test void gradeAndYawWrapDoNotChangeTheSelectedAxis() {
        Vec3 gap = new Vec3(48, 1, 3);
        Vec3 a = FineHeading.tangent(127).add(0, -.02, 0).normalize();
        Vec3 b = FineHeading.tangent(1).add(0, .01, 0).normalize();
        assertTrue(ShortConnection.pointsOutward(a, b.scale(-1), gap));
        assertTrue(ShortConnection.facesGap(a.scale(-1), b.scale(-1), gap));
        assertFalse(ShortConnection.pointsOutward(a.scale(-1), b.scale(-1), gap));
        assertFalse(ShortConnection.pointsOutward(new Vec3(0, 0, 1), a, new Vec3(48, 0, 0)));
        assertFalse(ShortConnection.facesGap(a.scale(-1), b, gap));
    }
}
