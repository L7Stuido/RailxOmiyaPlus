package com.omiyaplus.railx.board;

import com.omiyaplus.railx.placement.FineHeading;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jetbrains.annotations.Nullable;

public final class BoardBlock extends Block implements EntityBlock {
    public final BoardDesign.Kind kind;
    public final String fixture;
    public BoardBlock(Properties p,BoardDesign.Kind kind,String fixture){super(p);this.kind=kind;this.fixture=fixture;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new BoardEntity(pos,state);}
    @Override protected RenderShape getRenderShape(BlockState state){return fixture.isEmpty()?RenderShape.INVISIBLE:RenderShape.MODEL;}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext c){
        if(world.getBlockEntity(pos) instanceof BoardEntity board)return board.outline();
        return box(2,3,2,14,14,14);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,@Nullable LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BoardEntity b){
            // Facing the builder. Heading 0 has its front normal towards +Z.
            int heading=placer == null ? b.design().heading() : Math.round((180-placer.getYRot())/90f)*(BoardDesign.STEPS/4);
            var placement=b.placement();
            if (Fixture.stationSign(fixture)) {
                var name=SignalsReader.stationNameAt(server,pos);
                if (name.isPresent()) {
                    var panels=new java.util.HashMap<>(placement.panels());
                    for (String slot : Fixture.mesh(fixture).slots().keySet()) {
                        var art=panels.getOrDefault(slot,new Fixture.Art(java.util.Map.of(),""));
                        if (art.image().isEmpty() && !art.fields().containsKey(0))
                            panels.put(slot,Fixture.stationName(art,name.get()));
                    }
                    placement=new Fixture.Placement(placement.x(),placement.y(),placement.z(),placement.pitch(),placement.yaw(),placement.roll(),panels,placement.width16(),placement.height16(),placement.gateModel());
                }
            }
            b.applyDesignAndPlacement(b.design().rotate(heading),placement);
        }
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
        if(fixture.equals("service-gate") && stack.getItem() instanceof com.omiyaplus.railx.station.StationTool tool && tool.kind.railing())
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if(!AllItems.WRENCH.isIn(stack))return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if(player instanceof ServerPlayer p && BoardNetwork.editable(p,pos)!=null)BoardNetwork.open(p,pos);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(level.getBlockEntity(pos) instanceof BoardEntity facility){
            if(FixtureSeat.count(fixture)>0){
                if(!level.isClientSide && !FixtureSeat.sit(facility,player,hit.getLocation()))return InteractionResult.PASS;
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if(fixture.equals("speaker")){
                if(level instanceof ServerLevel server)facility.announce(server,facility.feed().notice());
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        if(level.getBlockEntity(pos) instanceof BoardEntity b && Fixture.gate(fixture)){
            if(!level.isClientSide)b.setOpen(!b.isOpen());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useWithoutItem(state,level,pos,player,hit);
    }
    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block from,BlockPos source,boolean moving){
        super.neighborChanged(state,level,pos,from,source,moving);
        if(!level.isClientSide && Fixture.gate(fixture) && level.getBlockEntity(pos) instanceof BoardEntity b)
            b.setOpen(level.hasNeighborSignal(pos));
    }
    @Override @Nullable public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState s,BlockEntityType<T> type){
        if(!level.isClientSide && (fixture.equals("gate")||fixture.equals("wide-gate")) && type==BoardContent.ENTITY.get())
            return (l,pos,state,entity)->{if((l.getGameTime()+pos.asLong())%5==0)((BoardEntity)entity).senseGate((ServerLevel)l);};
        if(level.isClientSide||kind==BoardDesign.Kind.GUIDE||type!=BoardContent.ENTITY.get())return null;
        return (l,pos,state,entity)->{if(l.getGameTime()%20==0)((BoardEntity)entity).refresh((ServerLevel)l);};
    }
}
