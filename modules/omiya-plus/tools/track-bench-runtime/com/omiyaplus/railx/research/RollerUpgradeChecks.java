package com.omiyaplus.railx.research;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity;
import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerMovementBehavior;
import com.lhwdev.minecraft.railx.advancedRoller.CopycatItemStack;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.gantry.GantryContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.neoforged.neoforge.items.ItemStackHandler;

import static com.omiyaplus.railx.research.TrackUpgradeChecks.check;

final class RollerUpgradeChecks {
    static void run(ServerLevel level, BlockPos roller) throws Exception {
        var behavior=new AdvancedRollerMovementBehavior();
        var fill=behavior.getClass().getDeclaredMethod("tryFill0",MovementContext.class,BlockPos.class,BlockState.class,int.class);
        fill.setAccessible(true);
        for (String name : java.util.List.of("copycats:copycat_layer", "copycats:copycat_board")) {
        var materialBlock=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name));
        check(materialBlock!=Blocks.AIR,name+" registered");
        for(boolean nativeFilter:new boolean[]{false,true}) {
            var pos=roller.east(nativeFilter?2:1);
            level.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            var filter=new ItemStack(materialBlock);
            var expected=nativeFilter?Blocks.IRON_BLOCK:Blocks.GOLD_BLOCK;
            if(nativeFilter) {
                var parsed=CopycatItemStack.Companion.parse(level,filter);
                var materials=new java.util.ArrayList<>(parsed.getMaterials());
                int index=0;
                if(materialBlock instanceof com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock multi)
                    index=new java.util.ArrayList<>(((CopycatItemStack.MultipartMaterial)parsed).getStorage().getAllProperties()).indexOf(multi.defaultProperty());
                materials.set(index,new CopycatItemStack.Material(expected.defaultBlockState(),new ItemStack(expected),true));
                parsed.setMaterials(materials);
                parsed.writeTo(level,filter);
            }
            var tag=level.getBlockEntity(roller).saveWithoutMetadata(level.registryAccess());
            tag.put("Filter",filter.save(level.registryAccess()));
            var contraption=new GantryContraption();
            contraption.getStorage().initialize();
            var inventory=new ItemStackHandler(2);
            inventory.setStackInSlot(0,new ItemStack(materialBlock));
            inventory.setStackInSlot(1,new ItemStack(expected));
            contraption.getStorage().attachExternal(inventory);
            var context=new MovementContext(level,new StructureBlockInfo(BlockPos.ZERO,level.getBlockState(roller),tag),contraption);
            check(fill.invoke(behavior,context,pos,materialBlock.defaultBlockState(),2).toString().equals("SUCCESS"),"roller places layer");
            var placed=(ICopycatBlockEntity)level.getBlockEntity(pos);
            check(placed.getMaterial().is(expected) && inventory.getStackInSlot(0).isEmpty(),"roller material and layer debit "+nativeFilter);
            check(inventory.getStackInSlot(1).getCount()==(nativeFilter?0:1),"native/legacy material cost "+nativeFilter);
        }
        }
        System.out.println("TRACK_ROLLER_PASS: layer and multipart board, old gold fallback, new iron filter precedence and inventory cost");
    }
}
