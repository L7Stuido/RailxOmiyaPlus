package com.omiyaplus.railx.platform;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.network.PlatformsPayload;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID)
public final class PlatformServer {
    private static final Set<ServerLevel> dirty=Collections.newSetFromMap(new IdentityHashMap<>());
    public static void dirty(ServerLevel level){dirty.add(level);}
    public static void wrench(ServerLevel level,BlockPos pos,Player player){
        if(!player.mayBuild()||player.isSpectator()||!level.mayInteract(player,pos)||!player.canInteractWithBlock(pos,1))return;
        var state=level.getBlockState(pos);int style=1-state.getValue(PlatformBlock.STYLE);
        level.setBlock(pos,state.setValue(PlatformBlock.STYLE,style),3);
        var data=PlatformData.get(level);
        for(var curve:new ArrayList<>(data.curves()))if(curve.touches(pos)) {
            var tangent=level.getBlockEntity(pos) instanceof PlatformBlockEntity be?be.axis():net.minecraft.world.phys.Vec3.atLowerCornerOf(state.getValue(PlatformBlock.FACING).getNormal());
            data.put(curve.withStyle(style^(curve.tangent(curve.start().equals(pos)?0:1).dot(tangent)<0?1:0)));
            int curveStyle=style^(curve.tangent(curve.start().equals(pos)?0:1).dot(tangent)<0?1:0);
            for(BlockPos end:List.of(curve.start(),curve.end()))if(level.hasChunkAt(end)&&level.getBlockEntity(end) instanceof PlatformBlockEntity node) {
                int endStyle=curveStyle^(curve.tangent(curve.start().equals(end)?0:1).dot(node.axis())<0?1:0);
                level.setBlock(end,node.getBlockState().setValue(PlatformBlock.STYLE,endStyle),3);
                level.scheduleTick(end,PlatformContent.EDGE.get(),1);
            }
        }
        dirty(level);
    }
    public static void remove(ServerLevel level,BlockPos pos){
        var removed=PlatformData.get(level).removeAt(pos);
        // Native Bezier connections refund through Create; v21 curves retain their old receipt.
        for(var curve:removed)for(int remaining=curve.paidItems();remaining>0;remaining-=64)
            Block.popResource(level,pos,new ItemStack(PlatformContent.ITEM.get(),Math.min(64,remaining)));
        if(!removed.isEmpty())dirty(level);
    }
    public static void sync(ServerLevel level){var payload=new PlatformsPayload(level.dimension().location().toString(),PlatformData.get(level).snapshot());for(var player:level.players())PacketDistributor.sendToPlayer(player,payload);}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){for(var level:List.copyOf(dirty))sync(level);dirty.clear();}
    private static void welcome(Player player){if(player instanceof ServerPlayer p)PacketDistributor.sendToPlayer(p,new PlatformsPayload(p.level().dimension().location().toString(),PlatformData.get(p.serverLevel()).snapshot()));}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){welcome(e.getEntity());}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){welcome(e.getEntity());}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){welcome(e.getEntity());}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){dirty.clear();}
    @SubscribeEvent public static void chunk(ChunkEvent.Load event){
        if(!(event.getChunk() instanceof LevelChunk chunk)||!(event.getLevel() instanceof ServerLevel server))return;
        // v21 palettes have no block entities. Scan only sections whose palette contains a
        // platform; lazy BE creation preserves the existing block ID, facing and style.
        server.getServer().execute(()->{
            if(!server.hasChunkAt(chunk.getPos().getWorldPosition()))return;
            var sections=chunk.getSections();
            for(int section=0;section<sections.length;section++) {
                var palette=sections[section];if(!palette.maybeHas(s->s.getBlock() instanceof PlatformBlock))continue;
                int yBase=chunk.getSectionYFromSectionIndex(section)*16;
                for(int x=0;x<16;x++)for(int y=0;y<16;y++)for(int z=0;z<16;z++) {
                    if(!(palette.getBlockState(x,y,z).getBlock() instanceof PlatformBlock))continue;
                    BlockPos pos=new BlockPos(chunk.getPos().getMinBlockX()+x,yBase+y,chunk.getPos().getMinBlockZ()+z);
                    chunk.getBlockEntity(pos,LevelChunk.EntityCreationType.IMMEDIATE);
                }
            }
        });
    }
}
