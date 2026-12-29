package com.omiyaplus.railx.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiDirectionKt;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiState;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.utils.math.MathKt;
import com.omiyaplus.railx.platform.PlatformBlockEntity;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;

import java.util.ArrayList;
import java.util.function.Function;

public final class RotationLengthCheck {
    private RotationLengthCheck() {}

    public static boolean allowsRotation(FlexiTrackBlockEntity be, Player player, FlexiState next, Quaterniondc rotation) {
        // Match RailX build 18's signed axis selection, including its first-match tie break.
        var ends = new ArrayList<Vec3>();
        for (var direction : next.getShape().getAxes()) {
            ends.add(direction.getTangent());
            ends.add(direction.getTangent().scale(-1));
        }
        return allows(be, player, connection -> {
            var axis = FlexiDirectionKt.optimize(MathKt.transformUnit(rotation, connection.axes.getFirst()));
            Vec3 best = ends.getFirst();
            double max = Double.NEGATIVE_INFINITY;
            for (Vec3 end : ends) {
                double dot = end.dot(axis);
                if (dot > max) {
                    max = dot;
                    best = end;
                }
            }
            return best;
        });
    }

    public static boolean allows(FlexiTrackBlockEntity be, Player player, Function<BezierConnection, Vec3> axisFor) {
        var level = be.getLevel();
        if (level == null || level.isClientSide || be instanceof PlatformBlockEntity) return true;
        // updateEachConnections removes the old graph first. Inspect the same reciprocal
        // connections before entering it, without modifying the live curves or their caches.
        for (var connection : be.getConnections().values()) {
            if (!(level.getBlockEntity(connection.getKey()) instanceof TrackBlockEntity other)
                    || !other.getConnections().containsKey(be.getBlockPos())) continue;
            Vec3 axis = axisFor.apply(connection);
            Vec3 start = be.getBlock().getCurveStart(level, be.getBlockPos(), be.getBlockState(), axis);
            if (CurveLengthProbe.tooLong(connection, start, axis)) {
                player.displayClientMessage(Component.translatable("railxomiyaplus.track.rotation_too_long"), true);
                return false;
            }
        }
        return true;
    }
}
