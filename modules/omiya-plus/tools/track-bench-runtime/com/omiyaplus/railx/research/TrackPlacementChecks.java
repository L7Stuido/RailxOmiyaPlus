package com.omiyaplus.railx.research;

import com.lhwdev.minecraft.railx.RailXConfig;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.placement.FinePlacement;
import com.omiyaplus.railx.platform.PlatformContent;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import static com.omiyaplus.railx.research.TrackUpgradeChecks.check;

public final class TrackPlacementChecks {
    static void run(ServerLevel level) {
        var player = FakePlayerFactory.getMinecraft(level);
        var config = RailXConfig.Server.Value;
        var plan = config.getBuildTrak();
        var length = config.getFlexiTrak().getPlacementLength();
        boolean enabled = plan.getEnabled().get();
        int oldLength = length.getAsInt(), oldLong = plan.getMaxPlacementLength().getAsInt();
        var start = new BlockPos(704, 205, 0);
        try {
            player.setGameMode(GameType.CREATIVE);
            length.set(128);
            plan.getMaxPlacementLength().set(1024);
            plan.getEnabled().set(true);
            check(preview(level,player,start,1024,false,64).getValid(),"1024-block ordinary preview");
            check(!preview(level,player,start,1025,false,64).getValid(),"1025-block ordinary rejection");
            plan.getEnabled().set(false);
            check(preview(level,player,start,128,false,64).getValid(),"128-block ordinary preview");
            check(!preview(level,player,start,129,false,64).getValid(),"129-block ordinary rejection");
            length.set(64);
            check(preview(level,player,start.east(4),256,true,64).getValid(),"256-block platform with 64-block track limit");
            check(!preview(level,player,start.east(4),257,true,64).getValid(),"257-block platform rejection");
            var survival = start.east(8);
            var info = (FlexiPlacementInfo) preview(level,player,survival,24,false,64);
            int required = info.getRequiredTracks();
            check(required>1 && required<=64,"quoted survival cost");
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            check(!preview(level,player,survival,24,false,required-1).getValid(),"one item short");
            check(player.getMainHandItem().getCount()==required-1,"rejected preview preserves items");
            info=(FlexiPlacementInfo)preview(level,player,survival,24,false,required);
            check(info.getValid() && info.getRequiredTracks()==required,"exact inventory preview");
            check(FlexiTrackPlacement.INSTANCE.connect(info,level,player).getValid(),"survival commit");
            check(player.getMainHandItem().isEmpty(),"exact inventory debit");
            check(((TrackBlockEntity)level.getBlockEntity(survival)).getConnections().containsKey(survival.south(24)),"survival graph connection");
            System.out.println("TRACK_PLACEMENT_PASS: ordinary 128/129 and 1024/1025, platform 256/257, survival cost="+required);
        } finally {
            length.set(oldLength);
            plan.getEnabled().set(enabled);
            plan.getMaxPlacementLength().set(oldLong);
        }
    }

    private static FlexiPlaceResult preview(ServerLevel level, ServerPlayer player, BlockPos from,
                                           int distance, boolean platform, int count) {
        var to=from.south(distance);
        var track=platform ? PlatformContent.EDGE.get() : FlexiTrackMaterial.INSTANCE.toFlexible(AllBlocks.TRACK.get());
        var state=track.defaultBlockState();
        for(var pos:java.util.List.of(from,to)) {
            level.getChunkAt(pos);
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos,state);
            var be=(FlexiTrackBlockEntity)level.getBlockEntity(pos);
            be.updateState(new FlexiState(new FlexiShape.Single(FinePlacement.direction(64)),null));
        }
        player.setPos(to.getX()+3,to.getY()+1,to.getZ());
        player.setYRot(0);
        player.setXRot(0);
        var item=new ItemStack(platform ? PlatformContent.ITEM.get() : AllBlocks.TRACK.asItem(),count);
        player.setItemInHand(InteractionHand.MAIN_HAND,item);
        TrackBlockItem.select(level,from,new Vec3(0,0,-1),item);
        item.set(com.lhwdev.minecraft.railx.registry.AllDataComponents.INSTANCE.getFlexiblePlacement(),true);
        return FlexiTrackPlacement.INSTANCE.resolveConnection(level,player,to,state,item,new FlexiTrackPlacement.Parameter(true,true,false),null);
    }
}
