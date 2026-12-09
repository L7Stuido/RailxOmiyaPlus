package com.omiyaplus.railx.station.client;

import java.util.function.Function;
import com.omiyaplus.railx.platform.door.DoorAssets;
import com.omiyaplus.railx.platform.door.client.DoorRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.IModelBuilder;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.SimpleUnbakedGeometry;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Vector3f;

/** Bake the installed template once per resource reload, including rotated parts and their UVs. */
@EventBusSubscriber(modid="railxomiyaplus", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
public final class StationItemGeometry extends SimpleUnbakedGeometry<StationItemGeometry> {
    private final String builtin;
    private final boolean glass;
    private StationItemGeometry(String builtin, boolean glass) { this.builtin=builtin;this.glass=glass; }

    @SubscribeEvent public static void loaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_item"),
            (IGeometryLoader<StationItemGeometry>)(json,context)->new StationItemGeometry(json.get("builtin").getAsString(),json.has("glass")&&json.get("glass").getAsBoolean()));
    }

    @Override protected void addQuads(IGeometryBakingContext owner, IModelBuilder<?> builder, ModelBaker baker,
            Function<Material,TextureAtlasSprite> sprites, ModelState transform) {
        var model=DoorAssets.model(builtin);
        var bounds=model.closedBounds;
        var center=bounds.getCenter().toVector3f();
        float scale=(float)(.96/Math.max(bounds.getXsize(), Math.max(bounds.getYsize(),bounds.getZsize())));
        var poses=model.pose(0);
        var quad=new QuadBakingVertexConsumer();
        quad.setShade(true);
        for(var batch:DoorRenderer.compile(model).entrySet()) {
            var key=batch.getKey();
            if(key.translucent()!=glass)continue;
            var sprite=sprites.apply(owner.getMaterial(key.texture()==0?"particle":"layer"+key.texture()));
            quad.setSprite(sprite);
            var pose=poses[key.bone()];
            var vertices=batch.getValue();
            for(int i=0;i<vertices.size();i++) {
                var vertex=vertices.get(i);
                var pos=pose.transformPosition(new Vector3f(vertex[0],vertex[1],vertex[2])).sub(center).mul(scale).add(.5f,.5f,.5f);
                var normal=pose.transformDirection(new Vector3f(vertex[5],vertex[6],vertex[7])).normalize();
                quad.addVertex(pos.x,pos.y,pos.z).setColor(-1).setNormal(normal.x,normal.y,normal.z)
                    .setUv(sprite.getU(vertex[3]),sprite.getV(vertex[4]));
                if(i%4==3) {
                    quad.setDirection(Direction.getNearest(normal.x,normal.y,normal.z));
                    builder.addUnculledFace(quad.bakeQuad());
                }
            }
        }
    }
}
