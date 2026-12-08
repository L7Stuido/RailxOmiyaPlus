package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

public final class StationTool extends Item {
    public final StationSpan.Kind kind;
    public StationTool(StationSpan.Kind kind){super(new Properties().stacksTo(1));this.kind=kind;}
    public static CompoundTag selection(ItemStack stack){return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound("StationStart");}
    private static void selection(ItemStack stack,CompoundTag tag){CustomData.update(DataComponents.CUSTOM_DATA,stack,n->{if(tag==null)n.remove("StationStart");else n.put("StationStart",tag);});}
    public static Vec3 floor(BlockHitResult hit,boolean precise){
        if(!precise)return new Vec3(hit.getBlockPos().getX()+.5,hit.getLocation().y,hit.getBlockPos().getZ()+.5);
        return new Vec3(Math.rint(hit.getLocation().x*16)/16,hit.getLocation().y,Math.rint(hit.getLocation().z*16)/16);}
    public static StationIndex index(Level level){
        return level instanceof ServerLevel server?PlatformData.get(server).stations:PlatformClientState.stations;
    }
    public static BlockPos node(Level level,BlockHitResult hit){
        var pos=hit.getBlockPos();
        if(index(level).hasNode(pos)||level.getBlockState(pos).getBlock() instanceof StationControl)return pos;
        return pos.above();
    }
    public static Vec3 pick(Level level,BlockHitResult hit,boolean subBlock){
        BlockPos node=node(level,hit);
        var link=index(level).firstLink(node);
        return link==null?floor(hit,subBlock):link.pointAt(node);
    }
    public static StationSpan plan(StationTool tool, CompoundTag tag,BlockHitResult hit,Player p,boolean fine,boolean subBlock){
        Vec3 first=StationSpan.vec(tag,"P"),last=endpoint(tool,first,hit,p.level(),fine,subBlock);
        return StationSpan.place(tool.kind,BlockPos.of(tag.getLong("Node")),first,last,
                StationSpan.vec(tag,"U"),axis(p.getLookAngle(),fine),true);
    }
    public static Vec3 endpoint(StationTool tool,Vec3 first,BlockHitResult hit,Level level,boolean fine,boolean subBlock){
        Vec3 last=pick(level,hit,subBlock);
        if(tool.kind!=StationSpan.Kind.CANOPY&&!fine&&index(level).links(node(level,hit)).isEmpty()){
            var d=last.subtract(first);Vec3 axis=axis(d,false);
            long units=Math.round(d.dot(axis)/((Math.abs(axis.x)>.1&&Math.abs(axis.z)>.1)?Math.sqrt(2):1));
            last=first.add(Math.round(axis.x)*units,d.y,Math.round(axis.z)*units);
            var join=index(level).firstLink(StationSpan.cell(last));
            if(join!=null)last=join.pointAt(StationSpan.cell(last));
        }
        return last;
    }
    public static Vec3 axis(Vec3 d,boolean precise){
        if(precise)return StationSpan.heading(d);
        double angle=Math.round(Math.atan2(d.z,d.x)/(Math.PI/4))*(Math.PI/4);
        return new Vec3(Math.cos(angle),0,Math.sin(angle));
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        var hit=StationTarget.surface(level,player,null);
        var result=hit==null?InteractionResult.PASS:place(new UseOnContext(player,hand,hit),hit);
        return new InteractionResultHolder<>(result,player.getItemInHand(hand));
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        var hit=new BlockHitResult(ctx.getClickLocation(),ctx.getClickedFace(),ctx.getClickedPos(),false);
        if(ctx.getPlayer()!=null)hit=StationTarget.surface(ctx.getLevel(),ctx.getPlayer(),hit);
        return place(ctx,hit);
    }
    private InteractionResult place(UseOnContext ctx,BlockHitResult hit){
        var p=ctx.getPlayer();if(p==null)return InteractionResult.PASS;
        var level=ctx.getLevel();var stack=ctx.getItemInHand();
        if(level.isClientSide){
            StationKeys.send.run();return InteractionResult.SUCCESS;
        }
        var mode=StationKeys.consume(p);boolean precise=mode.fine();
        var server=(ServerLevel)level;
        try{
            if(!p.mayBuild()||p.isSpectator())return InteractionResult.FAIL;
            var tag=selection(stack);
            if(p.isShiftKeyDown()&&!precise){selection(stack,null);p.displayClientMessage(Component.literal("已取消起点"),true);return InteractionResult.SUCCESS;}
            if(hit.getDirection()!=Direction.UP&&!index(level).hasNode(hit.getBlockPos())&&!(level.getBlockState(hit.getBlockPos()).getBlock() instanceof StationControl))throw new IllegalArgumentException("请点击楼面或地面的上表面");
            BlockPos node=node(level,hit);
            if(tag.isEmpty()||!tag.getString("Dim").equals(level.dimension().location().toString())){
                if(!level.mayInteract(p,node))return InteractionResult.FAIL;
                var n=new CompoundTag();n.putLong("Node",node.asLong());n.putString("Dim",level.dimension().location().toString());
                StationSpan.put(n,"P",pick(level,hit,mode.subBlock()));StationSpan.put(n,"U",axis(p.getLookAngle(),precise));selection(stack,n);
                p.displayClientMessage(Component.literal("已选起点，请点击终点楼面。潜行右击可取消"),true);
            }else{
                var span=plan(this,tag,hit,p,precise,mode.subBlock());
                var firstNode=span.control();var data=PlatformData.get(server);
                var first=StationSpan.vec(tag,"P");boolean startA=first.distanceToSqr(span.a())<1e-10;
                var endPoint=startA?span.b():span.a();
                var lastNode=StationSpan.cell(endPoint);
                if(data.stations.hasNode(node) || (lastNode.getX()==node.getX()&&lastNode.getZ()==node.getZ()))lastNode=node;
                else if(!level.getBlockState(lastNode).isAir()&&endPoint.y>lastNode.getY()+1e-5)lastNode=lastNode.above();
                if(firstNode.equals(lastNode))throw new IllegalArgumentException("请选择不同的端点");
                if(data.stations.all().size()>=1024)throw new IllegalArgumentException("设施数量已达上限");
                if(data.stations.hasNode(firstNode)&&data.stations.firstLink(firstNode).pointAt(firstNode).distanceToSqr(first)>.00001)
                    throw new IllegalArgumentException("起点已移动，请重新选取");
                for(var link:data.stations.links(firstNode))if(link.kind()==kind&&link.touches(lastNode))
                    throw new IllegalArgumentException("这两个节点已有同类连接");
                for(var pos:java.util.List.of(firstNode,lastNode)){
                    var state=level.getBlockState(pos);
                    if(!level.hasChunkAt(pos)||!level.mayInteract(p,pos)||!(state.isAir()||state.getBlock() instanceof StationControl||data.stations.hasNode(pos)))
                        throw new IllegalArgumentException("节点位置须已加载、可编辑且留空");
                }
                validatePath(server,p,span);
                span=span.withNodes(data.stations.freeKey(firstNode),startA?firstNode:lastNode,startA?lastNode:firstNode);
                StationControl.ensure(server,firstNode);StationControl.ensure(server,lastNode);
                data.stations.put(span);data.stationChanged(server);selection(stack,null);
                p.displayClientMessage(Component.literal("已铺设。用扳手右击任一节点编辑"),true);
            }
            return InteractionResult.SUCCESS;
        }catch(IllegalArgumentException e){p.displayClientMessage(Component.literal(e.getMessage()),true);return InteractionResult.FAIL;}
    }
    static void validatePath(ServerLevel level,Player p,StationSpan span){
        int samples=(int)Math.ceil(span.a().distanceTo(span.b())*2);
        for(int i=0;i<=samples;i++){
            Vec3 at=span.at(i/(double)samples);
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
                BlockPos cell=BlockPos.containing(at).offset(x,0,z);
                if(!level.hasChunkAt(cell)||!level.getWorldBorder().isWithinBounds(cell)||level.isOutsideBuildHeight(cell)||!level.mayInteract(p,cell))
                    throw new IllegalArgumentException("线路经过未加载或不可建造区域");
            }
        }
    }
}
