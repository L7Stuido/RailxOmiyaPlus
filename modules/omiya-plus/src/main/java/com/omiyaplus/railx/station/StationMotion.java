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
            if(distance<0||distance>s.run()||Math.abs(delta.x*axis.z-delta.z*axis.x)>s.halfWidth())continue;
            double grade=(s.b().y-s.a().y)/s.run(),height=grade*distance;
            if(delta.y<height-.08||delta.y>height+(s.b().y-s.a().y)/(8*s.modules())+.12)continue;
            // Local client predicts the same displacement that the server validates.
            double step=(s.reverse()?-.05:.05)/Math.sqrt(1+grade*grade);
            p.move(MoverType.SELF,axis.scale(step).add(0,step*grade,0));return;
        }
    }
}
