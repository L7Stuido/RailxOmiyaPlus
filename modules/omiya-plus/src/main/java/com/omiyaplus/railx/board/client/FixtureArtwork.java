package com.omiyaplus.railx.board.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import com.omiyaplus.railx.board.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.List;

final class FixtureArtwork {
    private record Key(String model,String slot,Fixture.Art art){}
    private static final Map<Key,ResourceLocation> cache=new LinkedHashMap<>(32,.75f,true);
    static void clear(){var textures=Minecraft.getInstance().getTextureManager();cache.values().forEach(textures::release);cache.clear();}
    static ResourceLocation texture(String key,String slot){return ResourceLocation.fromNamespaceAndPath("railxomiyaplus","textures/fixture/"+key+"/"+slot+".png");}
    private static BufferedImage read(String key,String slot)throws IOException{
        try(var in=Minecraft.getInstance().getResourceManager().open(texture(key,slot))){return ImageIO.read(in);}
    }
    static String stripe(String key,String slot){
        if(slot.startsWith("station_"))return "217448";
        if(slot.startsWith("platform_") || slot.startsWith("led-head_"))return "1572AA";
        return "";
    }
    private static void tint(BufferedImage image,BufferedImage blank,String key,String slot,String hex){
        String original=stripe(key,slot);
        if(original.isEmpty()||hex.isEmpty())return;
        int old=Integer.parseInt(original,16),color=Integer.parseInt(hex,16);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
            if((blank.getRGB(x,y)&0xffffff)!=old)continue;
            int p=image.getRGB(x,y);
            // Keep antialiased white lettering over the coloured strip.
            float ink=Math.clamp(((p>>>16&255)-(old>>>16))/(float)(255-(old>>>16)),0,1);
            int rgb=0;
            for(int shift=0;shift<=16;shift+=8){
                int channel=(color>>>shift)&255;
                rgb|=Math.round(channel+(255-channel)*ink)<<shift;
            }
            image.setRGB(x,y,(p&0xff000000)|rgb);
            blank.setRGB(x,y,0xff000000|color);
        }
    }
    private static ResourceLocation edited(Key k,BlockPos pos){
        var known=cache.get(k);if(known!=null)return known;
        try{
            var image=read(k.model,k.slot);int w=image.getWidth(),h=image.getHeight();
            var output=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            var g=output.createGraphics();g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            try{
                if(k.art.image().isEmpty()){
                    var bg=read(k.model,k.slot+"_blank");
                    tint(image,bg,k.model,k.slot,k.art.lineColor());g.drawImage(image,0,0,null);
                    var fields=Fixture.mesh(k.model).slots().get(k.slot);
                    for(var entry:k.art.fields().entrySet()){
                        var f=fields.get(entry.getKey());
                        int x=(int)(w*f.x()),y=(int)(h*f.y()),width=Math.max(1,(int)Math.ceil(w*f.w())),height=Math.max(1,(int)Math.ceil(h*f.h()));
                        var layer=(Graphics2D)g.create();
                        try{
                            var transform=java.awt.geom.AffineTransform.getRotateInstance(Math.toRadians(f.rotate()),w*.5,h*.5);
                            layer.clip(transform.createTransformedShape(new Rectangle(x,y,width,height)));
                            layer.setComposite(AlphaComposite.Src);
                            layer.drawImage(bg,0,0,null);
                            layer.setComposite(AlphaComposite.SrcOver);
                            layer.transform(transform);
                            String text=entry.getValue();
                            Font font=SignFonts.select(text,k.art.fonts().getOrDefault(entry.getKey(),Fixture.Lettering.AUTO),Font.PLAIN,Math.max(1,(int)(height*(f.rotate()!=0?.65:.88))),k.art.light().contains(entry.getKey()));
                            font=SignFonts.override(k.art.typefaces().get(entry.getKey()),font);
                            int measured=layer.getFontMetrics(font).stringWidth(text);
                            if(measured>width)font=font.deriveFont(Math.max(1f,(float)width*font.getSize()/measured));
                            layer.setFont(font);var metrics=layer.getFontMetrics();int spare=width-metrics.stringWidth(text);
                            layer.setColor(Color.decode(f.color()));if(!text.isEmpty())SignFonts.draw(layer,text,x+(f.align().equals("right")?spare:f.align().equals("center")?spare/2:0),y+(height-metrics.getHeight())/2+metrics.getAscent());
                        }finally{layer.dispose();}
                    }
                }else{
                    var icon=BoardFaces.icon(k.art.image(),pos);if(icon==null)return texture(k.model,k.slot);
                    double scale=Math.min(w/(double)icon.getWidth(),h/(double)icon.getHeight());int iw=(int)Math.round(icon.getWidth()*scale),ih=(int)Math.round(icon.getHeight()*scale);
                    g.drawImage(icon,(w-iw)/2,(h-ih)/2,iw,ih,null);
                }
            }finally{g.dispose();}
            var pixels=new NativeImage(w,h,false);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=output.getRGB(x,y);pixels.setPixelRGBA(x,y,c&0xff00ff00|(c>>>16)&255|(c&255)<<16);}
            var tm=Minecraft.getInstance().getTextureManager();var id=tm.register("omiya_fixture",new DynamicTexture(pixels));
            cache.put(k,id);if(cache.size()>256){var it=cache.values().iterator();tm.release(it.next());it.remove();}return id;
        }catch(IOException e){return texture(k.model,k.slot);}
    }
    static void draw(BoardEntity board,BoardDesign design,Fixture.Placement placement,PoseStack pose,MultiBufferSource buffers,int light,boolean full){
        String key=board.fixture();var mesh=Fixture.mesh(key);var matrix=Fixture.transform(key,design,placement);
        boolean en=design.bilingual()&&board.getLevel()!=null&&board.getLevel().getGameTime()/100%2==1;
        var feed=design.station().equals(board.design().station())&&design.track().equals(board.design().track())?board.feed():BoardFeed.MANUAL;
        for(var f:mesh.faces()){
            if(!Fixture.visible(f.group(),key,design.mount()))continue;
            String slot=f.slot();boolean live=Fixture.live(slot);var edit=placement.panels().get(slot);
            if(!full&&!live&&edit==null)continue;
            ResourceLocation tex;
            if(live){
                int panel=slot.startsWith("lcd-")?'c'-slot.charAt(4):-1;
                boolean sample=design.displayFonts().isEmpty() && design.manual().isEmpty() && design.station().isEmpty() && feed.rows().isEmpty() && feed.notice().isBlank();
                tex=sample?texture(key,slot):BoardFaces.face(design,board.kind(),feed,false,en,board.getBlockPos(),panel);
            }else tex=edit!=null?edited(new Key(key,slot,edit),board.getBlockPos()):texture(key,slot);
            var type=f.glass()?RenderType.entityTranslucent(tex):RenderType.entityCutoutNoCull(tex);
            var out=buffers.getBuffer(type);var part=Fixture.part(matrix,f.group(),board.isOpen());
            var n=part.normal(new Matrix3f()).transform(FixtureGeometry.normal(f)).normalize();
            for(int i=0;i<4;i++){
                var vertex=part.transformPosition(FixtureGeometry.vertex(f,i));
                out.addVertex(pose.last(),vertex.x,vertex.y,vertex.z).setColor(-1).setUv(FixtureGeometry.u(f,i),FixtureGeometry.v(f,i))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(live?LightTexture.FULL_BRIGHT:light).setNormal(pose.last(),n.x,n.y,n.z);
            }
        }
    }
}