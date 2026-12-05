package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.placement.FinePlacement;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlexiTrackBlockItem.class)
public abstract class FineTrackBlockItemMixin {
    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void railxOmiyaPlus$finePlacement(BlockPlaceContext context, BlockState state, CallbackInfo ci) {
        if (!(state.getBlock() instanceof FlexiTrackBlock) || context.getPlayer() == null
            || !FlexiTrackPlacement.INSTANCE.isFlexible(context.getLevel(), context.getItemInHand())) return;
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof FlexiTrackBlockEntity be)) return;
        be.updateState(be.getState().copy(new FlexiShape.Single(FinePlacement.direction(context.getPlayer())), be.getState().getTilt()));
        ci.cancel();
    }
}
