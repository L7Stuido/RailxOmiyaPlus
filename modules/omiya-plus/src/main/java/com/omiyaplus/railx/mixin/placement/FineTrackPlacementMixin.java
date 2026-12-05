package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.placement.*;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlexiTrackPlacement.class)
public abstract class FineTrackPlacementMixin {
    @Inject(method = "resolveConnection", at = @At("HEAD"))
    private void railxOmiyaPlus$cacheHeading(Level level, Player player, BlockPos pos, BlockState state,
            ItemStack stack, FlexiTrackPlacement.Parameter parameter, FlexiTrackPlacement.CacheStorage cache,
            CallbackInfoReturnable<FlexiPlaceResult> cir) {
        if (cache instanceof FinePlacementCache fine) {
            int heading = parameter.isFlexible() ? FinePlacement.heading(player)
                : FlexiDirection.Known.Companion.roundFrom(player.getLookAngle()).getOrdinal();
            fine.railxOmiyaPlus$prepare(FineHeading.contextKey(heading, parameter.isFlexible(),
                parameter.getExtend(), parameter.getHasGirder()), level);
        }
    }

    @ModifyArg(method = "resolveConnection", at = @At(value = "INVOKE", target =
        "Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiTrackPlacement;resolveTrackEnd(Lnet/minecraft/world/level/Level;Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiPlacementInfo$TrackPoint;Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiPlacementInfo$TrackPoint;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/item/ItemStack;Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiTrackPlacement$Parameter;)Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiPlaceResult;"), index = 2)
    private FlexiPlacementInfo.TrackPoint railxOmiyaPlus$endpoint(FlexiPlacementInfo.TrackPoint point,
            @Local(argsOnly = true) Level level, @Local(argsOnly = true) Player player,
            @Local(argsOnly = true) FlexiTrackPlacement.Parameter parameter) {
        // Connecting to a placed track must follow its actual axis, regardless of the player's heading.
        if (!parameter.isFlexible() || level.getBlockState(point.getPos()).getBlock() instanceof ITrackBlock) return point;
        return new FlexiPlacementInfo.TrackPoint(point.getPos(), FinePlacement.direction(player).getTangent(), point.getNormal());
    }
}
