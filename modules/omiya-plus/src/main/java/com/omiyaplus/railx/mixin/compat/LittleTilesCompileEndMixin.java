package com.omiyaplus.railx.mixin.compat;

import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "team.creative.littletiles.client.render.cache.pipeline.LittleRenderPipelineType", remap = false)
public abstract class LittleTilesCompileEndMixin {
    // The section can leave the render view between scheduling a rebuild and looking it up.
    // Only the optional transition upload needs that section. Compilation can finish normally.
    @Inject(method = "beforeCompileEnds", at = @At("HEAD"), cancellable = true)
    private static void omiya$skipMissingSection(@Coerce Object section, Function<?, ?> uploader,
                                                 Function<?, ?> buffers, CallbackInfo ci) {
        if (section == null) ci.cancel();
    }
}
