package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TrackEdge.class)
public abstract class TrackEdgeSlipMixin {
    @Shadow public TrackNode node1;
    @Shadow BezierConnection turn;
    @Inject(method={"getTurn","getLength","getPosition","getNormal","incrementT","getIntersection"},at=@At("HEAD"))
    private void omiya$attach(CallbackInfoReturnable<?> ci){if(turn!=null)SlipRegistry.attach(turn,node1.getLocation().getDimension().location().toString(),!net.neoforged.fml.util.thread.EffectiveSide.get().isServer());}
}
