package com.omiyaplus.railx.mixin.turnout;

import com.mojang.blaze3d.vertex.PoseStack;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.railwayteam.railways.content.switches.TrackSwitchBlockEntity;
import com.railwayteam.railways.content.switches.TrackSwitchRenderer;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackSwitchRenderer.class, remap = false)
public abstract class SnrSwitchIndicatorMixin {
    @Inject(method = "renderTrackOverlay", at = @At("HEAD"), cancellable = true)
    private void omiya$hideDirectionPlate(TrackSwitchBlockEntity block, PoseStack pose, MultiBufferSource buffers,
                                          int light, int overlay, TrackTargetingBehaviour<?> target, CallbackInfo ci) {
        if (block.getLevel() == Minecraft.getInstance().level && TurnoutConfig.ENABLED.get()) ci.cancel();
    }
}
