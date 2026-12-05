package com.omiyaplus.railx.mixin.lod;
import com.lhwdev.minecraft.railx.common.rendering.CommonTrackVisual;
import dev.engine_room.flywheel.api.instance.InstancerProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=CommonTrackVisual.class,remap=false)
public interface CommonTrackProviderAccessor {
    @Accessor("instancerProvider") InstancerProvider omiya$trackProvider();
}
