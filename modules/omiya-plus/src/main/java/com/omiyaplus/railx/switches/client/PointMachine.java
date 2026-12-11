package com.omiyaplus.railx.switches.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A rigid gearbox and a transverse slide driven by the existing blade animation. */
final class PointMachine {
    enum GaugeModels {
        STANDARD(""), NARROW("_narrow"), WIDE("_wide");
        final ModelResourceLocation bed, slide;

        GaugeModels(String suffix) {
            bed = model("bed" + suffix);
            slide = model("slide" + suffix);
        }

        static GaugeModels forTrack(double halfGauge) {
            if (halfGauge == TrackGauge.NARROW_HALF) return NARROW;
            if (halfGauge == TrackGauge.WIDE_HALF) return WIDE;
            return STANDARD;
        }
    }
    private final BladeMesh bed = new BladeMesh(), slide = new BladeMesh();

    private static ModelResourceLocation model(String part) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("railxomiyaplus", "block/point_machine_" + part));
    }

    static double station(BladePath path,com.omiyaplus.railx.switches.GuardPlan.Machine machine){
        return Math.clamp(path.start+Math.min(.45,path.length*.15)+machine.offset()*.25,0,path.route.length);
    }
    static List<Vec3> plan(TurnoutBinding binding,com.omiyaplus.railx.switches.GuardPlan.Machine machine){
        var path=binding.paths[binding.sharedLead(1)?1:0];var frame=path.route.at(station(path,machine));
        Vec3 side=frame.right().scale(machine.opposite()?path.side:-path.side);
        return List.of(frame.center().subtract(side.scale(path.route.gaugeHalf)),frame.center().add(side.scale(path.route.gaugeHalf+.5)));
    }

    PointMachine(TurnoutBinding binding) { this(binding,com.omiyaplus.railx.switches.GuardPlan.ORIGINAL_MACHINES.getFirst()); }
    PointMachine(TurnoutBinding binding,com.omiyaplus.railx.switches.GuardPlan.Machine machine) {
        BladePath path = binding.paths[binding.sharedLead(1) ? 1 : 0];
        double station = station(path,machine);
        var frame = path.route.at(station);
        Vec3 lateral = frame.right().scale(machine.opposite()?path.side:-path.side);
        Vec3 forward = lateral.cross(frame.up()).normalize();
        Vec3 origin=frame.center();
        Vec3 foot=plan(binding,machine).getLast();
        var level=Minecraft.getInstance().level;
        if(level!=null){
            var hit=level.clip(new net.minecraft.world.level.ClipContext(foot.add(0,.5,0),foot.add(0,-.01,0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
            // The bed spans the track bearers. Ground below the outer end of
            // the gearbox cannot pull the slide down through the running rails.
            if(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)
                origin=origin.add(0,Math.max(0,hit.getLocation().y-foot.y),0);
        }
        var motion = path.motion(path.route.rail(station, path.side));
        Vec3 travel = motion.openDirection().scale(path.throwDistance);
        Vec3 slideOrigin = origin;
        if (path == binding.paths[1]) {
            slideOrigin = slideOrigin.add(travel);
            travel = travel.scale(-1);
        }
        var models = GaugeModels.forTrack(path.route.gaugeHalf);
        build(models.bed, bed, origin, lateral, frame.up(), forward, Vec3.ZERO);
        build(models.slide, slide, slideOrigin, lateral, frame.up(), forward, travel);
    }

    private static void build(ModelResourceLocation id, BladeMesh mesh, Vec3 origin, Vec3 lateral,
                              Vec3 up, Vec3 forward, Vec3 travel) {
        var manager = Minecraft.getInstance().getModelManager();
        var model = manager.getModel(id);
        if (model == manager.getMissingModel()) return;
        for (var quad : BladeMesh.quads(model, null)) {
            var rest = new ArrayList<BladeMesh.Vertex>(4);
            for (var v : BladeMesh.read(quad, null, Vec3.ZERO)) {
                // The baked partials use half scale to fit Java model element bounds.
                Vec3 p = v.position().scale(2);
                Vec3 world = origin.add(lateral.scale(p.x)).add(up.scale(p.y)).add(forward.scale(p.z));
                rest.add(new BladeMesh.Vertex(world, v.data(), v.texture()));
            }
            if (travel.lengthSqr() == 0) mesh.addStatic(rest);
            else {
                List<BladeMesh.Vertex> thrown = rest.stream()
                    .map(v -> new BladeMesh.Vertex(v.position().add(travel), v.data(), v.texture())).toList();
                mesh.addMorph(rest, thrown);
            }
        }
    }

    void render(TurnoutBuffers frame, double progress) {
        frame.pose(bed,0,true);
        frame.pose(slide,progress,progress==0 || progress==1);
    }

    void retain(java.util.Set<BladeMesh> meshes) {
        meshes.add(bed);
        meshes.add(slide);
    }
}
