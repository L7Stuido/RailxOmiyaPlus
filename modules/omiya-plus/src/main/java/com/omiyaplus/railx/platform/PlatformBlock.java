package com.omiyaplus.railx.platform;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/** Genuine RailX node with a separate platform renderer. */
public final class PlatformBlock extends FlexiTrackBlock {
    // Keep v21 palette keys; old nodes retain facing and style when a BE is created.
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty STYLE=IntegerProperty.create("style",0,1);
    public PlatformBlock(Properties properties) {
        super(properties,PlatformContent.MATERIAL);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.SOUTH).setValue(STYLE,0));
    }
    @Override public void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder);builder.add(FACING,STYLE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FACING,context.getHorizontalDirection());
    }
    @Override public PlatformBlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new PlatformBlockEntity(pos,state); }
    @Override public BlockEntityType<? extends FlexiTrackBlockEntity> getBlockEntityType() { return PlatformContent.BLOCK_ENTITY.get(); }
    @Override public java.util.List<Vec3> getTrackAxes(BlockGetter level,BlockPos pos,BlockState state) {
        return super.getTrackAxes(level,pos,state).stream().map(Vec3::normalize).toList();
    }
    @Override public Vec3 getCurveStart(BlockGetter level,BlockPos pos,BlockState state,Vec3 axis) {
        // Create's diagonal axes have length sqrt(2). Our node model is always one
        // metre long; its seam must remain half a metre from the centre at every heading.
        return getTrackBase(level,pos,state).add(axis.normalize().scale(.5));
    }
    @Override public ItemStack getCloneItemStack(BlockState state,HitResult target,LevelReader level,BlockPos pos,Player player) {
        return new ItemStack(PlatformContent.ITEM.get());
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return level.getBlockEntity(pos) instanceof PlatformBlockEntity be?be.deckShape():Shapes.box(-.5,PlatformGeometry.BOTTOM,0,1.5,PlatformGeometry.TOP,1);
    }
    @Override public VoxelShape getInteractionShape(BlockState state,BlockGetter level,BlockPos pos) {
        return getShape(state,level,pos,CollisionContext.empty());
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return getShape(state,level,pos,context);
    }
    @Override public ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override public InteractionResult onWrenched(BlockState state,UseOnContext context) {
        // RailX scroll behaviours own the angle and offset controls.
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult onSneakWrenched(BlockState state,UseOnContext context) {
        if(context.getPlayer()!=null&&context.getLevel() instanceof ServerLevel server)
            PlatformServer.wrench(server,context.getClickedPos(),context.getPlayer());
        return InteractionResult.SUCCESS;
    }
    @Override public void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean piston) {
        super.onRemove(state,level,pos,next,piston);
        if(!state.is(next.getBlock())&&level instanceof ServerLevel server)PlatformServer.remove(server,pos);
        if(!state.is(next.getBlock()))com.omiyaplus.railx.lod.PlatformLod.remove(level,pos);
    }
    @Override public void neighborChanged(BlockState state,Level level,BlockPos pos,Block block,BlockPos from,boolean moving) {
        super.neighborChanged(state,level,pos,block,from,moving);
        if(level instanceof ServerLevel server)com.omiyaplus.railx.platform.door.DoorServer.signal(server);
    }
}
