package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.PlatformData;
import com.simibubi.create.AllItems;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import java.util.function.Consumer;
import com.omiyaplus.railx.platform.PlatformContent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus")
public final class StationControl extends Block {
    public static Consumer<BlockPos> editor=pos->{};
    public StationControl(Properties p){super(p);}
    private static final VoxelShape DEFAULT_OUTLINE=box(0,0,0,16,1,16);
    @Override protected VoxelShape getShape(BlockState s,BlockGetter blocks,BlockPos pos,CollisionContext ctx){
        if(!(blocks instanceof Level level))return DEFAULT_OUTLINE;
        var link=StationTool.index(level).firstLink(pos);if(link==null)return DEFAULT_OUTLINE;
        var point=link.pointAt(pos).subtract(pos.getX(),pos.getY(),pos.getZ());
        // Keep the outline selectable from inside this cell even for old, offset controllers.
        double x=Math.clamp(point.x,0,1),z=Math.clamp(point.z,0,1),y=Math.clamp(point.y,0,15d/16);
        return Shapes.box(Math.max(0,x-.5),y,Math.max(0,z-.5),Math.min(1,x+.5),y+1d/16,Math.min(1,z+.5));
    }
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){return Shapes.empty();}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
    static void ensure(ServerLevel level,BlockPos pos){
        var state=level.getBlockState(pos);
        if(state.isAir())level.setBlockAndUpdate(pos,PlatformContent.STATION_CONTROL.get().defaultBlockState());
    }
    static void retire(ServerLevel level,PlatformData data,BlockPos pos){
        if(!data.stations.links(pos).isEmpty())return;
        if(!level.hasChunkAt(pos)){data.retiredStationNodes.add(pos);data.setDirty();return;}
        if(level.getBlockState(pos).getBlock() instanceof StationControl)level.removeBlock(pos,false);
    }
    @SubscribeEvent public static void chunk(ChunkEvent.Load event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        var key=event.getChunk().getPos().toLong();var data=PlatformData.get(level);
        if(!data.stations.nodesIn(key).isEmpty()||!data.retiredStationNodes.isEmpty())
            data.pendingStationChunks.add(key);
    }
    @SubscribeEvent public static void restoreNodes(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        var data=PlatformData.get(level);
        // ChunkEvent.Load can run inside chunk promotion. World block updates must wait for a level tick.
        for(int budget=4;budget>0&&!data.pendingStationChunks.isEmpty();budget--){
            long chunk=data.pendingStationChunks.removeFirst();
            if(level.getChunkSource().getChunkNow(ChunkPos.getX(chunk),ChunkPos.getZ(chunk))==null)continue;
            for(var pos:data.stations.nodesIn(chunk))ensure(level,pos);
            for(var pos:List.copyOf(data.retiredStationNodes))if(ChunkPos.asLong(pos)==chunk){
                data.retiredStationNodes.remove(pos);retire(level,data,pos);data.setDirty();
            }
        }
    }
    @SubscribeEvent public static void occupiedEndpoint(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event){
        var level=event.getLevel();var pos=event.getPos();var item=event.getItemStack();
        if(level.getBlockState(pos).getBlock() instanceof StationControl||
                (!(item.getItem() instanceof StationTool)&&!AllItems.WRENCH.isIn(item))||!StationTool.index(level).hasNode(pos))return;
        // Old saves can have a far endpoint inside a player-built block.
        if(item.getItem() instanceof StationTool)event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
        else{
            if(level.isClientSide)editor.accept(pos.immutable());
            event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }
    public static boolean mayEdit(ServerPlayer p,BlockPos pos){return p.mayBuild()&&!p.isSpectator()&&p.canInteractWithBlock(pos,2)
        &&p.level().hasChunkAt(pos)&&p.level().mayInteract(p,pos)&&PlatformData.get(p.serverLevel()).stations.hasNode(pos)
        &&(AllItems.WRENCH.isIn(p.getMainHandItem())||AllItems.WRENCH.isIn(p.getOffhandItem()));}
    @Override protected ItemInteractionResult useItemOn(ItemStack item,BlockState state,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit){
        if(!AllItems.WRENCH.isIn(item))return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if(level.isClientSide)editor.accept(pos.immutable());
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving){
        if(!state.is(next.getBlock())&&level instanceof ServerLevel server){
            var data=PlatformData.get(server);var links=data.stations.links(pos);
            if(!links.isEmpty()){
                for(var link:links)data.stations.remove(link.control());
                for(var link:links)retire(server,data,link.nodeA().equals(pos)?link.nodeB():link.nodeA());
                data.stationChanged(server);
            }
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
