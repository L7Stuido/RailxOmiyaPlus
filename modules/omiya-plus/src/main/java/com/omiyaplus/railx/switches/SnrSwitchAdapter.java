package com.omiyaplus.railx.switches;

import com.omiyaplus.railx.mixin.turnout.SnrTrackSwitchAccessor;
import com.railwayteam.railways.content.switches.TrackSwitchBlockEntity;
import java.util.List;

/** Optional server adapter; this class has no client Minecraft dependencies. */
public final class SnrSwitchAdapter {
	private SnrSwitchAdapter() {}
	public static void tick(TrackSwitchBlockEntity be) {
		if (be.getLevel() == null || be.getLevel().isClientSide) return;
		var point = be.getSwitch();
		if (point == null) {
			TurnoutServer.observeSnr(be.getLevel(), be.getBlockPos(), null, List.of(), -1, false);
			return;
		}
		var access = (SnrTrackSwitchAccessor) point;
		var exits = access.omiya$getExits();
		int selected = -1;
		for (int i = 0; i < exits.size(); i++) if (point.getTargetState(exits.get(i)) == point.getSwitchState()) selected = i;
		TurnoutServer.observeSnr(be.getLevel(), be.getBlockPos(), access.omiya$getSwitchPoint(), exits, selected, be.isAutomatic());
	}
}
