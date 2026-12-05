package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.common.PreciseTrackPlacementOverlay;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.placement.FinePlacement;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(PreciseTrackPlacementOverlay.class)
public abstract class FinePlacementOverlayMixin {
    @Inject(method="displayPoint",at=@At("RETURN"),cancellable=true)
    private void omiya$halfHeading(FlexiDirection direction,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<String> ci){
        String label=com.omiyaplus.railx.placement.FineHeading.label(com.omiyaplus.railx.placement.FineHeading.angle(direction.getTangent()));
        String old=ci.getReturnValue();
        if(label!=null&&!old.startsWith("K"))ci.setReturnValue(label+" ("+old+")");
    }
    @ModifyArg(method = "preciseInfo$trackBlockInfo", at = @At(value = "INVOKE", target =
        "Lcom/lhwdev/minecraft/railx/common/PreciseTrackPlacementOverlay$PreciseTrackInfo;<init>(Lnet/minecraft/world/phys/Vec3;Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiDirection;Lcom/lhwdev/minecraft/railx/common/TrackBezierPointSelection;ZZILkotlin/jvm/internal/DefaultConstructorMarker;)V"), index = 1)
    private static FlexiDirection railxOmiyaPlus$preview(FlexiDirection original,
            @Local(argsOnly = true) LocalPlayer player, @Local(name = "virtual") boolean virtual,
            @Local(name = "track") ITrackBlock track) {
        return virtual && track instanceof FlexiTrackBlock && FlexiTrackPlacementClient.INSTANCE.isFlexibleClient()
            ? FinePlacement.direction(player) : original;
    }
}
