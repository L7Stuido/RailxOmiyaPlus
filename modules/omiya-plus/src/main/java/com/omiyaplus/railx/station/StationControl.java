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

public final class StationControl extends Block {
    public static Consumer<BlockPos> editor=pos->{};
    public StationControl(Properties p){super(p);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){return box(3,0,3,13,1,13);}
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){return Shapes.empty();}
    public static boolean mayEdit(ServerPlayer p,BlockPos pos){return p.mayBuild()&&!p.isSpectator()&&p.canInteractWithBlock(pos,2)
        &&p.level().hasChunkAt(pos)&&p.level().mayInteract(p,pos)&&p.level().getBlockState(pos).getBlock() instanceof StationControl
        &&(AllItems.WRENCH.isIn(p.getMainHandItem())||AllItems.WRENCH.isIn(p.getOffhandItem()));}
    @Override protected ItemInteractionResult useItemOn(ItemStack item,BlockState state,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit){
        if(!AllItems.WRENCH.isIn(item))return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if(level.isClientSide)editor.accept(pos.immutable());
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving){
        if(!state.is(next.getBlock())&&level instanceof ServerLevel server){
            var data=PlatformData.get(server);data.stations.remove(pos);data.stationChanged(server);
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
