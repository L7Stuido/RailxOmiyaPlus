package com.omiyaplus.railx.research;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="omiyatrackchecks", value=Dist.CLIENT)
public final class TeleportYardChecks {
    private static final Vec3 DEPARTURE = new Vec3(1365.598, -51.458, -1351.916);
    private static final Vec3 YARD = new Vec3(2.5, -59.5, 122.5);
    private static int ticks, leg, settled;
    private static boolean travelling;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("omiya.teleportChecks")) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        mc.options.pauseOnLostFocus = false;
        if (++ticks < 100) return;
        if (leg == 6) {
            checkCompileCallback();
            System.out.println("TP34_PASS six arrivals including three station visits");
            mc.stop();
            leg++;
            return;
        }
        if (leg > 6) return;
        var destination = leg % 2 == 0 ? DEPARTURE : YARD;
        if (!travelling) {
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(id);
                player.teleportTo(player.serverLevel(), destination.x, destination.y, destination.z, player.getYRot(), player.getXRot());
            });
            travelling = true;
            settled = 0;
            System.out.println("TP34_REQUEST "+leg+" "+destination);
            return;
        }
        if (mc.player.position().distanceToSqr(destination) < 64 && mc.level.hasChunkAt(mc.player.blockPosition())) {
            if (++settled >= 160) {
                System.out.println("TP34_ARRIVAL "+leg+" position="+mc.player.position()+" ticks="+settled);
                leg++;
                travelling = false;
            }
        } else settled = 0;
    }

    private static void checkCompileCallback() throws Exception {
        var owner = Class.forName("team.creative.littletiles.client.render.mc.RenderChunkExtender");
        var pipeline = Class.forName("team.creative.littletiles.client.render.cache.pipeline.LittleRenderPipelineType");
        var finish = pipeline.getMethod("beforeCompileEnds",owner,Function.class,Function.class);
        finish.invoke(null,null,null,null);
        var called = new AtomicInteger();
        var section = Proxy.newProxyInstance(owner.getClassLoader(), new Class<?>[]{owner}, (proxy, method, args) -> {
            if (!method.getName().equals("beforeCompileEnds")) throw new AssertionError(method);
            called.incrementAndGet();
            return null;
        });
        finish.invoke(null,section,null,null);
        if (called.get()!=1) throw new AssertionError("Live section upload callback");
        System.out.println("TP34_LT_CALLBACK_PASS null section and live section");
    }
}
