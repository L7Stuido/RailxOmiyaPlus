package com.omiyaplus.railx.research;

import com.omiyaplus.railx.board.*;
import com.omiyaplus.railx.board.client.FixtureScreen;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import java.util.*;

final class FixtureWorldCheck {
    static Object field(Object target,String name)throws Exception {
        var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);
    }
    static Object get(Object obj,String name)throws Exception{
        var m=obj.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(obj);
    }
    static double point(Object edge,String end,String xy)throws Exception{return (double)get(get(edge,end),xy);}
    static void button(FixtureScreen ui,String name){
        ui.children().stream().filter(v->v instanceof Button b&&b.getMessage().getString().startsWith(name)).map(Button.class::cast).findFirst().orElseThrow().onPress();
    }
    static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),m->{});}
    static void drag(FixtureScreen ui,int a)throws Exception{
        var edges=(List<?>)field(field(ui,"gizmo"),"edges");
        List<Object> handles=new ArrayList<>();for(var edge:edges)if((int)get(edge,"axis")==a%3)handles.add(edge);
        var edge=handles.get(a<3?0:11);
        double x1=point(edge,"a","x"),y1=point(edge,"a","y"),x2=point(edge,"b","x"),y2=point(edge,"b","y");
        double x=x1*.25+x2*.75,y=y1*.25+y2*.75;
        double dx,dy;
        if(a<3){dx=(x2-x1)*.3;dy=(y2-y1)*.3;}
        else{var goal=handles.get(18);dx=point(goal,"b","x")-x;dy=point(goal,"b","y")-y;}
        int[] axes=(int[])field(ui,"axes");int before=axes[a];
        ui.mouseClicked(x,y,0);ui.mouseDragged(x+dx,y+dy,0,dx,dy);ui.mouseReleased(x+dx,y+dy,0);
        if(axes[a]==before)throw new AssertionError("world axis "+a+" at "+x+","+y+" delta "+dx+","+dy+" actual "+Arrays.toString(axes));
        System.out.println("FIXTURE_WORLD_AXIS "+a+" value="+axes[a]);
    }
    static BlockHitResult cast(Minecraft mc,Vec3 from,Vec3 target){
        var p=mc.player;var home=p.position();float yaw=p.getYRot(),pitch=p.getXRot();
        var d=target.subtract(from);
        try{
            p.setPos(from.x,from.y-p.getEyeHeight(),from.z);
            p.setYRot((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
            p.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
            mc.gameRenderer.pick(1);
            return mc.hitResult instanceof BlockHitResult h?h:null;
        }finally{p.setPos(home);p.setYRot(yaw);p.setXRot(pitch);}
    }
    static void pickModel(Minecraft mc,BoardEntity b){
        var box=Fixture.selection(b.fixture(),b.design()).getFirst();
        var mid=Fixture.local(box).getCenter();
        if(b.fixture().equals("station-post"))mid=mid.add(.9,0,0);
        var transform=Fixture.part(Fixture.transform(b.fixture(),b.design(),b.placement()),box.group(),b.isOpen());
        var center=Vec3.atLowerCornerOf(b.getBlockPos()).add(new Vec3(transform.transformPosition(mid.toVector3f())));
        var hit=cast(mc,center.add(.05,1,.05),center);
        if(hit==null||hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(b.getBlockPos()))
            throw new AssertionError("renderer pick missed "+b.fixture()+" at "+center+" hit "+hit);
        if(b.fixture().equals("station-post") && BlockPos.containing(center).equals(b.getBlockPos()))throw new AssertionError("expected edge outside anchor");
        System.out.println("FIXTURE_MODEL_HIT "+b.fixture());
    }
    static void checkArtworkAspect(Minecraft mc,BoardEntity b)throws Exception{
        var design=b.design();var base=Fixture.transform(b.fixture(),design,b.placement());
        var faces=Class.forName("com.omiyaplus.railx.board.client.BoardFaces").getDeclaredMethod("face",BoardDesign.class,BoardDesign.Kind.class,BoardFeed.class,boolean.class,boolean.class,BlockPos.class,int.class);
        faces.setAccessible(true);
        for(var face:Fixture.mesh(b.fixture()).faces()){
            if(face.slot().equals("body"))continue;
            var xyz=face.xyz();
            var a=base.transformPosition(new org.joml.Vector3f(xyz[0],xyz[1],xyz[2]));
            var h=base.transformPosition(new org.joml.Vector3f(xyz[3],xyz[4],xyz[5]));
            var v=base.transformPosition(new org.joml.Vector3f(xyz[6],xyz[7],xyz[8]));
            var ratio=a.distance(h)/h.distance(v);int width,height;
            if(Fixture.live(face.slot())){
                int panel=face.slot().startsWith("lcd-")?'c'-face.slot().charAt(4):-1;
                var id=(net.minecraft.resources.ResourceLocation)faces.invoke(null,design,b.kind(),b.feed(),false,false,b.getBlockPos(),panel);
                var tex=((net.minecraft.client.renderer.texture.DynamicTexture)mc.getTextureManager().getTexture(id)).getPixels();
                width=tex.getWidth();height=tex.getHeight();
                if(panel<0){
                    boolean lit=false;
                    for(int y=0;y<height && !lit;y+=3)for(int x=0;x<width && !lit;x+=3){
                        int pixel=tex.getPixelRGBA(x,y);
                        if(((pixel>>>8)&255)<110)continue;
                        lit=true;
                        if(pixel!=tex.getPixelRGBA(x+1,y+1)||pixel==tex.getPixelRGBA(x+2,y)||pixel==tex.getPixelRGBA(x,y+2))
                            throw new AssertionError("LED cell pitch");
                    }
                    if(!lit)throw new AssertionError("LED unlit");
                }
            }else{
                var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("railxomiyaplus","textures/fixture/"+b.fixture()+"/"+face.slot()+".png");
                try(var in=mc.getResourceManager().open(id)){var img=javax.imageio.ImageIO.read(in);width=img.getWidth();height=img.getHeight();}
            }
            // Source art dimensions are rounded to the nearest whole pixel.
            if(Math.abs(width-ratio*height)>(ratio+1)*.51+.02)throw new AssertionError("stretched "+b.fixture()+" "+face.slot()+" world="+ratio+" texture="+width+"x"+height);
        }
        if(Fixture.display(b.fixture())){
            var id=(net.minecraft.resources.ResourceLocation)faces.invoke(null,design,BoardDesign.Kind.GUIDE,BoardFeed.MANUAL,false,false,b.getBlockPos(),-1);
            var image=((net.minecraft.client.renderer.texture.DynamicTexture)mc.getTextureManager().getTexture(id)).getPixels();
            if(Math.abs(image.getWidth()-image.getHeight()*(design.width()-.056)/.53)>.51)throw new AssertionError("guide aspect");
        }
    }
    static void importFont(FixtureScreen screen,String file)throws Exception{
        var dir=Minecraft.getInstance().gameDirectory.toPath();
        var path=dir.resolve(file);
        try(var stream=Fixture.class.getResourceAsStream("/assets/railxomiyaplus/sign_fonts/"+file)){
            java.nio.file.Files.copy(Objects.requireNonNull(stream),path,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        screen.onFilesDrop(List.of(path));
    }
    static void font(Minecraft mc)throws Exception{
        var select=Class.forName("com.omiyaplus.railx.board.client.SignFonts").getDeclaredMethod("select",String.class,Fixture.Lettering.class,int.class,int.class);
        select.setAccessible(true);
        var registry=select.getDeclaringClass().getDeclaredField("available");registry.setAccessible(true);
        @SuppressWarnings("unchecked") var available=(Map<String,java.awt.Font>)registry.get(null);
        var backup=new HashMap<>(available);available.clear();
        try{
            var selected=(java.awt.Font)select.invoke(null,"日本語",Fixture.Lettering.JA,0,18);
            if(!selected.getFamily(Locale.ENGLISH).equals("BIZ UDPGothic"))throw new AssertionError(selected);
            var cn=(java.awt.Font)select.invoke(null,"站台",Fixture.Lettering.ZH,0,18);
            if(!cn.getFontName(Locale.ENGLISH).contains("Source Han Sans"))throw new AssertionError(cn);
            System.out.println("BUNDLED_FONT_FALLBACK "+selected.getFontName(Locale.ENGLISH)+" / "+cn.getFontName(Locale.ENGLISH));
        }finally{available.putAll(backup);}
        for(String s:List.of("开往广州南站","さいたま新都心")){
            var f=(java.awt.Font)select.invoke(null,s,Fixture.Lettering.AUTO,0,20);
            var type=select.getDeclaringClass();var chosen=type.getDeclaredMethod("chineseFamily");chosen.setAccessible(true);
            if(s.startsWith("开")){
                var weights=type.getDeclaredMethod("select",String.class,Fixture.Lettering.class,int.class,int.class,boolean.class);weights.setAccessible(true);
                var thin=(java.awt.Font)weights.invoke(null,s,Fixture.Lettering.AUTO,0,20,true);
                if(f.equals(thin))throw new AssertionError("Chinese weight did not change");
                System.out.println("FIXTURE_ZH_WEIGHT "+f+" / "+thin);
            }
            System.out.println("FIXTURE_FONT "+s+" "+f.getFontName(Locale.ENGLISH));
            if(s.startsWith("开")?!f.getFamily(Locale.ENGLISH).startsWith((String)chosen.invoke(null)):!f.getFamily(Locale.ENGLISH).equalsIgnoreCase(available.containsKey("JNR_Font")?"JNR_Font":"BIZ UDPGothic"))throw new AssertionError(s+" resolved font "+f.getFamily(Locale.ENGLISH));
        }
    }
}