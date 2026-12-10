package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.*;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.*;
import java.lang.Math;
import java.util.*;
import java.util.function.Function;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class FixtureGeometry extends SimpleUnbakedGeometry<FixtureGeometry>{
    private final String key;
    private final boolean item;
    private final boolean glassLayer;
    private FixtureGeometry(String key,boolean item,boolean glassLayer){this.key=key;this.item=item;this.glassLayer=glassLayer;}
    @SubscribeEvent public static void loaders(ModelEvent.RegisterGeometryLoaders e){
        e.register(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","jr_fixture"),
            (IGeometryLoader<FixtureGeometry>)(json,c)->new FixtureGeometry(json.get("fixture").getAsString(),json.has("item"),json.has("glass")));
    }
    static Vector3f vertex(Fixture.Face f,int i){var a=f.xyz();return new Vector3f(a[3*i],a[3*i+1],a[3*i+2]);}
    static float u(Fixture.Face f,int i){return f.uv()[i==0||i==3?0:2];}
    static float v(Fixture.Face f,int i){return f.uv()[i<2?3:1];}
    static Vector3f normal(Fixture.Face f){return vertex(f,1).sub(vertex(f,0)).cross(vertex(f,2).sub(vertex(f,0))).normalize();}
    private static BakedQuad quad(Fixture.Face face,Matrix4f matrix,TextureAtlasSprite sprite){
        var b=new QuadBakingVertexConsumer();b.setSprite(sprite);b.setShade(true);
        var normal=matrix.normal(new Matrix3f()).transform(normal(face)).normalize();
        b.setDirection(Direction.getNearest(normal.x,normal.y,normal.z));
        for(int i=0;i<4;i++){
            var pos=matrix.transformPosition(vertex(face,i));
            b.addVertex(pos.x,pos.y,pos.z).setColor(-1).setNormal(normal.x,normal.y,normal.z)
                .setUv(sprite.getU(u(face,i)),sprite.getV(v(face,i)));
        }
        return b.bakeQuad();
    }
    @Override protected void addQuads(IGeometryBakingContext context,IModelBuilder<?> builder,ModelBaker baker,Function<Material,TextureAtlasSprite> sprites,ModelState modelState){
        if(!item)return;
        var mesh=Fixture.mesh(key);var min=new Vector3f(Float.POSITIVE_INFINITY);var max=new Vector3f(Float.NEGATIVE_INFINITY);
        for(var b:mesh.boxes()){min.min(new Vector3f(b.lo()));max.max(new Vector3f(b.hi()));}
        var size=new Vector3f(max).sub(min);
        var center=new Vector3f(max).add(min).mul(.5f);
        var matrix=new Matrix4f().translation(.5f,.5f,.5f).scale(.96f/Math.max(size.x,Math.max(size.y,size.z))).translate(-center.x,-center.y,-center.z);
        for(var face:mesh.faces())if(face.glass()==glassLayer&&Fixture.visible(face.group(),key,BoardDesign.Mount.HANGING))builder.addUnculledFace(quad(face,matrix,sprites.apply(context.getMaterial(face.slot()))));
    }
    @Override public BakedModel bake(IGeometryBakingContext context,ModelBaker baker,Function<Material,TextureAtlasSprite> sprites,ModelState state,ItemOverrides overrides){
        var original=super.bake(context,baker,sprites,state,overrides);if(item)return original;
        var textures=new HashMap<String,TextureAtlasSprite>();
        for(var f:Fixture.mesh(key).faces())textures.computeIfAbsent(f.slot(),s->sprites.apply(context.getMaterial(s)));
        return new Placed(original,key,textures);
    }
    private record Layers(List<BakedQuad> body,List<BakedQuad> glass){}
    private static final class Placed extends BakedModelWrapper<BakedModel>{
        private final String key;
        private final Map<String,TextureAtlasSprite> textures;
        private final Map<FixtureState,Layers> cache=new LinkedHashMap<>(16,.75f,true);
        Placed(BakedModel original,String key,Map<String,TextureAtlasSprite> textures){super(original);this.key=key;this.textures=textures;}
        @Override public ModelData getModelData(net.minecraft.world.level.BlockAndTintGetter world,net.minecraft.core.BlockPos pos,BlockState state,ModelData data){
            if(data.has(FixtureState.PROPERTY))return data;
            return world.getBlockEntity(pos) instanceof BoardEntity board ? board.getModelData() : data;
        }
        @Override public ChunkRenderTypeSet getRenderTypes(BlockState state,RandomSource rand,ModelData data){return ChunkRenderTypeSet.of(RenderType.cutout(),RenderType.translucent());}
        @Override public List<BakedQuad> getQuads(BlockState state,Direction side,RandomSource rand,ModelData data,RenderType type){
            if(side!=null)return List.of();var pose=data.get(FixtureState.PROPERTY);if(pose==null || pose.editing()||pose.placement().resized()||!pose.placement().gateModel().isEmpty())return List.of();
            Layers layers;
            synchronized(cache){layers=cache.computeIfAbsent(pose,this::build);if(cache.size()>256)cache.remove(cache.keySet().iterator().next());}
            return type==RenderType.translucent()?layers.glass:layers.body;
        }
        private Layers build(FixtureState p){
            var matrix=Fixture.transform(key,p.heading(),p.width(),p.mount(),p.placement());
            var body=new ArrayList<BakedQuad>();var glass=new ArrayList<BakedQuad>();
            for(var f:Fixture.mesh(key).faces()){
                if(Fixture.movingGatePart(f.group())||!Fixture.visible(f.group(),key,p.mount())||Fixture.live(f.slot())||p.placement().panels().containsKey(f.slot()))continue;
                (f.glass()?glass:body).add(quad(f,Fixture.part(matrix,f.group(),p.open()),textures.get(f.slot())));
            }
            return new Layers(body,glass);
        }
    }
}