package com.omiyaplus.railx.platform.door.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.*;

/** Keep shared local-space normals, but evaluate vanilla diffuse light in world space. */
final class DoorModelLighting {
    private DoorModelLighting(){}
    static Vector3f localLight(Matrix4fc modelPose,Vector3fc worldLight){
        // Door placement and animation are rigid transforms (possibly mirrored).
        // dot(L, M*N) == dot(transpose(M)*L, N); camera rotation is deliberately absent.
        return new Matrix3f(modelPose).transpose().transform(new Vector3f(worldLight));
    }
    private static void transform(Uniform uniform,Matrix4fc modelPose){
        if(uniform==null)return;
        var values=uniform.getFloatBuffer();
        uniform.set(localLight(modelPose,new Vector3f(values.get(0),values.get(1),values.get(2))));
    }
    static void draw(VertexBuffer buffer,Matrix4f modelView,Matrix4f projection,Matrix4fc modelPose,ShaderInstance shader){
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS,modelView,projection,Minecraft.getInstance().getWindow());
        // These uniforms exist on vanilla entity shaders. Iris packs instead transform
        // normals using ModelViewMat / NormalMat, which retain their normal code path.
        transform(shader.LIGHT0_DIRECTION,modelPose);transform(shader.LIGHT1_DIRECTION,modelPose);
        try{shader.apply();buffer.draw();}
        finally{shader.clear();RenderSystem.setupShaderLights(shader);}
    }
}
