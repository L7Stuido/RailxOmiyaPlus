package com.omiyaplus.railx.research;

import com.omiyaplus.railx.switches.client.TurnoutClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class TurnoutViewChecks {
    private static int tick, view;
    private static String checkedNode;
    private static net.minecraft.world.phys.Vec3 fixed, moving;
    private static net.minecraft.world.phys.Vec3 machineCenter;
    private static final int[][] VIEWS={{-61,-53,215,169,29},{-110,-55,298,-143,25},{158,-60,27,-171,17}};
    @SuppressWarnings("unchecked")
    private static void checkMachinePose(Minecraft mc, boolean first) throws Exception {
        var active=TurnoutClient.class.getDeclaredField("active"); active.setAccessible(true);
        var type=com.omiyaplus.railx.switches.client.TurnoutBinding.class;
        var machine=type.getDeclaredField("pointMachines"); machine.setAccessible(true);
        var candidates=(java.util.List<com.omiyaplus.railx.switches.client.TurnoutBinding>)active.get(null);
        var b=candidates.stream().filter(v->!v.crossingOnly && (checkedNode==null || checkedNode.equals(v.nodeId)))
            .filter(v->{try{return machine.get(v) instanceof java.util.List<?> machines && !machines.isEmpty();}catch(IllegalAccessException ex){throw new AssertionError(ex);}})
            .min(java.util.Comparator.comparingDouble(v->v.routes[0].at(v.paths[0].start).center().distanceToSqr(mc.player.position()))).orElseThrow();
        Object m=((java.util.List<?>)machine.get(b)).getFirst();
        var meshType=com.omiyaplus.railx.switches.client.BladeMesh.class;
        var posed=meshType.getDeclaredMethod("posed",double.class); posed.setAccessible(true);
        double target=b.animation.value(1e8);
        if(target!=(first?0:1))throw new AssertionError("Unexpected switch state "+target);
        var points=new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
        for(String name:java.util.List.of("bed","slide")){
            var part=m.getClass().getDeclaredField(name); part.setAccessible(true);
            var polygons=(java.util.List<java.util.List<com.omiyaplus.railx.switches.client.BladeMesh.Vertex>>)posed.invoke(part.get(m),target);
            points.add(polygons.getFirst().getFirst().position());
            if (!first && name.equals("bed")) {
                var vertices = polygons.stream().flatMap(java.util.List::stream).toList();
                machineCenter = vertices.stream().map(com.omiyaplus.railx.switches.client.BladeMesh.Vertex::position)
                    .reduce(net.minecraft.world.phys.Vec3.ZERO, net.minecraft.world.phys.Vec3::add).scale(1d / vertices.size());
            }
        }
        if(first){checkedNode=b.nodeId;fixed=points.getFirst();moving=points.getLast();}
        else {
            double travel=moving.distanceTo(points.getLast());
            if(fixed.distanceTo(points.getFirst())>1e-6 || travel<.05)throw new AssertionError("Point machine travel "+travel);
            System.out.println("POINT_MACHINE_PASS node="+b.nodeId+" travel="+travel+" fixed="+fixed.distanceTo(points.getFirst()));
        }
    }

    // The original save has a primary curve beginning behind camera 1. Before
    // the chunk-load fix its data reached the client but its visual never did.
    private static void checkApproach(Minecraft mc, int tick) throws Exception {
        var owner = new net.minecraft.core.BlockPos(-115, -60, 320);
        var other = new net.minecraft.core.BlockPos(-104, -60, 258);
        var store = com.omiyaplus.railx.lod.TrackLod.class.getDeclaredField("VISUALS");
        store.setAccessible(true);
        int matches = 0;
        for (var visual : ((java.util.Map<?, ?>) store.get(null)).values()) {
            var field = visual.getClass().getDeclaredField("curve");
            field.setAccessible(true);
            var curve = (com.simibubi.create.content.trains.track.BezierConnection) field.get(visual);
            if (curve.bePositions.getFirst().equals(owner) && curve.bePositions.getSecond().equals(other)) {
                if (curve.getSegmentCount() != 125) throw new AssertionError("Unexpected curve geometry");
                matches++;
            }
        }
        System.out.println("APPROACH_CHECK tick=" + tick + " owners=" + matches);
        if (!legacy && matches != 1) throw new AssertionError("Expected one visual for " + owner + " -> " + other);
        Screenshot.grab(mc.gameDirectory, "approach-" + tick + ".png", mc.getMainRenderTarget(), c -> {});
    }
    private static final boolean legacy = java.util.Arrays.stream(com.omiyaplus.railx.config.TurnoutConfig.class.getFields()).noneMatch(f->f.getName().equals("SHOW_POINT_MACHINES"));
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!"v35".equals(System.getProperty("omiya.trackBench"))) return;
        var mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if(mc.level==null || mc.player==null || server==null || view>=VIEWS.length) return;
        mc.options.pauseOnLostFocus=false;
        if (++tick==1) {
            var v=VIEWS[view];
            var id=mc.player.getUUID();
            server.execute(()->{var p=server.getPlayerList().getPlayer(id); var level=p.serverLevel();
                level.setDayTime(6000); p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(level,v[0]+.5,v[1],v[2]+.5,v[3],v[4]);});
            mc.options.hideGui=true;
        }
        if (view < 2 && tick == 170) {
            mc.levelRenderer.allChanged();
            System.out.println("TURNOUT_CHUNK_RELOAD view=" + view);
        }
        if (view==1 && (tick==115 || tick==155 || tick==225 || tick==295)) checkApproach(mc,tick);
        if (tick==120 || tick==200 || tick==240 || tick==280) {
            int range=(tick==120 || tick==240)?8:2048;
            com.omiyaplus.railx.config.TrackLodConfig.SLEEPERS.set(range);
            com.omiyaplus.railx.config.TrackLodConfig.RAILS.set(range);
        }
        if (!legacy && view==2 && tick==300) {
            com.omiyaplus.railx.config.TurnoutConfig.SHOW_POINT_MACHINES.set(false);
        }
        if (!legacy && view==2 && tick==320) {
            Screenshot.grab(mc.gameDirectory,"points-hidden.png",mc.getMainRenderTarget(),c->{});
            com.omiyaplus.railx.config.TurnoutConfig.SHOW_POINT_MACHINES.set(true);
        }
        if (!legacy && view==2 && (tick==340 || tick==380)) {
            var field=TurnoutClient.class.getDeclaredField("active");
            field.setAccessible(true);
            var states=new java.util.HashMap<String,com.omiyaplus.railx.switches.TurnoutState>();
            for (var b:(java.util.List<com.omiyaplus.railx.switches.client.TurnoutBinding>)field.get(null)) {
                if(!b.crossingOnly && b.routes[0].at(0).center().distanceTo(mc.player.position())<35)
                    states.put(b.nodeId,new com.omiyaplus.railx.switches.TurnoutState("",java.util.List.of(tick==340?b.firstEdgeId:b.secondEdgeId),java.util.List.of(),""));
            }
            var revision=com.omiyaplus.railx.switches.TurnoutStateInbox.get().revision()+1;
            com.omiyaplus.railx.switches.TurnoutStateInbox.receive(mc.level.dimension().location().toString(),revision,0,1,states);
        }
        if (!legacy && view==2 && (tick==360 || tick==400)) {
            checkMachinePose(mc, tick==360);
            Screenshot.grab(mc.gameDirectory,"points-"+tick+".png",mc.getMainRenderTarget(),c->{});
        }
        if (!legacy && view == 2 && tick == 421) {
            var eye = machineCenter.add(-1.25, 1.35, -1.45);
            var ray = machineCenter.subtract(eye);
            var id = mc.player.getUUID();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(id);
                p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z,
                    (float)Math.toDegrees(Math.atan2(-ray.x, ray.z)),
                    (float)Math.toDegrees(-Math.atan2(ray.y, ray.horizontalDistance())));
            });
        }
        if (!legacy && view == 2 && tick == 450) {
            var texture = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("railxomiyaplus", "textures/block/point_machine.png");
            System.out.println("MACHINE_TEXTURE pack=" + mc.getResourceManager().getResourceOrThrow(texture).sourcePackId());
            Screenshot.grab(mc.gameDirectory, "machine-close.png", mc.getMainRenderTarget(), c -> {});
            mc.stop();
            view++;
            return;
        }
        if(tick>=(view==2?420:300) && tick%40==20) {
            var active=TurnoutClient.class.getDeclaredField("active"); active.setAccessible(true);
            int count=((java.util.List<?>)active.get(null)).size();
            System.out.println("TURNOUT_VIEW "+view+" tick="+tick+" active="+count);
            if(count==0 && tick<650) return;
            if (view==2) {
                var list=(java.util.List<com.omiyaplus.railx.switches.client.TurnoutBinding>)active.get(null);
                for (var b:list) if(!b.crossingOnly && b.routes[0].at(0).center().distanceTo(mc.player.position())<35) {
                    for (var path:b.paths) {
                        var tip=path.route.rail(path.start,path.side);
                        var heel=path.route.rail(path.start+path.length,path.side);
                        System.out.println("TIP35 "+b.nodeId+" toe="+tip+" heel="+heel+" rest="+path.motion(tip).closed()+" throw="+path.motion(tip).openDirection()+" state="+b.animation.value(1e8));
                    }
                }
            }
            Screenshot.grab(mc.gameDirectory,"view-"+view+".png",mc.getMainRenderTarget(),c->System.out.println(c.getString()));
            if (!legacy && view == 2) return;
            tick=0;
            if(++view==VIEWS.length) mc.stop();
        }
    }
}
