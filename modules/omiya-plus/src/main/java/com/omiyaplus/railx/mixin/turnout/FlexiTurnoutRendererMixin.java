package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.*;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import net.createmod.catnip.render.SuperByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FlexiTrackRenderer.class, remap = false)
public abstract class FlexiTurnoutRendererMixin {
    @WrapOperation(method = "renderFlexiBlock", at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void omiya$replaceBlock(SuperByteBuffer buffer, PoseStack pose, VertexConsumer consumer, Operation<Void> original,
        @Local(argsOnly = true) FlexiTrackBlockEntity be) {
        if (TurnoutClient.flexiHidden(be.getBlockPos())) buffer.reset(); else original.call(buffer, pose, consumer);
    }
}
