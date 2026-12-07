package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class StationModels {
    private static final Map<String,DoorModel> builtins=new ConcurrentHashMap<>();
    private static final Set<String> facilities=ConcurrentHashMap.newKeySet();
    private static final byte[] PREFIX="{\"omiya_station_template\":1,".getBytes(StandardCharsets.UTF_8);
    public static boolean packaged(byte[] bytes){
        return bytes.length>PREFIX.length && Arrays.equals(PREFIX,0,PREFIX.length,bytes,0,PREFIX.length);
    }
    private static final Map<String,Double> widths=new ConcurrentHashMap<>();
    public static double width(String id,double fallback){return widths.getOrDefault(id,fallback);}
    public static void remember(String id,byte[] bytes){
        var doc=com.google.gson.JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
        if(doc.has("omiya_walk_width")){
            double half=doc.get("omiya_walk_width").getAsDouble()/2;
            if(!Double.isFinite(half)||half<.2||half>6)throw new IllegalArgumentException("步行面宽度须在 0.4 至 12 格之间");
            widths.put(id,half);
        }
        facilities.add(id);
    }
    public static boolean isFacility(String id){return facilities.contains(id);}
    public static byte[] pack(byte[] original){
        var doc=com.google.gson.JsonParser.parseString(new String(original,StandardCharsets.UTF_8)).getAsJsonObject();
        doc.remove("omiya_station_template");
        byte[] rest=doc.toString().substring(1).getBytes(StandardCharsets.UTF_8);
        byte[] packed=Arrays.copyOf(PREFIX,PREFIX.length+rest.length);
        System.arraycopy(rest,0,packed,PREFIX.length,rest.length);
        return packed;
    }
    public static DoorModel builtin(String id){
        return builtins.computeIfAbsent(id,key->{
            String file=StationSpan.Kind.valueOf(key.substring(8).toUpperCase(Locale.ROOT)).name().toLowerCase(Locale.ROOT);
            try(var in=StationModels.class.getResourceAsStream("/assets/railxomiyaplus/station/jp_station_"+file+".bbmodel")){
                return DoorModel.parseStation(Objects.requireNonNull(in).readAllBytes());
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        });
    }
    public static boolean mayEdit(ServerPlayer player,BlockPos pos){
        return StationControl.mayEdit(player,pos) || player.mayBuild()&&!player.isSpectator()&&player.canInteractWithBlock(pos,2)&&
            player.level().hasChunkAt(pos)&&player.level().mayInteract(player,pos)&&player.level().getBlockState(pos).getBlock() instanceof PlatformBlock&&AllItems.WRENCH.isIn(player.getMainHandItem());
    }
    public static boolean referenced(ServerLevel level,String hash){
        var data=PlatformData.get(level);
        return data.stations.all().stream().anyMatch(s->s.model().equals(hash))||data.deckModels.containsValue(hash);
    }
}
