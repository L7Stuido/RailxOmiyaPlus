package com.omiyaplus.railx.research;

import com.omiyaplus.railx.board.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class PassengerBoardLoadCheck {
    private static final int COUNT=384;
    private static final long[] frames=new long[COUNT];
    private static final boolean FIXTURES=Boolean.getBoolean("omiya.fixtureLoad");
    private static final boolean ENABLED=FIXTURES||Boolean.getBoolean("omiya.boardsLoad");
    private static int phase,ticks,index;
    private static long before;
    private static volatile boolean ready;
    private static void scene(ServerPlayer player,boolean populated){
        var l=player.serverLevel();
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(l,96,178,106,180,0);
        if(FIXTURES){
            var entries=new ArrayList<>(BoardContent.FIXTURES);entries.add(BoardContent.PLATFORM);entries.add(BoardContent.CONCOURSE);
            for(int row=0;row<6;row++)for(int col=0;col<10;col++)for(int tier=0;tier<2;tier++){
                int index=tier*60+row*10+col;var pos=new BlockPos(77+col*4,171+tier*3,57+row*4);
                if(!populated){l.removeBlock(pos,false);continue;}
                var entry=entries.get(index%entries.size());l.setBlockAndUpdate(pos,entry.block().get().defaultBlockState());
            }
            player.teleportTo(l,96,183,102,180,16);
        }else if(populated){
            int idx=0;
            for(int row=0;row<10;row++)for(int col=0;col<12;col++){
                var pos=new BlockPos(79+col*3,174+row,80);
                int variant=idx++%3;
                var item=List.of(BoardContent.GUIDE,BoardContent.PLATFORM,BoardContent.CONCOURSE).get(variant);
                l.setBlockAndUpdate(pos,item.block().get().defaultBlockState());
                var b=(BoardEntity)l.getBlockEntity(pos);var d=b.design();
                b.edit(new BoardDesign(0,3,d.mount(),d.front(),d.back(),"","",List.of(new BoardDesign.Row("08:12","快速","東京","Tokyo","2番線",10)),true));
            }
        }
        ready=true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(!ENABLED||mc.player==null||mc.getSingleplayerServer()==null)return;
        mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        if(phase==0||phase==2){
            boolean load=phase==2;phase++;ticks=0;index=0;before=0;ready=false;
            var id=mc.player.getUUID();var server=mc.getSingleplayerServer();server.execute(()->scene(server.getPlayerList().getPlayer(id),load));
        }
        if(ready)ticks++;
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){
        if(!ENABLED||!ready||ticks<100||phase!=1&&phase!=3)return;
        long now=System.nanoTime();if(before!=0)frames[index++]=now-before;before=now;
        if(index<COUNT)return;
        Arrays.sort(frames);
        System.out.printf(Locale.ROOT,"PASSENGER_LOAD n=%d frames=%d p50=%.3f p95=%.3f p99=%.3f ms%n",
            phase==1?0:120,COUNT,frames[COUNT/2]/1e6,frames[(int)(COUNT*.95)]/1e6,frames[(int)(COUNT*.99)]/1e6);
        ready=false;phase++;
        if(phase==4){System.out.println("PASSENGER_LOAD_PASS");Minecraft.getInstance().stop();}
    }
}
