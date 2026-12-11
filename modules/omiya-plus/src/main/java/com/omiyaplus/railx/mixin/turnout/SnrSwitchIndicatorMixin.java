package com.omiyaplus.railx.mixin.turnout;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.railwayteam.railways.content.switches.TrackSwitchBlockEntity;
import com.railwayteam.railways.content.switches.TrackSwitchRenderer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackSwitchRenderer.class, remap = false)
public abstract class SnrSwitchIndicatorMixin {
    @Unique
    private static boolean omiya$hideIndicator(TrackSwitchBlockEntity block) {
        return block.getLevel() == Minecraft.getInstance().level && TurnoutConfig.ENABLED.get();
    }

    @Inject(method = "renderTrackOverlay", at = @At("HEAD"), cancellable = true)
    private void omiya$hideDirectionPlate(TrackSwitchBlockEntity block, PoseStack pose, MultiBufferSource buffers,
                                          int light, int overlay, TrackTargetingBehaviour<?> target, CallbackInfo ci) {
        if (omiya$hideIndicator(block)) ci.cancel();
    }

    // Both flag draws precede the andesite handle, which is still used to throw the switch.
    @WrapOperation(method = "renderFlagState", require = 2, allow = 2,
        slice = @Slice(to = @At(value = "FIELD", target =
            "Lcom/railwayteam/railways/registry/CRBlockPartials;ANDESITE_SWITCH_HANDLE:Ldev/engine_room/flywheel/lib/model/baked/PartialModel;")),
        at = @At(value = "INVOKE", target =
            "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void omiya$hideFlag(SuperByteBuffer buffer, PoseStack pose, VertexConsumer vertices, Operation<Void> draw,
                                @Local(argsOnly = true) TrackSwitchBlockEntity block) {
        if (omiya$hideIndicator(block)) buffer.reset();
        else draw.call(buffer, pose, vertices);
    }
}
