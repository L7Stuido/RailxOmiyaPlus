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
    static void clear(){
        if(!cache.isEmpty()){
            var textures=Minecraft.getInstance().getTextureManager();
            cache.values().forEach(textures::release);
            cache.clear();
        }
        fittedFaces.clear();
        clamped.clear();
    }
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
            int base=blank.getRGB(x,y)&0xffffff;
            if(base!=old && !(Fixture.stationSign(key) && base==0x1572AA))continue;
            int p=image.getRGB(x,y);
            // Keep antialiased white lettering over the coloured strip.
            float ink=Math.clamp(((p>>>16&255)-(base>>>16))/(float)(255-(base>>>16)),0,1);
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
                    tint(image,bg,k.model,k.slot,k.art.lineColor());
                    if(k.art.band()!=0 && Fixture.stationSign(k.model)){
                        // Only the lower colour band changes direction. The station badge and lettering stay upright.
                        int top=h/2;
                        var pixels=bg.getRGB(0,top,w,h-top,null,0,w);
                        for(int y=top;y<h;y++)for(int x=0;x<w;x++){
                            boolean tipHalf=(x<w/2)==k.slot.endsWith("_north");
                            int from=k.art.band()==1 || tipHalf?w-1-x:x;
                            bg.setRGB(x,y,pixels[(y-top)*w+from]);
                        }
                        g.drawImage(bg,0,0,null);
                    }else g.drawImage(image,0,0,null);
                    var fields=Fixture.mesh(k.model).slots().get(k.slot);
                    paintFields(g,bg,fields,k.art,Fixture.stationSign(k.model));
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
    private static void paintFields(Graphics2D g,BufferedImage background,List<Fixture.Field> fields,Fixture.Art art,boolean station) {
        int w=background.getWidth(),h=background.getHeight();
        var text=new TreeMap<>(art.fields());
        var boxes=new Rectangle[fields.size()];
        for(int i=0;i<fields.size();i++){
            var f=fields.get(i);
            boxes[i]=new Rectangle((int)(w*f.x()),(int)(h*f.y()),Math.max(1,(int)Math.ceil(w*f.w())),Math.max(1,(int)Math.ceil(h*f.h())));
        }
        boolean bottomRow=station && fields.size()==9 && text.keySet().stream().anyMatch(i->i>=6);
        if(bottomRow)for(int i=6;i<=8;i++)text.putIfAbsent(i,fields.get(i).text());
        // Erase all old glyphs before drawing any new ones. Adjacent template fields overlap.
        for(int i:text.keySet()){
            var layer=(Graphics2D)g.create();
            try{
                var transform=java.awt.geom.AffineTransform.getRotateInstance(Math.toRadians(fields.get(i).rotate()),w*.5,h*.5);
                layer.clip(transform.createTransformedShape(boxes[i]));
                layer.setComposite(AlphaComposite.Src);
                layer.drawImage(background,0,0,null);
            }finally{layer.dispose();}
        }
        if(bottomRow){
            int mid=boxes[7].x+boxes[7].width/2;
            var centerFont=font(art,7,text.get(7),boxes[7].height,fields.get(7));
            var ink=text.get(7).isBlank()?0:SignFonts.layout(g,text.get(7),centerFont).getBounds().getWidth();
            int half=(int)Math.ceil(Math.min(boxes[7].width/2d,ink/2+3));
            int left=boxes[6].x<boxes[8].x?6:8, right=left==6?8:6;
            int rightEdge=boxes[right].x+boxes[right].width;
            boxes[left].width=mid-half-2-boxes[left].x;
            boxes[7].x=mid-half;boxes[7].width=2*half;
            boxes[right].x=mid+half+2;boxes[right].width=rightEdge-boxes[right].x;
        }
        for(var entry:text.entrySet()){
            String value=entry.getValue();
            if(value.isBlank())continue;
            int i=entry.getKey();
            var f=fields.get(i); var box=boxes[i];
            var layer=(Graphics2D)g.create();
            try{
                layer.rotate(Math.toRadians(f.rotate()),w*.5,h*.5);
                var layout=SignFonts.layout(layer,value,font(art,i,value,box.height,f));
                var ink=layout.getBounds();
                if(ink.isEmpty())continue;
                double scale=Math.min(1,Math.min((box.width-2d)/ink.getWidth(),(box.height-2d)/ink.getHeight()));
                double free=box.width-2-ink.getWidth()*scale;
                double x=box.x+1+switch(f.align()){case "right"->free;case "center"->free/2;default->0;};
                layer.translate(x,box.getCenterY()-ink.getHeight()*scale/2);
                layer.scale(scale,scale);
                layer.setColor(Color.decode(f.color()));
                layout.draw(layer,(float)-ink.getX(),(float)-ink.getY());
            }finally{layer.dispose();}
        }
    }
    private static Font font(Fixture.Art art,int i,String text,int height,Fixture.Field field){
        var font=SignFonts.select(text,art.fonts().getOrDefault(i,Fixture.Lettering.AUTO),Font.PLAIN,
            Math.max(1,(int)(height*(field.rotate()!=0?.65:.88))),art.light().contains(i));
        return SignFonts.override(art.typefaces().get(i),font);
    }
    private record FaceSize(Fixture.Face face,float x,float y,float z){}
    private record Corner(org.joml.Vector3f position,float u,float v){}
    private static final Map<FaceSize,List<Corner>> fittedFaces=new LinkedHashMap<>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<FaceSize,List<Corner>> entry){return size()>1024;}
    };
    // These are standalone sign textures. Edge clamping supplies the surrounding colour
    // without submitting zero-area UV quads to Iris's tangent and normal generation.
    private static final Set<AbstractTexture> clamped=Collections.newSetFromMap(new WeakHashMap<>());
    private static void clampFace(ResourceLocation id){
        var texture=Minecraft.getInstance().getTextureManager().getTexture(id);
        if(clamped.add(texture)){
            texture.bind();
            com.mojang.blaze3d.platform.GlStateManager._texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S,org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
            com.mojang.blaze3d.platform.GlStateManager._texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T,org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        }
    }
    private static List<Corner> fitFace(FaceSize size){
        var f=size.face();
        var center=FixtureGeometry.vertex(f,0).lerp(FixtureGeometry.vertex(f,2),.5f);
        var u=FixtureGeometry.vertex(f,1).sub(FixtureGeometry.vertex(f,0));
        var v=FixtureGeometry.vertex(f,3).sub(FixtureGeometry.vertex(f,0));
        var scale=new org.joml.Vector3f(size.x(),size.y(),size.z());
        float limit=0;
        for(int i=0;i<4;i++){
            var unscaled=FixtureGeometry.vertex(f,i).sub(center).div(scale);
            limit=Math.max(limit,2*Math.max(Math.abs(unscaled.dot(u))/u.lengthSquared(),Math.abs(unscaled.dot(v))/v.lengthSquared()));
        }
        var result=new ArrayList<Corner>(4);
        var uv=f.uv();
        for(int i=0;i<4;i++){
            var pos=FixtureGeometry.vertex(f,i);
            var delta=new org.joml.Vector3f(pos).sub(center).mul(scale).mul(limit);
            float x=.5f+delta.dot(u)/u.lengthSquared(),y=.5f+delta.dot(v)/v.lengthSquared();
            result.add(new Corner(pos,uv[0]+x*(uv[2]-uv[0]),uv[3]+y*(uv[1]-uv[3])));
        }
        return result;
    }
    static void draw(BoardEntity board,BoardDesign design,Fixture.Placement placement,PoseStack pose,MultiBufferSource buffers,int light,boolean full){
        String key=board.fixture();var mesh=Fixture.mesh(key);var matrix=Fixture.transform(key,design,placement);
        boolean en=design.bilingual()&&board.getLevel()!=null&&board.getLevel().getGameTime()/100%2==1;
        var feed=design.station().equals(board.design().station())&&design.track().equals(board.design().track())?board.feed():BoardFeed.MANUAL;
        for(var f:mesh.faces()){
            if(!Fixture.visible(f.group(),key,design.mount()))continue;
            String slot=f.slot();boolean live=Fixture.live(slot);var edit=placement.panels().get(slot);
            if(!full&&!live&&edit==null&&!Fixture.movingGatePart(f.group()))continue;
            ResourceLocation tex;
            if(live){
                int panel=slot.startsWith("lcd-")?'c'-slot.charAt(4):-1;
                tex=BoardFaces.face(board.displayDesign(design),board.kind(),feed,false,en,board.getBlockPos(),panel);
            }else tex=edit!=null?edited(new Key(key,slot,edit),board.getBlockPos()):texture(key,slot);
            var type=f.glass()?RenderType.entityTranslucent(tex):RenderType.entityCutoutNoCull(tex);
            var out=buffers.getBuffer(type);var part=Fixture.part(matrix,f.group(),board.gatePhase(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)));
            var n=part.normal(new Matrix3f()).transform(FixtureGeometry.normal(f)).normalize();
            if(placement.resized() && (live||mesh.slots().containsKey(slot))){
                var scale=matrix.getScale(new org.joml.Vector3f());
                var size=new FaceSize(f,scale.x,scale.y,scale.z);
                var patch=fittedFaces.computeIfAbsent(size,FixtureArtwork::fitFace);
                clampFace(tex);
                for(var v:patch){
                    var vertex=part.transformPosition(v.position(),new org.joml.Vector3f());
                    out.addVertex(pose.last(),vertex.x,vertex.y,vertex.z).setColor(-1).setUv(v.u(),v.v())
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(live?LightTexture.FULL_BRIGHT:light).setNormal(pose.last(),n.x,n.y,n.z);
                }
            }else for(int i=0;i<4;i++){
                var vertex=part.transformPosition(FixtureGeometry.vertex(f,i));
                out.addVertex(pose.last(),vertex.x,vertex.y,vertex.z).setColor(-1).setUv(FixtureGeometry.u(f,i),FixtureGeometry.v(f,i))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(live?LightTexture.FULL_BRIGHT:light).setNormal(pose.last(),n.x,n.y,n.z);
            }
        }
    }
}
