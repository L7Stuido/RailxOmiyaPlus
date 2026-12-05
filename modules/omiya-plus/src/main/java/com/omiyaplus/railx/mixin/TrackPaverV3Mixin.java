package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.advancedRoller.TrackPaverV3;
import com.omiyaplus.railx.roller.CantedTrackPaver;
import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the canted-track paver when the installed RailX jar is not rebuilt. */
@Mixin(TrackPaverV3.class)
public abstract class TrackPaverV3Mixin {
	@Inject(method = "pave", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$useCantedSurface(
		PaveTask task,
		TrackGraph graph,
		TrackEdge edge,
		double from,
		double to,
		CallbackInfo ci
	) {
		CantedTrackPaver.pave(task, graph, edge, from, to);
		ci.cancel();
	}
}
