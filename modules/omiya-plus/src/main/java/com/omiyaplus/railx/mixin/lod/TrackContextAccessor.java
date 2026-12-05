package com.omiyaplus.railx.mixin.lod;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.visual.AbstractVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=AbstractVisual.class,remap=false)
public interface TrackContextAccessor {
    @Accessor("visualizationContext") VisualizationContext omiya$trackContext();
}
