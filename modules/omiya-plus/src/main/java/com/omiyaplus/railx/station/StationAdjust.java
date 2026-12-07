package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.PlatformData;
import com.omiyaplus.railx.placement.FineHeading;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Relative wrench edit. The original geometry is checked before it is replaced. */
public record StationAdjust(BlockPos node,int original,boolean end,int axes,double grade,double cant,double height,double x,double z) implements CustomPacketPayload {
    private static final Type<StationAdjust> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_adjust"));
    public Type<StationAdjust> type(){return TYPE;}
    static void register(RegisterPayloadHandlersEvent e){
        StreamCodec<RegistryFriendlyByteBuf,StationAdjust> codec=StreamCodec.of((b,p)->{
            b.writeBlockPos(p.node);b.writeInt(p.original);b.writeBoolean(p.end);b.writeInt(p.axes);
            b.writeDouble(p.grade);b.writeDouble(p.cant);b.writeDouble(p.height);b.writeDouble(p.x);b.writeDouble(p.z);
        },b->new StationAdjust(b.readBlockPos(),b.readInt(),b.readBoolean(),b.readInt(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble()));
        e.registrar("railxomiyaplus").playToServer(TYPE,codec,(p,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player)p.apply(player);}));
    }
    public StationSpan geometry(StationSpan s){
        if(!Double.isFinite(grade+cant+height+x+z)||Math.abs((long)axes)>128||Math.abs(grade)>160||Math.abs(x)>16||Math.abs(z)>16||Math.abs(height)>16)
            throw new IllegalArgumentException("参数超限");
        Vec3 anchor=end?s.b():s.a(),other=end?s.a():s.b(),h=end?s.handleB():s.handleA();
        Vec3 shift=new Vec3(x,height,z),edited=anchor.add(shift);
        Vec3 nextA=end?s.a():edited,nextB=end?edited:s.b();
        Vec3 ha=s.handleA(),hb=s.handleB();
        if(s.kind()==StationSpan.Kind.CANOPY){
            Vec3 tangent=h.subtract(anchor).yRot((float)(axes*FineHeading.STEP));
            Vec3 handle=edited.add(tangent).add(0,(end?-1:1)*grade*.01*tangent.horizontalDistance(),0);
            if(end)hb=handle;else ha=handle;
        }else{
            // A straight flight pivots about the opposite landing.
            Vec3 delta=edited.subtract(other).yRot((float)(axes*FineHeading.STEP));
            edited=other.add(delta).add(0,(end?1:-1)*grade*.01*delta.horizontalDistance(),0);
            nextA=end?other:edited;nextB=end?edited:other;
            ha=nextA.lerp(nextB,1d/3);hb=nextA.lerp(nextB,2d/3);
        }
        double run=nextB.subtract(nextA).horizontalDistance(),slope=(nextB.y-nextA.y)/run;
        if(run<1.5||run>96||(s.kind()==StationSpan.Kind.CANOPY?Math.abs(slope)>.50:slope<.10||slope>.80))
            throw new IllegalArgumentException("跨度或坡度超出铺设范围");
        return new StationSpan(s.kind(),s.control(),nextA,nextB,ha,hb,s.model(),s.reverse(),s.halfWidth(),s.cant()+cant);
    }
    private void apply(ServerPlayer player){
        if(!StationControl.mayEdit(player,node))return;
        var level=player.serverLevel();var data=PlatformData.get(level);var old=data.stations.get(node);
        if(old==null||old.save().hashCode()!=original){player.displayClientMessage(Component.literal("设施已变更，请重新打开"),true);return;}
        try{
            var span=geometry(old);StationTool.validatePath(level,player,span);
            data.stations.put(span);data.stationChanged(level);
        }catch(IllegalArgumentException ex){player.displayClientMessage(Component.literal(ex.getMessage()),true);}
    }
}
