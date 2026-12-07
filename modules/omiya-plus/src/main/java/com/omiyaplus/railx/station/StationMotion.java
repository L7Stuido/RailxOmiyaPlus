package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid="railxomiyaplus")
public final class StationMotion {
    @SubscribeEvent public static void tick(PlayerTickEvent.Post event){
        carry(event.getEntity());
    }
    public static void carry(Player p){
        if(p.isSpectator()||p.getAbilities().flying||p.isPassenger())return;
        if(p.level().isClientSide&&!p.isLocalPlayer())return;
        var stations=p.level() instanceof ServerLevel l?PlatformData.get(l).stations:PlatformClientState.stations;
        for(var s:stations.near(p.blockPosition())){
            if(s.kind()!=StationSpan.Kind.ESCALATOR||!p.level().hasChunkAt(s.control())||p.level().hasNeighborSignal(s.control()))continue;
            Vec3 axis=s.along(),delta=p.position().subtract(s.a());double distance=delta.dot(axis);
            double side=delta.x*axis.z-delta.z*axis.x;
            if(distance < -s.landing() || distance > s.run()+s.landing() || Math.abs(side)>s.halfWidth())continue;
            double grade=(s.b().y-s.a().y)/s.run();
            // A player stands on the highest tread under their footprint, including the front corners.
            double footprint=p.getBbWidth()*.5*(Math.abs(axis.x)+Math.abs(axis.z));
            double pitch=s.run()/(s.modules()*8);
            double height=Math.clamp(Math.ceil((distance+footprint+.125)/pitch)*pitch,0,s.run())*grade+s.crossRise(side);
            if(delta.y<Math.clamp(distance-footprint,0,s.run())*grade+s.crossRise(side)-.12 || delta.y>height+.15)continue;
            if(p.getDeltaMovement().y>.12)continue;
            // Local client predicts the same displacement that the server validates.
            double step=(s.reverse()?-.05:.05)/Math.sqrt(1+grade*grade);
            // Keep the horizontal move grounded so vanilla can step up from a stationary start.
            p.move(MoverType.SELF,axis.scale(step));return;
        }
    }
}
