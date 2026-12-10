package com.omiyaplus.railx.board;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class GateArray {
    static void apply(ServerPlayer player,BoardEntity source,BoardDesign design,Fixture.Placement placement,int count,int spacing){
        if(count==1){source.applyDesignAndPlacement(design,placement);return;}
        if(!Fixture.gate(source.fixture())||count<2||count>16||spacing<16||spacing>128)
            throw new IllegalArgumentException("每排可设 2 至 16 台，中心间距 1 至 8 格");
        var level=player.serverLevel();
        var matrix=Fixture.transform(source.fixture(),design,placement);
        var step=new Vec3(matrix.transformDirection(new Vector3f(1,0,0))).normalize().scale(spacing/16d);
        var origin=Vec3.atLowerCornerOf(source.getBlockPos()).add(new Vec3(matrix.transformPosition(new Vector3f())));
        var copies=new LinkedHashMap<BlockPos,Fixture.Placement>();
        for(int i=1;i<count;i++){
            var point=origin.add(step.scale(i));var pos=BlockPos.containing(point.add(0,1e-6,0));
            if(!level.hasChunkAt(pos)||level.isOutsideBuildHeight(pos)||!level.getWorldBorder().isWithinBounds(pos)||!level.mayInteract(player,pos)
                || !level.isEmptyBlock(pos)||copies.containsKey(pos))
                throw new IllegalArgumentException("第 "+(i+1)+" 台的位置不可放置");
            var offset=point.subtract(Vec3.atBottomCenterOf(pos)).scale(16);
            copies.put(pos,placement.at((int)Math.round(offset.x),(int)Math.round(offset.y),(int)Math.round(offset.z)));
        }
        var item=source.getBlockState().getBlock().asItem();var inventory=player.getInventory();
        if(!player.isCreative()&&inventory.countItem(item)<copies.size())throw new IllegalArgumentException("同类闸机物品不足");
        var created=new ArrayList<BlockPos>();
        try{
            for(var copy:copies.entrySet()){
                var pos=copy.getKey();
                if(!level.setBlockAndUpdate(pos,source.getBlockState()))throw new IllegalArgumentException("排列位置已变更");
                created.add(pos);
                if(!(level.getBlockEntity(pos) instanceof BoardEntity gate))throw new IllegalArgumentException("无法建立闸机");
                gate.applyDesignAndPlacement(design,copy.getValue());
            }
            source.applyDesignAndPlacement(design,placement);
        }catch(RuntimeException error){
            for(var pos:created)level.removeBlock(pos,false);
            throw error;
        }
        if(!player.isCreative())inventory.clearOrCountMatchingItems(s->s.is(item),copies.size(),player.inventoryMenu.getCraftSlots());
    }
    private GateArray(){}
}
