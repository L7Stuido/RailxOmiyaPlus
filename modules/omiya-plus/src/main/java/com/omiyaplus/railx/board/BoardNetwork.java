package com.omiyaplus.railx.board;

import com.omiyaplus.railx.platform.door.DoorAssets;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.nio.file.*;
import java.io.*;
import java.util.function.Consumer;

public final class BoardNetwork {
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String name){
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("railxomiyaplus",name));
    }
    public record Edit(BlockPos pos,int revision,String design) implements CustomPacketPayload{
        static final Type<Edit> ID=id("edit_board");public Type<Edit> type(){return ID;}
    }
    public record Adjust(BlockPos pos,int revision,String placement,String design,int count,int spacing) implements CustomPacketPayload{
        public Adjust(BlockPos pos,int revision,String placement,String design){this(pos,revision,placement,design,1,24);}
        static final Type<Adjust> ID=id("adjust_fixture");public Type<Adjust> type(){return ID;}
    }
    public record UseFixture(BlockPos pos,net.minecraft.world.InteractionHand hand) implements CustomPacketPayload{
        static final Type<UseFixture> ID=id("use_fixture");public Type<UseFixture> type(){return ID;}
    }
    public record Open(BlockPos pos,String catalog) implements CustomPacketPayload{
        static final Type<Open> ID=id("open_board");public Type<Open> type(){return ID;}
    }
    public record Icon(BlockPos pos,String hash,byte[] bytes) implements CustomPacketPayload{
        static final Type<Icon> ID=id("board_icon");public Type<Icon> type(){return ID;}
    }
    public static Consumer<Open> clientOpen=p->{};
    public static Consumer<Icon> clientIcon=p->{};
    public static final int MAX_ICON=24576;
    public static BoardEntity editable(ServerPlayer p,BlockPos pos){
        if(!p.mayBuild()||p.isSpectator()||!p.level().hasChunkAt(pos)||!p.level().mayInteract(p,pos))return null;
        if(!AllItems.WRENCH.isIn(p.getMainHandItem())&&!AllItems.WRENCH.isIn(p.getOffhandItem()))return null;
        if(!p.canInteractWithBlock(pos,2)){
            var hit=FixturePicking.targeted(p);
            if(hit==null || !hit.getBlockPos().equals(pos))return null;
        }
        return p.level().getBlockEntity(pos) instanceof BoardEntity b?b:null;
    }
    public static void open(ServerPlayer p,BlockPos pos){
        var b=editable(p,pos);if(b==null)return;
        var catalog=b.kind()==BoardDesign.Kind.GUIDE && !StationSignData.supports(b.fixture())?java.util.List.<SignalsReader.Choice>of():SignalsReader.catalog(p.serverLevel());
        var packet=new com.google.gson.JsonObject();
        int size=32;
        if(StationSignData.supports(b.fixture())){
            var opt=SignalsReader.fixedOptions(p.serverLevel(),pos,b.placement(),b.design(),true);
            var info=opt==null?SignalsReader.signAt(p.serverLevel(),pos,b.placement(),b.design()):opt.automatic();
            packet.add("sign",BoardDesign.JSON.toJsonTree(info));
            if(opt!=null){
                var faces=new com.google.gson.JsonArray();
                for(var face:opt.choices()){
                    var json=BoardDesign.JSON.toJsonTree(face);
                    size+=json.toString().length()+1;
                    if(size>150000){packet.addProperty("moreFaces",true);break;}
                    faces.add(json);
                }
                packet.add("faces",faces);
            }else catalog.stream().filter(s->s.id().equals(info.stationId())).findFirst().ifPresent(s->packet.add("zone",BoardDesign.JSON.toJsonTree(s)));
        }
        size=packet.toString().length()+32;
        var list=new com.google.gson.JsonArray();
        if(b.kind()!=BoardDesign.Kind.GUIDE)for(var station:catalog){
            var json=BoardDesign.JSON.toJsonTree(station);size+=json.toString().length()+1;
            if(size>199000)break;list.add(json);
        }
        packet.add("catalog",list);
        PacketDistributor.sendToPlayer(p,new Open(pos,packet.toString()));
    }
    public static void register(RegisterPayloadHandlersEvent e){
        var r=e.registrar("railxomiyaplus").versioned("board-5");
        r.playToServer(UseFixture.ID,StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeEnum(p.hand);},
            b->new UseFixture(b.readBlockPos(),b.readEnum(net.minecraft.world.InteractionHand.class))),(msg,ctx)->ctx.enqueueWork(()->{
                var p=(ServerPlayer)ctx.player();var level=p.serverLevel();var stack=p.getItemInHand(msg.hand);
                if(p.isSpectator()||p.isSecondaryUseActive()&&!stack.isEmpty()||!stack.isEmpty()&&!AllItems.WRENCH.isIn(stack))return;
                if(!level.hasChunkAt(msg.pos)||!level.getWorldBorder().isWithinBounds(msg.pos)||!level.mayInteract(p,msg.pos))return;
                var hit=FixturePicking.targeted(p);
                if(hit==null || !msg.pos.equals(hit.getBlockPos())||!(level.getBlockEntity(msg.pos) instanceof BoardEntity))return;
                p.gameMode.useItemOn(p,level,stack,msg.hand,hit);
            }));
        r.playToServer(Edit.ID,StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeInt(p.revision);b.writeUtf(p.design,16384);},
            b->new Edit(b.readBlockPos(),b.readInt(),b.readUtf(16384))),(msg,ctx)->ctx.enqueueWork(()->{
                var p=(ServerPlayer)ctx.player();var entity=editable(p,msg.pos);if(entity==null)return;
                if(entity.revision()!=msg.revision){p.displayClientMessage(Component.literal("牌面已更新，请重新打开"),false);return;}
                try{var d=BoardDesign.parse(msg.design);
                    for(var t:java.util.stream.Stream.concat(d.front().stream(),d.back().stream()).toList())
                        if(t.image().matches("[a-f0-9]{64}")&&!Files.isRegularFile(path(p,t.image())))throw new IllegalArgumentException("请先导入图标");
                    entity.edit(d);
                }catch(RuntimeException ex){p.displayClientMessage(Component.literal("牌面保存失败："+ex.getMessage()),false);}
            }));
        r.playToServer(Adjust.ID,StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeInt(p.revision);b.writeUtf(p.placement,16384);b.writeUtf(p.design,16384);b.writeVarInt(p.count);b.writeVarInt(p.spacing);},
            b->new Adjust(b.readBlockPos(),b.readInt(),b.readUtf(16384),b.readUtf(16384),b.readVarInt(),b.readVarInt())),(msg,ctx)->ctx.enqueueWork(()->{
                var player=(ServerPlayer)ctx.player();var entity=editable(player,msg.pos);if(entity==null)return;
                if(entity.revision()!=msg.revision){player.displayClientMessage(Component.literal("设施已更改，请重新打开"),false);return;}
                try{
                    var next=Fixture.Placement.parse(msg.placement);
                    for(var panel:next.panels().values())if(!panel.image().isEmpty()&&!Files.isRegularFile(path(player,panel.image())))
                        throw new IllegalArgumentException("请先导入图案");
                    var design=BoardDesign.parse(msg.design);
                    for(var tile:java.util.stream.Stream.concat(design.front().stream(),design.back().stream()).toList())
                        if(tile.image().matches("[a-f0-9]{64}")&&!Files.isRegularFile(path(player,tile.image())))throw new IllegalArgumentException("请先导入图标");
                    next.validate(entity.fixture());
                    if(!next.gateModel().isEmpty() && !next.gateModel().equals(entity.placement().gateModel())
                        && (!DoorAssets.validated(com.omiyaplus.railx.platform.door.DoorServer.assets(player.serverLevel()),next.gateModel(),false)
                            || com.omiyaplus.railx.station.StationModels.isFacility(next.gateModel())))
                        throw new IllegalArgumentException("请先上传闸门模型");
                    GateArray.apply(player,entity,design,next,msg.count(),msg.spacing());
                }catch(RuntimeException ex){player.displayClientMessage(Component.literal("设施保存失败："+ex.getMessage()),false);}
            }));
        r.playToClient(Open.ID,StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeUtf(p.catalog,200000);},
            b->new Open(b.readBlockPos(),b.readUtf(200000))),(msg,ctx)->ctx.enqueueWork(()->clientOpen.accept(msg)));
        StreamCodec<RegistryFriendlyByteBuf,Icon> iconCodec=StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeUtf(p.hash,64);b.writeByteArray(p.bytes);},
            b->new Icon(b.readBlockPos(),b.readUtf(64),b.readByteArray(MAX_ICON)));
        r.playBidirectional(Icon.ID,iconCodec,(msg,ctx)->ctx.enqueueWork(()->{
            if(ctx.flow().isClientbound()){clientIcon.accept(msg);return;}
            var player=(ServerPlayer)ctx.player();
            if(!msg.hash.matches("[a-f0-9]{64}")||!player.level().hasChunkAt(msg.pos))return;
            try{
                var file=path(player,msg.hash);
                if(msg.bytes.length==0){
                    if(player.distanceToSqr(msg.pos.getCenter())>128*128||!(player.level().getBlockEntity(msg.pos) instanceof BoardEntity board)
                        ||!(board.design().references(msg.hash)||board.placement().references(msg.hash))||!Files.isRegularFile(file))return;
                    PacketDistributor.sendToPlayer(player,new Icon(msg.pos,msg.hash,Files.readAllBytes(file)));
                }else if(editable(player,msg.pos)!=null && valid(msg.bytes,msg.hash)&&!Files.exists(file)){
                    Files.createDirectories(file.getParent());Files.write(file,msg.bytes,StandardOpenOption.CREATE_NEW);
                }
            }catch(IOException ex){player.displayClientMessage(Component.literal("图标读写失败"),true);}
        }));
    }
    private static Path path(ServerPlayer p,String hash){return p.server.getWorldPath(LevelResource.ROOT).resolve("railxomiyaplus/board_icons").resolve(hash+".png");}
    public static boolean valid(byte[] bytes,String hash){
        if(bytes.length<33||bytes.length>MAX_ICON||!DoorAssets.hash(bytes).equals(hash))return false;
        var b=java.nio.ByteBuffer.wrap(bytes);
        if(b.getLong()!=0x89504e470d0a1a0aL||b.getInt()!=13||b.getInt()!=0x49484452)return false;
        int w=b.getInt(),h=b.getInt();return w>=1&&h>=1&&w<=128&&h<=128;
    }
}
