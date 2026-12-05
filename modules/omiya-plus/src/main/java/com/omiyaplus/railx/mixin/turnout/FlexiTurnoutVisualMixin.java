package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackVisual;
import com.omiyaplus.railx.mixin.FlexiTrackVisualAccessor;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(targets = "com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackVisual$BlockVisual", remap = false)
public abstract class FlexiTurnoutVisualMixin {
    @Shadow @Final private List<TransformedInstance> blocks;
    @Inject(method = "<init>", at = @At("RETURN"))
    private void omiya$register(FlexiTrackVisual owner, CallbackInfo ci) {
        TurnoutClient.registerFlexi(this, ((FlexiTrackVisualAccessor) (Object) owner).railxOmiyaPlus$getBlockEntity().getBlockPos(), blocks);
    }
    @Inject(method = "delete", at = @At("HEAD"))
    private void omiya$forget(CallbackInfo ci) { TurnoutClient.forgetFlexi(this); }
}
