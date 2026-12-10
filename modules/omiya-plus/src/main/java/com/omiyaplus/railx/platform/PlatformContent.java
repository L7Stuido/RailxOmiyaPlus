package com.omiyaplus.railx.platform;

import com.omiyaplus.railx.RailxOmiyaPlus;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.minecraft.network.chat.Component;
import com.omiyaplus.railx.board.BoardContent;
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
    public static final DeferredBlock<com.omiyaplus.railx.station.CanopyLightBlock> CANOPY_LIGHT=BLOCKS.register("canopy_light",
        ()->new com.omiyaplus.railx.station.CanopyLightBlock(BlockBehaviour.Properties.of().noCollission().noOcclusion().replaceable().noLootTable().lightLevel(state->15).pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<com.omiyaplus.railx.station.CanopyRoofBlock> CANOPY_ROOF=BLOCKS.register("canopy_roof",
        ()->new com.omiyaplus.railx.station.CanopyRoofBlock(BlockBehaviour.Properties.of().noCollission().forceSolidOn().noOcclusion()
            .replaceable().noLootTable().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<com.omiyaplus.railx.station.StationControl> STATION_CONTROL=BLOCKS.register("station_control",()->new com.omiyaplus.railx.station.StationControl(BlockBehaviour.Properties.of().strength(1).dynamicShape().noOcclusion().pushReaction(PushReaction.BLOCK)));
    private static DeferredItem<com.omiyaplus.railx.station.StationTool> tool(com.omiyaplus.railx.station.StationSpan.Kind kind){
        return ITEMS.register("station_"+kind.name().toLowerCase(java.util.Locale.ROOT),()->new com.omiyaplus.railx.station.StationTool(kind));
    }
    public static final DeferredItem<com.omiyaplus.railx.station.StationTool> CANOPY=tool(com.omiyaplus.railx.station.StationSpan.Kind.CANOPY), STAIRS=tool(com.omiyaplus.railx.station.StationSpan.Kind.STAIRS), ESCALATOR=tool(com.omiyaplus.railx.station.StationSpan.Kind.ESCALATOR);
    public static final DeferredItem<com.omiyaplus.railx.station.StationTool> TUBE_RAIL = tool(com.omiyaplus.railx.station.StationSpan.Kind.TUBE_RAIL);
    public static final DeferredItem<com.omiyaplus.railx.station.StationTool> PICKET_RAIL = tool(com.omiyaplus.railx.station.StationSpan.Kind.PICKET_RAIL);
    private static final DeferredItem<Item> TAB_ICON = ITEMS.registerSimpleItem("station_equipment_icon");
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RailxOmiyaPlus.MOD_ID);
    static {
        TABS.register("station_equipment", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.railxomiyaplus.station_equipment"))
            .icon(() -> TAB_ICON.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(ITEM);
                output.accept(SCREEN_DOOR_ITEM);
                output.accept(CANOPY);
                output.accept(STAIRS);
                output.accept(ESCALATOR);
                output.accept(TUBE_RAIL);
                output.accept(PICKET_RAIL);
                output.accept(BoardContent.GUIDE.item());
                output.accept(BoardContent.PLATFORM.item());
                output.accept(BoardContent.CONCOURSE.item());
                BoardContent.FIXTURES.forEach(entry->output.accept(entry.item()));
            }).build());
    }

    public static void register(IEventBus bus){
        BoardContent.init(bus);
        FlexiTrackMaterial.INSTANCE.addMaterial(EDGE,EDGE);
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);TABS.register(bus);
    }
}
