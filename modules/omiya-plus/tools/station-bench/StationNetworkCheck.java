package com.omiyaplus.railx.research;

import com.omiyaplus.railx.station.*;
import com.omiyaplus.railx.platform.*;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid="omiyatrackchecks")
public final class StationNetworkCheck {
    static final BlockPos ROOT=new BlockPos(0,114,0);
    @SubscribeEvent public static void join(PlayerEvent.PlayerLoggedInEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!Boolean.getBoolean("omiya.stationNetwork"))return;
        var l=p.serverLevel();var data=PlatformData.get(l);
        if(data.stations.get(ROOT)==null){
            l.setBlockAndUpdate(ROOT.below(),Blocks.STONE.defaultBlockState());l.setBlockAndUpdate(ROOT,PlatformContent.STATION_CONTROL.get().defaultBlockState());
            Vec3 a=Vec3.atBottomCenterOf(ROOT),b=a.add(2,4,9);
            data.stations.put(StationSpan.place(StationSpan.Kind.ESCALATOR,ROOT,a,b,b.subtract(a),b.subtract(a)));data.stationChanged(l);
        }
        p.setGameMode(GameType.CREATIVE);p.setItemInHand(InteractionHand.MAIN_HAND,AllItems.WRENCH.asStack());
        p.teleportTo(l,.5,115,-2,0,38);p.getAbilities().flying=true;p.onUpdateAbilities();
        PlatformServer.sync(l);System.out.println("STATION_NETWORK_JOIN "+data.stations.get(ROOT).model());
    }
}
