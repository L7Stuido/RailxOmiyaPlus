package com.omiyaplus.railx.mixin.turnout;

import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.List;

@Mixin(targets = "com.railwayteam.railways.content.switches.TrackSwitch", remap = false)
public interface SnrTrackSwitchAccessor {
	@Accessor("switchPoint") TrackNodeLocation omiya$getSwitchPoint();
	@Accessor("exits") List<TrackNodeLocation> omiya$getExits();
}
