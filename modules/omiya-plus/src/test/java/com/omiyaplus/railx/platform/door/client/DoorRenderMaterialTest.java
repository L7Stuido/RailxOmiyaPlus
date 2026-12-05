package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoorRenderMaterialTest {
    @Test void cubePaletteKeepsOrdinaryFrameGlassAndWarningLampSeparate()throws Exception{
        verify(DoorAssets.model("builtin:middle"));
    }
    @Test void genericMeshKeepsSameMaterialsAfterTriangulation()throws Exception{
        try(var in=getClass().getResourceAsStream("/door-mesh-generic.bbmodel")){
            verify(DoorModel.parse(Objects.requireNonNull(in).readAllBytes()));
        }
    }
    private static void verify(DoorModel model)throws Exception{
        assertEquals(1,model.textures.size(),"fixture uses a shared atlas");
        var method=DoorRenderer.class.getDeclaredMethod("compile",DoorModel.class);method.setAccessible(true);
        var batches=(Map<?,?>)method.invoke(null,model);
        int frame=0,glass=0,lamp=0;
        for(var entry:batches.entrySet()){
            Object key=entry.getKey();
            var glowing=key.getClass().getDeclaredMethod("glow");glowing.setAccessible(true);
            var translucent=key.getClass().getDeclaredMethod("translucent");translucent.setAccessible(true);
            if((boolean)glowing.invoke(key))lamp++;else if((boolean)translucent.invoke(key))glass++;else frame++;
            for(var vertex:(List<?>)entry.getValue()){
                var v=(float[])vertex;assertEquals(1,v[5]*v[5]+v[6]*v[6]+v[7]*v[7],.001,"valid surface normal");
            }
        }
        assertTrue(frame>0&&glass>0&&lamp>0,"frame/glass/emission need separate batches even with one texture");
    }
}
