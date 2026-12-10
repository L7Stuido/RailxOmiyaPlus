package com.omiyaplus.railx.board;

import com.omiyaplus.railx.platform.PlatformContent;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.*;

public final class BoardContent {
    public record Entry(DeferredBlock<BoardBlock> block, DeferredItem<BlockItem> item){}
    private static Entry entry(String id,BoardDesign.Kind kind){
        return entry(id,kind,"");
    }
    private static Entry entry(String id,BoardDesign.Kind kind,String fixture){
        var block=PlatformContent.BLOCKS.register(id,()->new BoardBlock(BlockBehaviour.Properties.of().strength(1.5f).noOcclusion().noCollission().dynamicShape(),kind,fixture));
        var item=PlatformContent.ITEMS.register(id,()->new BlockItem(block.get(),new Item.Properties()));
        return new Entry(block,item);
    }
    public static final Entry GUIDE=entry("station_guide_sign",BoardDesign.Kind.GUIDE);
    public static final Entry PLATFORM=entry("platform_departure_board",BoardDesign.Kind.PLATFORM,"departure");
    public static final Entry CONCOURSE=entry("concourse_departure_board",BoardDesign.Kind.CONCOURSE,"concourse");
    public static final java.util.List<Entry> FIXTURES=Fixture.NEW.stream()
            .map(key->entry("jr_"+key.replace('-','_'),key.equals("speaker")?BoardDesign.Kind.PLATFORM:BoardDesign.Kind.GUIDE,key)).toList();
    private static net.minecraft.world.level.block.Block[] blocks(){
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(GUIDE,PLATFORM,CONCOURSE),FIXTURES.stream())
            .map(e->e.block().get()).toArray(net.minecraft.world.level.block.Block[]::new);
    }
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<BoardEntity>> ENTITY=PlatformContent.ENTITIES.register("passenger_board",
        ()->BlockEntityType.Builder.of(BoardEntity::new,blocks()).build(null));
    private static final DeferredRegister<net.minecraft.world.entity.EntityType<?>> RIDERS=DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,"railxomiyaplus");
    public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<FixtureSeat>> SEAT=RIDERS.register("fixture_seat",()->
        net.minecraft.world.entity.EntityType.Builder.<FixtureSeat>of(FixtureSeat::new,net.minecraft.world.entity.MobCategory.MISC)
            .sized(.01f,.01f).clientTrackingRange(6).build("railxomiyaplus:fixture_seat"));
    public static void init(net.neoforged.bus.api.IEventBus bus){RIDERS.register(bus);}
}
