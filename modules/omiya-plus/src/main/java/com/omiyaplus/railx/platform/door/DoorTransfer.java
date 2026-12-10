package com.omiyaplus.railx.platform.door;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Consumer;

/** Bounded, ordered transfers. Disk writes occur only after complete hash and format validation. */
@EventBusSubscriber(modid="railxomiyaplus")
public final class DoorTransfer {
    public static Consumer<DoorPackets.Asset> clientReceiver=p->{};
    public static final class Assembly {
        public final String hash;public final boolean sound;public final BlockPos node;
        private final byte[] bytes;private int offset;public long touched=System.nanoTime();
        public Assembly(DoorPackets.Asset p){
            if(p.offset()!=0||p.total()<1||p.total()>DoorAssets.MAX_BYTES)throw new IllegalArgumentException("Invalid transfer start");
            hash=p.hash();sound=p.sound();node=p.node();bytes=new byte[p.total()];
        }
        public byte[] accept(DoorPackets.Asset p){
            if(!hash.equals(p.hash())||sound!=p.sound()||!node.equals(p.node())||p.offset()!=offset||p.total()!=bytes.length||p.data().length==0)
                throw new IllegalArgumentException("Out of order asset");
            System.arraycopy(p.data(),0,bytes,offset,p.data().length);offset+=p.data().length;touched=System.nanoTime();
            return offset==bytes.length?bytes:null;
        }
        public boolean expired(){return System.nanoTime()-touched>60_000_000_000L;}
    }
    public static final class Sending {
        public final BlockPos node;public final String hash;public final boolean sound;public final byte[] bytes;
        public int offset;
        public Sending(BlockPos node,String hash,boolean sound,byte[] bytes){this.node=node;this.hash=hash;this.sound=sound;this.bytes=bytes;}
        public DoorPackets.Asset next(){
            int n=Math.min(DoorAssets.CHUNK,bytes.length-offset);
            var packet=new DoorPackets.Asset(node,1,hash,sound,offset,bytes.length,Arrays.copyOfRange(bytes,offset,offset+n));offset+=n;return packet;
        }
        public boolean done(){return offset>=bytes.length;}
    }
    private static final Map<UUID,Map<String,Assembly>> IN=new HashMap<>();
    private static final Map<UUID,ArrayDeque<Sending>> OUT=new HashMap<>();
    private static final Set<String> REQUESTING=new HashSet<>();
    private static final Map<UUID,long[]> LIMIT=new HashMap<>();
    public static void server(ServerPlayer player,DoorPackets.Asset packet){
        if(packet.action()==0){
            boolean referenced=DoorData.get(player.serverLevel()).groups.values().stream().anyMatch(g->
                List.of(g.config.endModel(),g.config.middleModel(),g.config.openSound(),g.config.closeSound()).contains(packet.hash()));
            if(!packet.sound())referenced |= com.omiyaplus.railx.board.FixtureCollisions.gateModelReferenced(player.serverLevel(),packet.hash())
                || com.omiyaplus.railx.station.StationModels.referenced(player.serverLevel(),packet.hash());
            if(!referenced)return;
            String key=player.getUUID()+packet.hash();if(!REQUESTING.add(key))return;
            if(REQUESTING.size()>64){REQUESTING.remove(key);return;}
            var root=DoorServer.assets(player.serverLevel());
            try{DoorAssets.IO.execute(()->{
                byte[] bytes=null;try{bytes=DoorAssets.read(root,packet.hash());}catch(Exception ignored){}
                byte[] result=bytes;player.server.execute(()->{REQUESTING.remove(key);
                    if(result!=null&&!player.hasDisconnected()){
                        var q=OUT.computeIfAbsent(player.getUUID(),k->new ArrayDeque<>());
                        if(q.size()<8)q.add(new Sending(packet.node(),packet.hash(),packet.sound(),result));
                    }
                });
            });}catch(java.util.concurrent.RejectedExecutionException e){REQUESTING.remove(key);}
            return;
        }
        var board=!packet.sound() && packet.action()==1 ? com.omiyaplus.railx.board.BoardNetwork.editable(player,packet.node()) : null;
        boolean gate=board!=null && com.omiyaplus.railx.board.Fixture.gate(board.fixture());
        if(packet.action()!=1||!(gate||DoorServer.mayEdit(player,packet.node())||!packet.sound()&&com.omiyaplus.railx.station.StationModels.mayEdit(player,packet.node())))return;
        long now=System.nanoTime();var rate=LIMIT.computeIfAbsent(player.getUUID(),k->new long[]{now,0});
        if(now-rate[0]>60_000_000_000L){rate[0]=now;rate[1]=0;}
        if((rate[1]+=packet.data().length)>12L*1024*1024)return;
        var incoming=IN.computeIfAbsent(player.getUUID(),k->new HashMap<>());
        incoming.values().removeIf(Assembly::expired);
        try {
            var a=incoming.get(packet.hash());
            if(a==null){if(incoming.size()>=2||IN.values().stream().mapToInt(Map::size).sum()>=8)return;a=new Assembly(packet);incoming.put(packet.hash(),a);}
            byte[] complete=a.accept(packet);if(complete==null)return;incoming.remove(packet.hash());
            var root=DoorServer.assets(player.serverLevel());
            DoorAssets.IO.execute(()->{
                String failure=null;
                try{
                    java.nio.file.Files.createDirectories(root);
                    long size;try(var files=java.nio.file.Files.list(root)){size=files.filter(java.nio.file.Files::isRegularFile).mapToLong(f->{try{return java.nio.file.Files.size(f);}catch(Exception e){return 0;}}).sum();}
                    if(size+complete.length>256L*1024*1024)throw new IllegalArgumentException("服务器站台资源库已达 256 MiB");
                    DoorAssets.store(root,packet.hash(),complete,packet.sound());
                }catch(Exception e){failure=e.getMessage();}
                String message=failure;player.server.execute(()->{
                    if(player.hasDisconnected())return;
                    if(message==null)PacketDistributor.sendToPlayer(player,new DoorPackets.Asset(packet.node(),2,packet.hash(),packet.sound(),0,0,new byte[0]));
                    else player.displayClientMessage(Component.literal("屏蔽门资源被拒绝："+message),false);
                });
            });
        }catch(Exception e){incoming.remove(packet.hash());player.displayClientMessage(Component.literal("屏蔽门资源传输失败："+e.getMessage()),false);}
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        for(var p:event.getServer().getPlayerList().getPlayers()){
            var q=OUT.get(p.getUUID());if(q==null)continue;
            for(int budget=0;budget<4&&!q.isEmpty();budget++){var s=q.peek();PacketDistributor.sendToPlayer(p,s.next());if(s.done())q.remove();}
            if(q.isEmpty())OUT.remove(p.getUUID());
        }
        IN.values().forEach(m->m.values().removeIf(Assembly::expired));
        Set<UUID> connected=new HashSet<>();event.getServer().getPlayerList().getPlayers().forEach(p->connected.add(p.getUUID()));
        IN.keySet().retainAll(connected);OUT.keySet().retainAll(connected);LIMIT.keySet().retainAll(connected);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e){IN.clear();OUT.clear();REQUESTING.clear();LIMIT.clear();}
}

