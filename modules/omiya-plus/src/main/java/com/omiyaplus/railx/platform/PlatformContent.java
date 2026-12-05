package com.omiyaplus.railx.platform;

import com.omiyaplus.railx.RailxOmiyaPlus;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackMaterial;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.omiyaplus.railx.platform.door.PlatformDoorItem;

public final class PlatformContent {
    public static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(RailxOmiyaPlus.MOD_ID);
    public static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(RailxOmiyaPlus.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,RailxOmiyaPlus.MOD_ID);
    public static final TrackMaterial.TrackType TYPE=new TrackMaterial.TrackType(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"platform"),(properties,material)->new PlatformBlock(properties));
    public static final TrackMaterial MATERIAL=TrackMaterialFactory.make(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"platform"))
        .lang("Platform Edge").block(()->()->PlatformContent.EDGE.get()).trackType(TYPE).noRecipeGen()
        .particle(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"block/platform1")).defaultModels().build();
    public static final DeferredBlock<PlatformBlock> EDGE=BLOCKS.register("platform_edge",()->new PlatformBlock(
        BlockBehaviour.Properties.of().strength(2).noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<PlatformLodBlock> LOD=BLOCKS.register("platform_lod",()->new PlatformLodBlock(BlockBehaviour.Properties.of().strength(-1)));
    public static final DeferredItem<PlatformItem> ITEM=ITEMS.register("platform_edge",()->new PlatformItem(EDGE.get(),new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<PlatformBlockEntity>> BLOCK_ENTITY=ENTITIES.register("platform_edge",()->BlockEntityType.Builder.of(PlatformBlockEntity::new,EDGE.get()).build(null));
    public static final DeferredItem<PlatformDoorItem> SCREEN_DOOR_ITEM=ITEMS.register("platform_screen_door",()->new PlatformDoorItem(new Item.Properties().stacksTo(1)));
    public static void register(IEventBus bus){
        FlexiTrackMaterial.INSTANCE.addMaterial(EDGE,EDGE);
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);bus.addListener(PlatformContent::creative);
    }
    private static void creative(BuildCreativeModeTabContentsEvent event){if(event.getTabKey()==CreativeModeTabs.BUILDING_BLOCKS){event.accept(ITEM);event.accept(SCREEN_DOOR_ITEM);}}
}
