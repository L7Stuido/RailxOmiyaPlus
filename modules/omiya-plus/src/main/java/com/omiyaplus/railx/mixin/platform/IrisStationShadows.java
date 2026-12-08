package com.omiyaplus.railx.mixin.platform;

import com.omiyaplus.railx.platform.client.PlatformRenderer;
import com.omiyaplus.railx.station.client.StationRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Submit the same cached geometry to Iris before its opaque shadow depth is copied. */
@Pseudo
@Mixin(targets="net.irisshaders.iris.shadows.ShadowRenderer",remap=false)
public abstract class IrisStationShadows {
    @Shadow public static Matrix4f MODELVIEW, PROJECTION;
    @Shadow public static Frustum FRUSTUM;
    @Inject(method="copyPreTranslucentDepth",at=@At("HEAD"),require=1)
    private void omiya$stationCasters(CallbackInfo ci){
        var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera().getPosition();
        PlatformRenderer.draw(MODELVIEW,PROJECTION,FRUSTUM,camera);
        StationRenderer.draw(MODELVIEW,PROJECTION,FRUSTUM,camera,mc.getTimer().getGameTimeDeltaPartialTick(false),true);
    }
}
