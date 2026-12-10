package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorClientAssets {
    private static final Map<String,Long> requested=new HashMap<>();
    private static final Map<String,DoorTransfer.Assembly> incoming=new HashMap<>();
    private static final ArrayDeque<DoorTransfer.Sending> outgoing=new ArrayDeque<>();
    private static final Map<String,Consumer<String>> uploaded=new HashMap<>();
    private static final Set<String> sounds=new HashSet<>();
    public static Path root(){return Minecraft.getInstance().gameDirectory.toPath().resolve("railxomiyaplus/platform_assets");}
    public static void initialize(){
        DoorTransfer.clientReceiver=DoorClientAssets::receive;
        DoorClientState.listener=g->{
            need(g.config.endModel(),false);need(g.config.middleModel(),false);need(g.config.openSound(),true);need(g.config.closeSound(),true);
            DoorAudio.changed(g);
        };
    }
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn e){initialize();}
    public static void need(String hash,boolean sound){
        if(hash.isEmpty()||(!sound&&DoorAssets.model(hash)!=null)||(sound&&sounds.contains(hash)))return;
        long now=System.nanoTime();if(now-requested.getOrDefault(hash,0L)<15_000_000_000L)return;requested.put(hash,now);
        try{DoorAssets.IO.execute(()->{
            boolean ready=false;try{DoorAssets.load(root(),hash,sound);ready=true;}catch(Exception ignored){}
            boolean found=ready;Minecraft.getInstance().execute(()->{
                if(found){requested.remove(hash);if(sound)sounds.add(hash);reindex(hash);}
                else if(Minecraft.getInstance().getConnection()!=null)PacketDistributor.sendToServer(new DoorPackets.Asset(BlockPos.ZERO,0,hash,sound,0,0,new byte[0]));
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){requested.remove(hash);}
    }
    private static void reindex(String hash){
        DoorClientState.index.clear();
        for(var g:DoorClientState.GROUPS.values())g.doors.forEach(DoorClientState.index::put);
        var level=Minecraft.getInstance().level;
        if(level!=null)com.omiyaplus.railx.board.FixtureCollisions.modelAvailable(level,hash);
    }
    public static void importFile(BlockPos node,Path path,boolean sound,Consumer<String> callback){
        importFile(node,path,sound,callback,false);
    }
    public static void importFile(BlockPos node,Path path,boolean sound,Consumer<String> callback,boolean station){
        if(station)message("正在准备设施模型…");
        try{DoorAssets.IO.execute(()->{
            try {
                long limit=sound?2*1024*1024:DoorAssets.MAX_BYTES;
                if(Files.size(path)>limit)throw new IllegalArgumentException("文件太大");
                byte[] bytes=station?com.omiyaplus.railx.station.StationModels.pack(Files.readAllBytes(path)):Files.readAllBytes(path);String hash=DoorAssets.hash(bytes);
                DoorAssets.store(root(),hash,bytes,sound);
                // Decode the complete audio once before submitting to the server.
                if(sound)DoorAudio.validate(bytes);
                Minecraft.getInstance().execute(()->{
                    if(outgoing.size()>=4){message("上传队列已满，请稍后重试");return;}
                    uploaded.put(hash,callback);outgoing.add(new DoorTransfer.Sending(node,hash,sound,bytes));message("上传中，等待服务器校验…");
                });
            }catch(Exception e){Minecraft.getInstance().execute(()->message("导入失败："+e.getMessage()));}
        });}catch(java.util.concurrent.RejectedExecutionException e){message("资源队列忙，请稍后重试");}
    }
    private static void receive(DoorPackets.Asset p){
        if(p.action()==2){var callback=uploaded.remove(p.hash());if(callback!=null){callback.accept(p.hash());message("服务器已校验资源");}return;}
        if(p.action()!=1||!requested.containsKey(p.hash()))return;
        incoming.values().removeIf(DoorTransfer.Assembly::expired);
        try{
            var a=incoming.get(p.hash());if(a==null){if(incoming.size()>=4)return;a=new DoorTransfer.Assembly(p);incoming.put(p.hash(),a);}
            byte[] bytes=a.accept(p);if(bytes==null)return;incoming.remove(p.hash());
            DoorAssets.IO.execute(()->{
                try{DoorAssets.store(root(),p.hash(),bytes,p.sound());if(p.sound())DoorAudio.validate(bytes);
                    Minecraft.getInstance().execute(()->{requested.remove(p.hash());if(p.sound())sounds.add(p.hash());reindex(p.hash());});
                }catch(Exception e){Minecraft.getInstance().execute(()->{requested.remove(p.hash());message("下载资源校验失败："+e.getMessage());});}
            });
        }catch(Exception e){incoming.remove(p.hash());requested.remove(p.hash());}
    }
    static void message(String text){var p=Minecraft.getInstance().player;if(p!=null)p.displayClientMessage(Component.literal("站台资源："+text),false);}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(Minecraft.getInstance().getConnection()==null)return;
        for(int i=0;i<4&&!outgoing.isEmpty();i++){var s=outgoing.peek();PacketDistributor.sendToServer(s.next());if(s.done())outgoing.remove();}
        if(Minecraft.getInstance().level!=null&&Minecraft.getInstance().level.getGameTime()%100==0)for(var g:DoorClientState.GROUPS.values()){
            need(g.config.endModel(),false);need(g.config.middleModel(),false);need(g.config.openSound(),true);need(g.config.closeSound(),true);
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        incoming.clear();outgoing.clear();uploaded.clear();requested.clear();DoorClientState.clear();DoorAudio.clear();DoorRenderer.clear();
    }
}

