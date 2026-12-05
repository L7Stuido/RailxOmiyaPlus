package com.omiyaplus.railx.mixin.compat;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Pseudo
@Mixin(targets = "com.george_vi.electroenergetics.client.WireVisual", remap = false)
public abstract class ElectroEnergeticsWireVisualMixin {
    // In the unloaded branch a short wire may never have allocated either end cap.
    // Later frames still run the normal allocation path when both nodes become available.
    @WrapWithCondition(method = "recreateInstances",
        at = @At(value = "INVOKE", target = "Ldev/engine_room/flywheel/lib/instance/TransformedInstance;setVisible(Z)V"),
        slice = @Slice(to = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/engine_room/flywheel/api/visualization/VisualizationContext;renderOrigin()Lnet/minecraft/core/Vec3i;")),
        require = 2, allow = 2)
    private boolean omiya$hideExistingEndCap(TransformedInstance instance, boolean visible) {
        return instance != null;
    }
}
