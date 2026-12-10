package com.omiyaplus.railx.board;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

public final class FixtureSeat extends Entity {
    private BlockPos owner=BlockPos.ZERO;
    private int index;
    public FixtureSeat(EntityType<? extends FixtureSeat> type, Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    static int count(String key){return switch(key){case "bench"->4;case "priority"->2;case "shelter"->3;default->0;};}
    private static Vec3 position(BoardEntity b,int seat){
        boolean room=b.fixture().equals("shelter");float x=room?-12+10*seat:(seat-(count(b.fixture())-1)*.5f)*7.7f;
        var p=Fixture.transform(b.fixture(),b.design(),b.placement()).transformPosition(new Vector3f(x/16,6.8f/16,room?7f/16:0));
        return Vec3.atLowerCornerOf(b.getBlockPos()).add(p.x,p.y,p.z);
    }
    static boolean sit(BoardEntity b,Player player,Vec3 hit){
        Level level=player.level();if(player.isPassenger())return false;
        var occupied=level.getEntitiesOfClass(FixtureSeat.class,new AABB(b.getBlockPos()).inflate(6),s->s.owner.equals(b.getBlockPos())&&s.isVehicle());
        int best=-1;double distance=Double.MAX_VALUE;
        for(int i=0;i<count(b.fixture());i++){
            final int seat=i;if(occupied.stream().anyMatch(s->s.index==seat))continue;
            double d=hit.distanceToSqr(position(b,i));if(d<distance){best=i;distance=d;}
        }
        if(best<0)return false;
        var entity=BoardContent.SEAT.get().create(level);if(entity==null)return false;
        entity.owner=b.getBlockPos();entity.index=best;entity.setPos(position(b,best));
        if(!level.addFreshEntity(entity))return false;
        if(player.startRiding(entity,true))return true;
        entity.discard();return false;
    }
    @Override public void tick(){
        super.tick();if(level().isClientSide)return;
        if(!isVehicle()||!(level().getBlockEntity(owner) instanceof BoardEntity b)||index>=count(b.fixture())){discard();return;}
        setPos(position(b,index));
    }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity passenger,EntityDimensions dimensions,float scale){return Vec3.ZERO;}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder){}
    @Override protected void readAdditionalSaveData(CompoundTag n){owner=BlockPos.of(n.getLong("Owner"));index=Math.max(0,n.getInt("Seat"));}
    @Override protected void addAdditionalSaveData(CompoundTag n){n.putLong("Owner",owner.asLong());n.putInt("Seat",index);}
}