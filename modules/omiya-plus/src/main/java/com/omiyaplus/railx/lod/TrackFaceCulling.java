package com.omiyaplus.railx.lod;

import com.omiyaplus.railx.config.TrackLodConfig;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Iris shadow views use the sun position; leave their normal GPU culling in control. */
public final class TrackFaceCulling {
    private static final MethodHandle SHADOW = resolve();
    private static MethodHandle resolve() {
        try {
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance=api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().findVirtual(api,"isRenderingShadowPass",MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (ClassNotFoundException absent) {
            return MethodHandles.constant(boolean.class,false);
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return MethodHandles.constant(boolean.class,true);
        }
    }
    public static boolean active() {
        return TrackLodConfig.CULL.get() && !shadowPass();
    }
    public static boolean shadowPass() {
        try { return (boolean)SHADOW.invokeExact(); }
        catch (Throwable unavailable) { return true; }
    }
    private TrackFaceCulling() {}
}
