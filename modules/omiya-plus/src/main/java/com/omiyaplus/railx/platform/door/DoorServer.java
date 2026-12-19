package com.omiyaplus.railx.platform.door;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.Path;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus")
public final class DoorServer {
    private record Editor(BlockPos node,String dimension,long until){}
    private static final Map<UUID,Editor> EDITORS=new HashMap<>();
    public static Path assets(ServerLevel level){return level.getServer().getWorldPath(LevelResource.ROOT).resolve("railxomiyaplus/platform_assets");}
    public static boolean mayEdit(ServerPlayer p,BlockPos pos) {
        var session=EDITORS.get(p.getUUID());
        boolean inspecting=session!=null&&session.node.equals(pos)&&session.dimension.equals(p.level().dimension().location().toString())
            &&System.nanoTime()<session.until&&p.distanceToSqr(Vec3.atCenterOf(pos))<=128*128;
        return !p.isSpectator()&&p.mayBuild()&&(p.canInteractWithBlock(pos,2)||inspecting)&&p.serverLevel().hasChunkAt(pos)
            &&p.serverLevel().mayInteract(p,pos)&&p.level().getBlockState(pos).getBlock() instanceof PlatformBlock
            &&(p.getMainHandItem().is(PlatformContent.SCREEN_DOOR_ITEM.get())||p.getOffhandItem().is(PlatformContent.SCREEN_DOOR_ITEM.get()));
    }
    public static DoorGroup find(DoorData data,BlockPos pos){
        return data.groups.values().stream().filter(g->g.inputs.containsKey(pos)||g.root.equals(pos)).findFirst().orElse(null);
    }
    public static void edit(ServerPlayer p,DoorPackets.Edit request) {
        if(request.action()==7){EDITORS.remove(p.getUUID());return;}
        if(request.action()==6){
            // Start at a reachable node; the editor may then inspect its surroundings.
            if(p.canInteractWithBlock(request.node(),2)&&mayEdit(p,request.node()))
                EDITORS.put(p.getUUID(),new Editor(request.node().immutable(),p.level().dimension().location().toString(),System.nanoTime()+1_800_000_000_000L));
            return;
        }
        if(!mayEdit(p,request.node())){reply(p,request,false,"当前无法编辑：请确认工具、编辑距离、会话与建造权限");return;}
        var level=p.serverLevel();var data=DoorData.get(level);
        try {
            var old=find(data,request.node());
            if(old!=null&&old.revision!=request.revision())throw new IllegalArgumentException("门组已变化，请等待同步后重试；输入参数已保留");
            if(request.action()==1){if(old!=null)data.remove(old.id);reply(p,request,true,"门组已移除");return;}
            if(request.action()>=2&&request.action()<=4){
                if(old==null)throw new IllegalArgumentException("请先生成屏蔽门");
                old.manual=request.action()==4?-1:request.action()==2?1:0;data.signalsDirty=true;data.changed(old);
                reply(p,request,true,request.action()==4?"已恢复红石控制":request.action()==2?"已请求实际开门":"已请求实际关门");return;
            }
            if(request.action()!=0&&request.action()!=5)return;
            var config=DoorConfig.load(request.config());
            for(String id:List.of(config.endModel(),config.middleModel()))if(!DoorAssets.validated(assets(level),id,false) || com.omiyaplus.railx.station.StationModels.isFacility(id))throw new IllegalArgumentException("请等待模型上传校验完成");
            for(String id:List.of(config.openSound(),config.closeSound()))if(!id.isEmpty()&&!DoorAssets.validated(assets(level),id,true))
                throw new IllegalArgumentException("请等待音频上传完成");
            var platforms=PlatformData.get(level);var nodes=platforms.connected(request.node());
            for(var other:data.groups.values())if(other!=old&&other.inputs.keySet().stream().anyMatch(nodes::contains))
                throw new IllegalArgumentException("连接范围中有另一个门组，请先移除该组后再合并");
            for(var pos:nodes)if(!level.hasChunkAt(pos)||!level.mayInteract(p,pos))throw new IllegalArgumentException("全部站台节点需已加载且可编辑");
            DoorGroup next=new DoorGroup(old==null?UUID.randomUUID():old.id,old==null?request.node():old.root,config);
            if(old!=null){next.revision=old.revision;next.powered=old.powered;next.manual=old.manual;}
            nodes.forEach(n->next.inputs.put(n,level.hasNeighborSignal(n)));
            if(request.action()==5&&old!=null&&config.count()==0){
                next.doors.addAll(DoorPaths.reposition(platforms.curves(),old.doors,config));
            } else next.doors.addAll(DoorPaths.place(platforms.curves(),request.node(),config));
            validatePlacement(level,data,next,old,p);
            data.put(next);data.signalsDirty=true;
            reply(p,request,true,"已保存 "+next.doors.size()+" 单元；高电平开门，低电平关门");
        }catch(IllegalArgumentException error){reply(p,request,false,error.getMessage());}
    }
    private static void reply(ServerPlayer player,DoorPackets.Edit request,boolean accepted,String message){
        long id=request.config().getLong("EditorRequest");
        if(id!=0){
            String bounded=message.length()>2048?message.substring(0,2048):message;
            PacketDistributor.sendToPlayer(player,new DoorPackets.EditResult(request.node(),id,accepted,bounded));
        }else player.displayClientMessage(Component.literal("屏蔽门："+message),false);
    }
    @SubscribeEvent public static void editorLogout(PlayerEvent.PlayerLoggedOutEvent e){EDITORS.remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void editorStop(net.neoforged.neoforge.event.server.ServerStoppedEvent e){EDITORS.clear();}
    public static void validatePlacement(ServerLevel level,DoorData data,DoorGroup group,DoorGroup replacing,ServerPlayer player){
        if(group.doors.stream().mapToInt(d->DoorPaths.required(d.model).collisionCost).sum()>200000)
            throw new IllegalArgumentException("本组门体碰撞计算量过大，请分段或简化模型");
        for(var d:group.doors){
            var model=DoorPaths.required(d.model);AABB bounds=DoorCollision.bounds(d,model);
            if(!level.hasChunksAt(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ)))
                throw new IllegalArgumentException("门体覆盖区块尚未加载");
            for(var pos:BlockPos.betweenClosed(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ))){
                if(player!=null&&!level.mayInteract(player,pos))throw new IllegalArgumentException("门体进入保护区域");
            }
            // Overlap with terrain and other models is an intentional editor choice.
            // Entity collision and the per-door obstruction latch remain active at runtime.
        }
    }
    public static void signal(ServerLevel level){DoorData.get(level).signalsDirty=true;}
    @SubscribeEvent public static void chunkLoad(ChunkEvent.Load e){if(e.getLevel() instanceof ServerLevel l)signal(l);}
    @SubscribeEvent public static void chunkUnload(ChunkEvent.Unload e){if(e.getLevel() instanceof ServerLevel l)signal(l);}
    @SubscribeEvent public static void start(ServerStartedEvent e){
        DoorAssets.builtins();
        for(var level:e.getServer().getAllLevels()){
            var data=DoorData.get(level);Set<String> models=new HashSet<>(),sounds=new HashSet<>();for(var g:data.groups.values()){models.add(g.config.endModel());models.add(g.config.middleModel());sounds.add(g.config.openSound());sounds.add(g.config.closeSound());}
            try{DoorAssets.IO.execute(()->{
                for(String id:models)try{DoorAssets.load(assets(level),id,false);}catch(Exception failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load platform door asset {}",id,failure);}
                for(String id:sounds)try{DoorAssets.load(assets(level),id,true);}catch(Exception failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load platform audio {}",id,failure);}
                level.getServer().execute(()->{data.index.clear();for(var g:data.groups.values())g.doors.forEach(data.index::put);data.assetsReady=true;});
            });}catch(java.util.concurrent.RejectedExecutionException ignored){}
        }
    }
    private static void control(ServerLevel level,DoorData data,DoorGroup g){
        boolean known=true,open=false;
        for(var entry:g.inputs.entrySet()){
            if(!level.hasChunkAt(entry.getKey()))known=false;
            else entry.setValue(level.hasNeighborSignal(entry.getKey()));
            open|=entry.getValue();
        }
        if(g.manual>=0){known=true;open=g.manual==1;}
        if(!known&&!open)return;
        if(open!=g.powered){g.powered=open;for(var d:g.doors)d.motion.command(open);data.motionChanged(g);}
        else for(var d:g.doors)if(d.motion.open!=open){d.motion.command(open);data.motionChanged(g);}
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        var data=DoorData.get(level);var platforms=PlatformData.get(level);
        if(data.platformRevision!=platforms.revision()){
            data.platformRevision=platforms.revision();data.signalsDirty=true;
            for(var g:new ArrayList<>(data.groups.values())){
                boolean removed=g.doors.removeIf(d->{
                    if(platforms.index.geometry(d.curve)!=null)return false;
                    data.index.remove(d.id);return true;
                });
                if(g.doors.isEmpty()){data.remove(g.id);continue;}
                // Split station paths keep their stable door positions. Every surviving segment
                // remains reachable from its own endpoints, including after the old root is removed.
                Set<BlockPos> surviving=new HashSet<>();
                for(var d:g.doors){var c=platforms.index.geometry(d.curve).curve;surviving.add(c.start());surviving.add(c.end());}
                if(!surviving.contains(g.root)){g.root=surviving.stream().min(Comparator.comparingLong(BlockPos::asLong)).orElseThrow();removed=true;}
                var nodes=platforms.connected(g.root);
                boolean suspended=!nodes.containsAll(surviving);
                if(suspended)nodes=surviving;
                for(var other:data.groups.values())if(other!=g&&other.inputs.keySet().stream().anyMatch(nodes::contains))suspended=true;
                if(!g.inputs.keySet().equals(nodes)){for(var n:nodes)g.inputs.putIfAbsent(n,false);g.inputs.keySet().retainAll(nodes);removed=true;}
                if(removed)data.changed(g);
                if(suspended!=g.suspended){g.suspended=suspended;data.changed(g);}
                // Disconnected remnants stay selectable but paused until explicitly rearranged or removed.
                if(!suspended){
                    var old=new ArrayList<>(g.doors);g.doors.clear();
                    for(var d:old){
                        var c=platforms.index.geometry(d.curve).curve;var frame=PlatformFrame.of(c.tangent(d.parameter),c.normal(d.parameter));
                        Vec3 p=c.position(d.parameter).add(frame.right().scale(g.config.lateral()*(c.style()==1?-1:1))).add(frame.up().scale(PlatformGeometry.TOP+g.config.height()));
                        Vec3 t=DoorPaths.tangent(c,d.parameter,g.config).scale((d.reversed?-1:1)*(g.config.reverse()?-1:1));t=new Vec3(t.x,0,t.z).normalize();
                        if(p.distanceToSqr(d.origin)>1e-8||t.distanceToSqr(d.along)>1e-8){
                            var replacement=new DoorInstance(d.id,d.curve,d.parameter,d.reversed,d.end,p,t,d.model,d.mirrored);replacement.motion=d.motion;g.doors.add(replacement);data.index.put(replacement);data.changed(g);
                        }else g.doors.add(d);
                    }
                    for(var n:nodes)g.inputs.putIfAbsent(n,false);g.inputs.keySet().retainAll(nodes);
                    // Also upgrades pre-mirror saves on the first topology check after loading.
                    var mirrored=DoorPaths.mirrorEnds(platforms.curves(),g.doors,g.config);
                    if(!mirrored.equals(g.doors)){
                        g.doors.clear();g.doors.addAll(mirrored);g.doors.forEach(data.index::put);data.changed(g);
                    }
                }
            }
        }
        // Reuse one obstruction list for all moving doors in this level tick. DoorMotion
        // consumes it synchronously, so this removes the stream/map/toList allocation per
        // door while keeping the per-tick anti-pinch query unchanged.
        var obstructionBoxes=new ArrayList<AABB>();
        for(var g:data.groups.values()){
            if(g.suspended)continue;
            if(data.signalsDirty)control(level,data,g);
            boolean changed=false;
            for(var d:g.doors){
                var model=DoorAssets.model(d.model);if(model==null||!d.motion.moving())continue;
                var bounds=DoorCollision.bounds(d,model);
                if(!level.hasChunksAt(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ)))continue;
                obstructionBoxes.clear();long revision=d.motion.revision;
                if(!d.motion.open){
                    var entities=level.getEntities((net.minecraft.world.entity.Entity)null,bounds.inflate(.2),e->!e.isRemoved()&&!e.isSpectator()&&e.isAlive()
                        &&!(e instanceof net.minecraft.world.entity.item.ItemEntity)&&!(e instanceof net.minecraft.world.entity.ExperienceOrb));
                    for(var entity:entities){
                        var current=entity.getBoundingBox();
                        obstructionBoxes.add(current.minmax(current.move(entity.xo-entity.getX(),entity.yo-entity.getY(),entity.zo-entity.getZ())));
                    }
                }
                changed|=d.motion.advance(d,model,obstructionBoxes);
                if(d.motion.revision!=revision)data.motionChanged(g);
            }
            if(changed){data.setDirty();if(level.getGameTime()%4==0||g.doors.stream().noneMatch(d->d.motion.moving()))data.motionChanged(g);}
        }
        data.signalsDirty=false;
        for(var id:data.removed){var tag=new CompoundTag();tag.putUUID("Id",id);broadcast(level,new DoorPackets.State(dim(level),level.getGameTime(),2,tag));}data.removed.clear();
        for(var id:data.dirty){var g=data.groups.get(id);if(g!=null)broadcast(level,new DoorPackets.State(dim(level),level.getGameTime(),1,g.snapshot()));}
        for(var id:data.motionDirty)if(!data.dirty.contains(id)){var g=data.groups.get(id);if(g!=null)broadcast(level,new DoorPackets.State(dim(level),level.getGameTime(),3,g.motionSnapshot()));}
        data.dirty.clear();data.motionDirty.clear();
    }
    static String dim(ServerLevel l){return l.dimension().location().toString();}
    static void broadcast(ServerLevel l,DoorPackets.State p){for(var player:l.players())PacketDistributor.sendToPlayer(player,p);}
    private static void welcome(Player player){
        if(!(player instanceof ServerPlayer p))return;var level=p.serverLevel();
        PacketDistributor.sendToPlayer(p,new DoorPackets.State(dim(level),level.getGameTime(),0,new CompoundTag()));
        for(var g:DoorData.get(level).groups.values())PacketDistributor.sendToPlayer(p,new DoorPackets.State(dim(level),level.getGameTime(),1,g.snapshot()));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){welcome(e.getEntity());}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){welcome(e.getEntity());}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){welcome(e.getEntity());}
}

