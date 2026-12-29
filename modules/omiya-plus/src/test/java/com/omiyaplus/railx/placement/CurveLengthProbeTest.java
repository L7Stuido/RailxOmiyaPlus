package com.omiyaplus.railx.placement;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CurveLengthProbeTest {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private static BezierConnection curve(Vec3 a, Vec3 b, Vec3 axisA, Vec3 axisB) {
        return new BezierConnection(Couple.create(BlockPos.containing(a), BlockPos.containing(b)),
                Couple.create(a, b), Couple.create(axisA, axisB), Couple.create(UP, UP), true, false, null);
    }

    @Test void ss43FoldbackAndItsShortNeighbor() {
        var foldback = curve(new Vec3(96.089654588686, 1.0089479476246, 72.57532705084),
                new Vec3(0.098396234258, 0, 0.202150347755),
                new Vec3(-0.7991144555122253, -0.00707120914337461, -0.6011373262347386),
                new Vec3(-0.8032075314806448, 0, -0.5956993044924335));
        assertEquals(120.22, foldback.starts.getFirst().distanceTo(foldback.starts.getSecond()), 0.01);
        assertTrue(CurveLengthProbe.tooLong(foldback));
        assertEquals(35205.5770851173, foldback.getLength(), 1e-6);
        assertEquals(70411, foldback.getSegmentCount());

        var neighbor = curve(new Vec3(96.8887690442, 1.01601915676797, 73.176464377077),
                new Vec3(117.857612537362, 1.20336134372414, 88.744004742468),
                new Vec3(0.7991144555122253, 0.00707120914337461, 0.6011373262347386),
                new Vec3(-0.8074951917301106, -0.007168707884277316, -0.5898305900510941));
        assertFalse(CurveLengthProbe.tooLong(neighbor));
        assertEquals(26.11679717317579, neighbor.getLength(), 1e-6);
    }

    @Test void reverseOnlyOverflowAndRotationUseTheSameLimit() {
        var asymmetric = curve(Vec3.ZERO, new Vec3(900, 0, 50), new Vec3(1, 0, 0), new Vec3(0, 0, -1));
        var reverse = asymmetric.secondary();
        assertTrue(asymmetric.getLength() > 1000);
        assertTrue(reverse.getLength() < 1000);
        assertTrue(CurveLengthProbe.tooLong(reverse));
        assertTrue(CurveLengthProbe.tooLong(reverse, reverse.starts.getFirst(), reverse.axes.getFirst()));
    }

    @Test void limitUsesUnroundedLengthOfEachIndividualCurve() {
        for (double distance : new double[]{600, 600, 999.999999, 1000, 1000.000001}) {
            var segment = curve(Vec3.ZERO, new Vec3(distance, 0, 0), new Vec3(1, 0, 0), new Vec3(-1, 0, 0));
            assertEquals(distance, segment.getLength(), 1e-10);
            if (distance >= 1000) assertEquals(2000, segment.getSegmentCount());
            assertEquals(distance > 1000, CurveLengthProbe.tooLong(segment));
            assertEquals(distance > 1000, CurveLengthProbe.tooLong(segment, Vec3.ZERO, new Vec3(1, 0, 0)));
        }
    }
}
