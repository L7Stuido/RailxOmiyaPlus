package com.omiyaplus.railx.placement;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class FineHeadingTest {
    @Test void halfStepLabelsKeepOldKOrdinalsAndPreciseAnglesRemainDistinct(){
        for(int i=0;i<128;i++)for(int turn=-3;turn<=3;turn++){
            assertEquals("K"+i/2+(i%2==0?"":".5"),FineHeading.label((i+turn*128)*FineHeading.STEP));
            assertNull(FineHeading.label((i+.1+turn*128)*FineHeading.STEP));
        }
        assertEquals("K63.5",FineHeading.label(-FineHeading.STEP));
    }
    @Test void allStepsRoundTripAndOldStepsStayAtTheirOriginalAngles() {
        assertEquals(1.40625, Math.toDegrees(FineHeading.STEP), 1e-12);
        for (int i = 0; i < 128; i++) {
            var tangent = FineHeading.tangent(i);
            assertEquals(i, FineHeading.snap(tangent, 0));
            assertEquals(i, FineHeading.snap(tangent.scale(-1), 0));
            assertEquals(i, FineHeading.snap((i - .499) * FineHeading.STEP));
            assertEquals(i, FineHeading.snap((i + .499) * FineHeading.STEP));
            if (i % 2 == 0) assertEquals(i / 2 * 2.8125, Math.toDegrees(i * FineHeading.STEP), 1e-12);
        }
        assertEquals(0, FineHeading.snap(-1e-8));
        assertEquals(0, FineHeading.snap(Math.PI - 1e-8));
    }

    @Test void lookingVerticallyUsesMinecraftYawAndHandlesMultipleTurns() {
        for (float yaw : new float[]{0, 90, -90, 180, 271, -721, 1083}) {
            int expected = FineHeading.snap(Math.toRadians(-yaw - 90));
            assertEquals(expected, FineHeading.snap(new Vec3(0, -1, 0), yaw));
            assertEquals(expected, FineHeading.snap(new Vec3(0, 1, 0), yaw));
        }
        assertEquals(64, FineHeading.snap(new Vec3(0, -1, 0), 0));
    }

    @Test void graphQuantizationDistinguishesEveryHalfBlockEndpointWithOffsets() {
        // The actual RailX graph roundtrip is additionally exercised by the runtime harness.
        for (double x : new double[]{-1, -.997, -.125, 0, .123, 1})
            for (double z : new double[]{-1, -.803, 0, .329, 1}) {
                var coordinates = new HashSet<String>();
                for (int i = 0; i < 256; i++) {
                    double angle = i * FineHeading.STEP;
                    assertTrue(coordinates.add(Math.round((x + .5 * Math.cos(angle)) * 128) + ":"
                        + Math.round((z - .5 * Math.sin(angle)) * 128)), "aliased graph endpoints");
                }
            }
    }

    @Test void cacheReusesSameHeadingButInvalidatesHalfStepsModesAndWorlds() {
        var context = new PlacementCacheContext();
        var world = new Object();
        int key = FineHeading.contextKey(1, true, true, false);
        assertTrue(context.change(key, world));
        for (int i = 0; i < 20; i++) assertFalse(context.change(key, world));
        assertTrue(context.change(FineHeading.contextKey(2, true, true, false), world));
        assertTrue(context.change(FineHeading.contextKey(2, false, true, false), world));
        assertTrue(context.change(FineHeading.contextKey(2, false, false, false), world));
        assertTrue(context.change(FineHeading.contextKey(2, false, false, true), world));
        assertTrue(context.change(FineHeading.contextKey(2, false, false, true), new Object()));
    }
}
