package com.omiyaplus.railx.mixin.performance;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.omiyaplus.railx.performance.RailRebuild;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackPropagator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = TrackPropagator.class, remap = false)
public abstract class TrackPropagatorMixin {
    @WrapMethod(method = "onRailAdded")
    private static TrackGraph omiya$measureRebuild(LevelAccessor reader, BlockPos pos, BlockState state,
                                                  Operation<TrackGraph> original) {
        if (!(reader instanceof ServerLevel level)) return original.call(reader, pos, state);
        try (var rebuild = new RailRebuild(level.dimension(), pos)) {
            return original.call(reader, pos, state);
        }
    }
}
