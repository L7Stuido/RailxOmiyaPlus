package com.omiyaplus.railx.switches.client;

import com.simibubi.create.content.trains.track.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** Repair default-texture OBJ slots using the same material's loaded curve models. */
final class TrackModelMaterials {
    private static final Map<TrackMaterial,Map<String,TextureAtlasSprite>> SPRITES=new IdentityHashMap<>();
    private static final Map<TrackMaterial,Map<BakedQuad,BakedQuad>> QUADS=new IdentityHashMap<>();
    static synchronized void clear(){SPRITES.clear();QUADS.clear();}
    static List<BakedQuad> block(BlockState state,List<BakedQuad> quads){
        if(state==null||!(state.getBlock() instanceof TrackBlock track))return quads;
        return correct(track.getMaterial(),quads);
    }
    static synchronized List<BakedQuad> correct(TrackMaterial material,List<BakedQuad> quads){
        if(!material.id.getNamespace().equals("railways"))return quads;
        var replacements=SPRITES.computeIfAbsent(material,m->{
            Map<String,TextureAtlasSprite> result=new HashMap<>();var holder=m.getModelHolder();
            for(var model:List.of(holder.tie(),holder.leftSegment(),holder.rightSegment()))
                for(var q:BladeMesh.quads(model.get(),null)){
                    var name=q.getSprite().contents().name();String path=name.getPath();
                    if(name.getNamespace().equals("create"))continue;
                    String kind=path.contains("standard_track_crossing")?"standard_track_crossing":
                        path.contains("standard_track_mip")?"standard_track_mip":path.contains("standard_track")?"standard_track":null;
                    if(kind!=null)result.putIfAbsent("create:block/"+kind,q.getSprite());
                }
            return result;});
        if(replacements.isEmpty())return quads;
        var cache=QUADS.computeIfAbsent(material,m->new IdentityHashMap<>());
        return quads.stream().map(q->cache.computeIfAbsent(q,source->{
            var target=replacements.get(source.getSprite().contents().name().toString());
            return target==null?source:retexture(source,target);
        })).toList();
    }
    static BakedQuad retexture(BakedQuad source,TextureAtlasSprite target){
        int[] data=source.getVertices().clone();int stride=data.length/4;var sprite=source.getSprite();
        for(int i=0;i<4;i++){
            float u=(Float.intBitsToFloat(data[i*stride+4])-sprite.getU0())/(sprite.getU1()-sprite.getU0());
            float v=(Float.intBitsToFloat(data[i*stride+5])-sprite.getV0())/(sprite.getV1()-sprite.getV0());
            data[i*stride+4]=Float.floatToRawIntBits(target.getU0()+u*(target.getU1()-target.getU0()));
            data[i*stride+5]=Float.floatToRawIntBits(target.getV0()+v*(target.getV1()-target.getV0()));
        }
        return new BakedQuad(data,source.getTintIndex(),source.getDirection(),target,source.isShade(),source.hasAmbientOcclusion());
    }
}
