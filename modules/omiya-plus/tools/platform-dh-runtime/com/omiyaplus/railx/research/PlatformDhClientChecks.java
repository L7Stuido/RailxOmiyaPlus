package com.omiyaplus.railx.research;

import com.omiyaplus.railx.lod.PlatformLod;
import com.omiyaplus.railx.platform.*;
import com.seibel.distanthorizons.common.util.ProxyUtil_neoforge;
import com.seibel.distanthorizons.common.wrappers.block.ClientBlockStateColorCache_neoforge;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

@net.neoforged.fml.common.EventBusSubscriber(modid="railxomiyaplus",value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class PlatformDhClientChecks {
    static int ticks;static boolean done;
    @net.neoforged.bus.api.SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post e){
        if(done||!Boolean.getBoolean("omiya.platformDhClient"))return;
        var mc=Minecraft.getInstance();org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
        mc.options.pauseOnLostFocus=false;
        if(mc.level==null||mc.player==null||++ticks<60)return;
        try{verify();}catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_PLATFORM_DH_CLIENT_FAIL");}
        finally{done=true;mc.stop();}
    }
    public static void verify()throws Exception{
        var mc=Minecraft.getInstance();int checks=0;
        var wrapped=(IClientLevelWrapper)ProxyUtil_neoforge.getLevelWrapper(mc.level);
        for(int style=0;style<2;style++){
            var state=PlatformLod.material(style);var model=mc.getBlockRenderer().getBlockModel(state);
            var quads=model.getQuads(state,Direction.UP,RandomSource.create(0));
            if(quads.size()!=1||!quads.getFirst().getSprite().contents().name().toString().startsWith("railxomiyaplus:block/platform_slice_"))throw new AssertionError("DH proxy must bake the actual platform surface texture");checks++;
            var cache=new ClientBlockStateColorCache_neoforge(state,wrapped);
            var resolved=cache.getClass().getDeclaredField("isColorResolved");resolved.setAccessible(true);
            var color=cache.getClass().getDeclaredField("baseColor");color.setAccessible(true);
            int argb=color.getInt(cache);
            if(!resolved.getBoolean(cache)||(argb>>>24)==0||argb==0xffff00ff||argb==ClientBlockStateColorCache_neoforge.INVALID_COLOR)throw new AssertionError("DH missing/transparent platform color: "+Integer.toHexString(argb));checks++;
            System.out.println("OMIYA_PLATFORM_DH_COLOR: style="+style+" argb="+Integer.toHexString(argb));
        }
        System.out.println("OMIYA_PLATFORM_DH_CLIENT_PASS: "+checks+" checks; actual baked platform textures and DH color resolution");
    }
}
