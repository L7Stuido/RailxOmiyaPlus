package com.omiyaplus.railx.platform.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Local mesh -> camera-relative world -> camera rotation. Subtract doubles before casting. */
public final class PlatformRenderTransform {
    private PlatformRenderTransform() {}
    public static Matrix4f modelView(Matrix4f view, Vec3 origin, Vec3 camera) {
        return new Matrix4f(view).mul(cameraRelative(origin,camera));
    }
    /** Batched RenderType buffers already apply RenderSystem's view in BufferUploader. */
    public static Matrix4f cameraRelative(Vec3 origin, Vec3 camera) {
        Vec3 relative = origin.subtract(camera);
        return new Matrix4f().translation((float)relative.x, (float)relative.y, (float)relative.z);
    }
}
