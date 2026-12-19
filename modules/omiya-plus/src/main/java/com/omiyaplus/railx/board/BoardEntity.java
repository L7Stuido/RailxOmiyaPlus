package com.omiyaplus.railx.board;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class BoardEntity extends BlockEntity {
    private BoardDesign design=BoardDesign.initial(0);
    private BoardFeed feed=BoardFeed.MANUAL;
    private int revision;
    private String lastAnnouncement="";
    private Fixture.Placement placement=Fixture.Placement.ZERO;
    private StationSignData signData=StationSignData.EMPTY;
    private Fixture.Placement displayPlacement=placement;
    public Fixture.Placement displayPlacement(){return displayPlacement;}
    public StationSignData signData(){return signData;}
    private BoardDesign displayedDesign=design;
    public BoardDesign displayDesign(BoardDesign source){
        return source==design?displayedDesign:resolveBinding(source);
    }
    private BoardDesign resolveBinding(BoardDesign source){
        if(!placement.followSignals() || signData.stationId().isEmpty() || !source.manual().isEmpty() && source.station().isEmpty())return source;
        if(!source.station().isEmpty() && !source.station().equals(signData.stationId()))return source;
        String track=source.track().isEmpty()?signData.trackId():source.track();
        return source.station().equals(signData.stationId()) && source.track().equals(track)?source:source.bind(signData.stationId(),track);
    }
    private boolean resolveSign(ServerLevel level, boolean edited){
        var next=placement.followSignals() && StationSignData.supports(fixture())
            ?SignalsReader.signAt(level,worldPosition,placement,design):StationSignData.EMPTY;
        boolean changed=!next.equals(signData);
        if(!changed && !edited)return false;
        signData=next;
        displayPlacement=next.overlay(fixture(),placement,design);
        displayedDesign=resolveBinding(design);
        return changed;
    }
    public void refreshSign(ServerLevel level){if(resolveSign(level,false))sync();}
    private boolean open;
    private float startPhase;
    private long phaseTick=Long.MIN_VALUE;
    private final java.util.Map<java.util.UUID,Integer> approachSides=new java.util.HashMap<>();
    public float gatePhase(float partial){
        if(level==null || phaseTick==Long.MIN_VALUE)return open?1:0;
        float duration=5;
        if(!placement.gateModel().isEmpty()){
            var model=com.omiyaplus.railx.platform.door.DoorAssets.model(placement.gateModel());
            if(model!=null)duration=(float)(20*model.seconds);
        }
        float elapsed=Math.clamp((level.getGameTime()-phaseTick+partial)/duration,0,1);
        return open?Math.min(1,startPhase+elapsed):Math.max(0,startPhase-elapsed);
    }
    private net.minecraft.world.phys.shapes.VoxelShape outline;
    public String fixture(){return ((BoardBlock)getBlockState().getBlock()).fixture;}
    public Fixture.Placement placement(){return placement;}
    public boolean isOpen(){return open;}
    public void setOpen(boolean value){if(open!=value){open=value;changedFixture();}}
    public void placeFixture(Fixture.Placement value){value.validate(fixture());placement=value;if(level instanceof ServerLevel s)resolveSign(s,true);revision++;changedFixture();}
    public void refreshShape(){
        outline=null;
        FixtureCollisions.update(this);
    }
    private void changedFixture(){outline=null;setChanged();if(level!=null){FixtureCollisions.update(this);sync();}}
    public net.minecraft.world.phys.shapes.VoxelShape outline(){
        if(outline==null){
            var boxes=Fixture.boxes(fixture(),design,placement,open);
            var shape=net.minecraft.world.phys.shapes.Shapes.empty();
            for(var box:boxes)shape=net.minecraft.world.phys.shapes.Shapes.joinUnoptimized(shape,net.minecraft.world.phys.shapes.Shapes.create(box),net.minecraft.world.phys.shapes.BooleanOp.OR);
            outline=shape.isEmpty()?net.minecraft.world.phys.shapes.Shapes.block():shape;

        }
        return outline;
    }
    private boolean editing;
    public void previewInWorld(boolean enabled) {
        if(editing==enabled || level==null || !level.isClientSide)return;
        editing=enabled;
        rebuildModel();
    }
    private void rebuildModel() {
        requestModelDataUpdate();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),8);
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel server && !placement.gateModel().isEmpty()){
            var id=placement.gateModel();
            try{com.omiyaplus.railx.platform.door.DoorAssets.load(com.omiyaplus.railx.platform.door.DoorServer.assets(server),id,false);}
            catch(java.io.IOException|IllegalArgumentException e){com.mojang.logging.LogUtils.getLogger().warn("Could not load gate model {}",id,e);}
        }
        FixtureCollisions.update(this);
        if(level instanceof ServerLevel s && placement.followSignals())refreshSign(s);
        if(level!=null && level.isClientSide)rebuildModel();
    }
    @Override public void setRemoved(){FixtureCollisions.remove(this);super.setRemoved();}
    @Override public void onChunkUnloaded(){FixtureCollisions.remove(this);super.onChunkUnloaded();}
    @Override public net.neoforged.neoforge.client.model.data.ModelData getModelData(){
        return net.neoforged.neoforge.client.model.data.ModelData.of(FixtureState.PROPERTY,new FixtureState(design.heading(),design.width(),design.mount(),displayPlacement,open,editing));
    }
    public BoardEntity(BlockPos pos,BlockState state){super(BoardContent.ENTITY.get(),pos,state);}
    public BoardDesign design(){return design;}
    public BoardFeed feed(){return feed;}
    public int revision(){return revision;}
    public BoardDesign.Kind kind(){return ((BoardBlock)getBlockState().getBlock()).kind;}
    public void edit(BoardDesign value){
        applyDesignAndPlacement(value,placement);
    }
    public void applyDesignAndPlacement(BoardDesign value,Fixture.Placement next){
        next.validate(fixture());placement=next;
        design=value;outline=null;FixtureCollisions.update(this);revision++;setChanged();feed=BoardFeed.MANUAL;
        if(level instanceof ServerLevel s){resolveSign(s,true);if(kind()!=BoardDesign.Kind.GUIDE)feed=SignalsReader.feed(s,displayDesign(design),kind()==BoardDesign.Kind.CONCOURSE); sync();}
    }
    public void senseGate(ServerLevel level){
        var m=Fixture.transform(fixture(),design,placement);
        var center=m.transformPosition(new org.joml.Vector3f());
        var at=net.minecraft.world.phys.Vec3.atLowerCornerOf(worldPosition).add(center.x,center.y,center.z);
        var visiting=new java.util.HashSet<java.util.UUID>();
        m.invert();boolean occupied=false;
        // The old path walked every player in the level for every gate. Query the small
        // world-space envelope first, then retain the exact transformed-space test below.
        // The envelope is deliberately wider than the 5-block distance guard so this
        // optimization cannot omit a player at the edge of the existing sensor range.
        var candidates=level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class,
            new net.minecraft.world.phys.AABB(at,at).inflate(3), player -> !player.isSpectator()&&player.isAlive());
        for(var player:candidates){
            if(player.distanceToSqr(at)>5)continue;
            var loc=player.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(worldPosition));
            var point=m.transformPosition(loc.toVector3f());
            if(Math.abs(point.x)<.75 && Math.abs(point.z)<1.75 && Math.abs(point.y)<1.5){
                occupied=true;
                if(Math.abs(point.x)>(fixture().equals("wide-gate")?.48:.32))continue;
                var id=player.getUUID();visiting.add(id);
                if(Math.abs(point.z)<.10)continue;
                int side=point.z<0?-1:1;
                var previous=approachSides.put(id,side);
                if(previous!=null && previous!=side)level.playSound(null,at.x,at.y+.8,at.z,
                    net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(),net.minecraft.sounds.SoundSource.BLOCKS,.55f,1.8f);
            }
        }
        approachSides.keySet().retainAll(visiting);
        setOpen(occupied||level.hasNeighborSignal(worldPosition));
    }
    public void announce(ServerLevel level,String message){
        var local=Fixture.transform(fixture(),design,placement).transformPosition(new org.joml.Vector3f());
        var at=net.minecraft.world.phys.Vec3.atLowerCornerOf(worldPosition).add(local.x,local.y,local.z);
        level.playSound(null,at.x,at.y,at.z,net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(),net.minecraft.sounds.SoundSource.BLOCKS,1,.85f);
        if(message.isBlank() && !design.manual().isEmpty()){
            var row=design.manual().getFirst();message=row.time()+"  "+row.destination()+"  "+row.platform();
        }
        if(!message.isBlank())for(var p:level.players())if(p.distanceToSqr(at)<24*24)p.displayClientMessage(net.minecraft.network.chat.Component.literal(message),true);
    }
    public void refresh(ServerLevel level){
        var source=displayDesign(design);
        var next=source.station().isEmpty()?BoardFeed.MANUAL:SignalsReader.feed(level,source,kind()==BoardDesign.Kind.CONCOURSE);
        if(!next.equals(feed)){
            if(fixture().equals("speaker") && !next.notice().isBlank() && !next.notice().equals(lastAnnouncement))announce(level,next.notice());
            lastAnnouncement=next.notice();setChanged();feed=next;sync();
        }
    }
    private void sync(){level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);}
    @Override protected void saveAdditional(CompoundTag n,HolderLookup.Provider p){super.saveAdditional(n,p);n.putString("Design",design.json());n.putInt("Revision",revision);n.putString("FixturePlacement",BoardDesign.JSON.toJson(placement));n.putBoolean("FixtureOpen",open);if(!lastAnnouncement.isEmpty())n.putString("LastAnnouncement",lastAnnouncement);}
    @Override protected void loadAdditional(CompoundTag n,HolderLookup.Provider p){
        var oldState=new FixtureState(design.heading(),design.width(),design.mount(),displayPlacement,open);
        super.loadAdditional(n,p);if(n.contains("Design")) design=BoardDesign.parse(n.getString("Design"));revision=n.getInt("Revision");
        placement=n.contains("FixturePlacement")?Fixture.Placement.parse(n.getString("FixturePlacement")):Fixture.Placement.ZERO;
        signData=n.contains("StationSignData")?BoardDesign.JSON.fromJson(n.getString("StationSignData"),StationSignData.class):StationSignData.EMPTY;
        displayPlacement=signData.overlay(fixture(),placement,design);
        displayedDesign=resolveBinding(design);
        lastAnnouncement=n.getString("LastAnnouncement");
        boolean nextOpen=n.getBoolean("FixtureOpen");
        if(nextOpen!=open && level!=null){startPhase=gatePhase(0);phaseTick=level.getGameTime();}
        open=nextOpen;
        var newState=new FixtureState(design.heading(),design.width(),design.mount(),displayPlacement,open);
        if(!newState.equals(oldState)){outline=null;if(level!=null && level.isClientSide){rebuildModel();FixtureCollisions.update(this);}}
        feed=n.contains("Display")?BoardDesign.JSON.fromJson(n.getString("Display"),BoardFeed.class):BoardFeed.MANUAL;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider p){var n=saveWithoutMetadata(p);n.putString("StationSignData",BoardDesign.JSON.toJson(signData));n.putString("Display",BoardDesign.JSON.toJson(feed));return n;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
