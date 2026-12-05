package com.omiyaplus.railx.platform.door.client;

import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class DoorTextureAlphaTest {
    private static DoorTextureAlpha palette()throws Exception{
        var image=new BufferedImage(4,2,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<2;y++)for(int x=0;x<4;x++)image.setRGB(x,y,0xffffffff);
        image.setRGB(2,0,0x70abcdef);image.setRGB(0,1,0x00ffffff);
        var bytes=new ByteArrayOutputStream();ImageIO.write(image,"png",bytes);
        return new DoorTextureAlpha(bytes.toByteArray());
    }
    @Test void paletteGlassDoesNotMakeOpaqueFrameOrBinaryCutoutTranslucent()throws Exception{
        var alpha=palette();assertFalse(alpha.translucent(0,0,.5f,1));
        assertTrue(alpha.translucent(.5f,0,.75f,.5f));
        assertFalse(alpha.translucent(.75f,0,1,1));
        assertFalse(alpha.translucent(0,.5f,.25f,1));
    }
    @Test void mirroredAndDegenerateUvsRespectExactTexelAndExclusiveBorder()throws Exception{
        var alpha=palette();assertFalse(alpha.translucent(.5f,1,0,0));
        assertTrue(alpha.translucent(.75f,.5f,.5f,0));
        assertTrue(alpha.translucent(.5f,0,.5f,0));
        assertFalse(alpha.translucent(.25f,.25f,.25f,.25f));
    }
    @Test void repeatedUvsAreBoundedAndWorkAcrossBothTextureSeams()throws Exception{
        var alpha=palette();assertTrue(alpha.translucent(-.5f,0,-.25f,.5f));
        assertTrue(alpha.translucent(1.5f,1,1.75f,1.5f));
        assertFalse(alpha.translucent(.9f,.9f,1.4f,1.4f));
        assertTrue(alpha.translucent(-100,-100,100,100));
    }
}
