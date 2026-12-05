package com.omiyaplus.railx.platform.door.client;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.MemoryStack;
import java.nio.IntBuffer;

/** Per-instance lightmap coordinates without copying or uploading shared bone geometry. */
final class DoorLightAttributes implements AutoCloseable {
    private final MemoryStack stack=MemoryStack.stackPush();
    private final IntBuffer[] previous=new IntBuffer[32];
    private final int originalFront=GL11C.glGetInteger(GL11C.GL_FRONT_FACE);
    private int currentFront=originalFront;

    void frontFace(boolean mirrored){
        int next=mirrored?(originalFront==GL11C.GL_CCW?GL11C.GL_CW:GL11C.GL_CCW):originalFront;
        if(next!=currentFront){GL11C.glFrontFace(next);currentFront=next;}
    }

    void set(int attribute,int packed){
        if(attribute<0||attribute>=previous.length)throw new IllegalStateException("Door VBO has no lightmap attribute");
        if(previous[attribute]==null){
            previous[attribute]=stack.mallocInt(4);
            // Generic attribute values are context state, not VAO state. Save once per render pass.
            GL30C.glGetVertexAttribIiv(attribute,GL20C.GL_CURRENT_VERTEX_ATTRIB,previous[attribute]);
        }
        GlStateManager._disableVertexAttribArray(attribute);
        // UV2 is an ivec2 in both vanilla and Iris entity formats; retain block AND sky light.
        GL30C.glVertexAttribI2i(attribute,packed&0xffff,(packed>>>16)&0xffff);
    }

    void restoreArray(int attribute){
        // Only our currently bound door VAO was changed. Leave its layout intact for reuse.
        GlStateManager._enableVertexAttribArray(attribute);
    }

    @Override public void close(){
        try{
            if(currentFront!=originalFront)GL11C.glFrontFace(originalFront);
            for(int i=0;i<previous.length;i++)if(previous[i]!=null)
                GL30C.glVertexAttribI4iv(i,previous[i]);
        }finally{stack.close();}
    }
}
