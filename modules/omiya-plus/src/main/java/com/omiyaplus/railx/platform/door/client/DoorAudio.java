package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class DoorAudio {
    private static final Map<UUID,Boolean> TARGETS=new HashMap<>();
    private record Decoded(javax.sound.sampled.AudioFormat format,byte[] pcm){}
    private static final Map<String,Decoded> AUDIO=new LinkedHashMap<>(8,.75f,true);
    private static final Map<UUID,SoundInstance> PLAYING=new HashMap<>();
    private static long lastTick;
    private static int cues;
    public static void clear(){
        var manager=Minecraft.getInstance().getSoundManager();PLAYING.values().forEach(manager::stop);
        TARGETS.clear();PLAYING.clear();synchronized(AUDIO){AUDIO.clear();}
    }
    public static void validate(byte[] bytes)throws IOException{
        decode(DoorAssets.hash(bytes),bytes);
    }
    private static Decoded decode(String hash,byte[] bytes)throws IOException{
        synchronized(AUDIO){var cached=AUDIO.get(hash);if(cached!=null)return cached;}
        int count=0;var out=new ByteArrayOutputStream();Decoded decoded;
        try(var stream=new JOrbisAudioStream(new ByteArrayInputStream(bytes))){
            while(true){var pcm=stream.read(16384);int n=pcm.remaining();count+=n;if(count>12*1024*1024)throw new IOException("Decoded audio too long");if(n==0)break;byte[] block=new byte[n];pcm.get(block);out.write(block);}
            if(count==0)throw new IOException("Empty audio");decoded=new Decoded(stream.getFormat(),out.toByteArray());
        }
        synchronized(AUDIO){AUDIO.put(hash,decoded);while(AUDIO.size()>8||AUDIO.values().stream().mapToInt(a->a.pcm.length).sum()>32*1024*1024)AUDIO.remove(AUDIO.keySet().iterator().next());}
        return decoded;
    }
    public static void changed(DoorGroup group){
        Boolean old=TARGETS.put(group.id,group.powered);if(old==null||old==group.powered)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        long tick=mc.level.getGameTime();if(tick!=lastTick){lastTick=tick;cues=0;}if(cues++>=4)return;
        var nearest=group.doors.stream().min(Comparator.comparingDouble(d->d.origin.distanceToSqr(mc.player.position()))).orElse(null);
        if(nearest==null||nearest.origin.distanceToSqr(mc.player.position())>32*32)return;
        var previous=PLAYING.remove(group.id);if(previous!=null)mc.getSoundManager().stop(previous);
        String hash=group.powered?group.config.openSound():group.config.closeSound();
        if(hash.isEmpty()){
            mc.level.playLocalSound(nearest.origin.x,nearest.origin.y+1,nearest.origin.z,
                group.powered?SoundEvents.IRON_DOOR_OPEN:SoundEvents.IRON_DOOR_CLOSE,SoundSource.BLOCKS,.7f,1,false);return;
        }
        Vec3 location=nearest.origin;boolean target=group.powered;try{DoorAssets.IO.execute(()->{
            try{
                Decoded data;synchronized(AUDIO){data=AUDIO.get(hash);}if(data==null)data=decode(hash,DoorAssets.read(DoorClientAssets.root(),hash));
                Decoded sound=data;mc.execute(()->{if(mc.level==null||!Objects.equals(TARGETS.get(group.id),target))return;var instance=new Imported(hash,location,sound);PLAYING.put(group.id,instance);mc.getSoundManager().play(instance);});
            }catch(Exception ignored){}
        });}catch(RejectedExecutionException ignored){}
    }
    private static final class Imported implements SoundInstance {
        final ResourceLocation id;final Vec3 pos;final Decoded decoded;Sound sound;
        Imported(String hash,Vec3 pos,Decoded decoded){this.id=ResourceLocation.fromNamespaceAndPath("railxomiyaplus","imported/"+hash);this.pos=pos;this.decoded=decoded;}
        public ResourceLocation getLocation(){return id;}
        public WeighedSoundEvents resolve(SoundManager manager){
            var events=new WeighedSoundEvents(id,null);sound=new Sound(id,ConstantFloat.of(1),ConstantFloat.of(1),1,Sound.Type.FILE,true,false,32);events.addSound(sound);return events;
        }
        public Sound getSound(){return sound;}public SoundSource getSource(){return SoundSource.BLOCKS;}
        public boolean isLooping(){return false;}public boolean isRelative(){return false;}public int getDelay(){return 0;}
        public float getVolume(){return .8f;}public float getPitch(){return 1;}public double getX(){return pos.x;}public double getY(){return pos.y+1;}public double getZ(){return pos.z;}
        public Attenuation getAttenuation(){return Attenuation.LINEAR;}
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library,Sound resolved,boolean loop){
            return CompletableFuture.completedFuture(new AudioStream(){
                int offset;
                public javax.sound.sampled.AudioFormat getFormat(){return decoded.format;}
                public java.nio.ByteBuffer read(int size){int n=Math.min(size,decoded.pcm.length-offset);var b=java.nio.ByteBuffer.allocateDirect(n);b.put(decoded.pcm,offset,n).flip();offset+=n;return b;}
                public void close(){}
            });
        }
    }
}

