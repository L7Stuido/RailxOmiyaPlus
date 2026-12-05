package com.omiyaplus.railx.research;

import com.google.common.collect.SetMultimap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import java.util.*;
import static com.omiyaplus.railx.research.SlipRuntimeChecks.require;

/** Runtime-only checks: destination mutation, fallback, real cache cells and removal. */
final class SimurailCacheRuntimeChecks {
    @SuppressWarnings("unchecked")
    static void check(Class<?> cache,Object instance)throws Exception{
        var fields=cache.getDeclaredField("curveToChunk");fields.setAccessible(true);
        var cells=(SetMultimap<BezierConnection,Vec3i>)fields.get(instance);
        var inverseField=cache.getDeclaredField("chunkToCurve");inverseField.setAccessible(true);
        var inverse=(SetMultimap<Vec3i,BezierConnection>)inverseField.get(instance);
        var add=cache.getMethod("addCurve",BezierConnection.class);var remove=cache.getMethod("removeCurve",BezierConnection.class);
        var vector=Arrays.stream(cache.getDeclaredMethods()).filter(m->m.getName().contains("omiya$boundsVector")).findFirst().orElseThrow();vector.setAccessible(true);
        var from=new Vec3(-48,70,-4);var to=new Vec3(48,70,-4);var up=new Vec3(0,1,0);var forward=new Vec3(1,0,0);
        var curve=new BezierConnection(Couple.create(BlockPos.containing(from),BlockPos.containing(to)),Couple.create(from,to),
            Couple.create(forward,forward.scale(-1)),Couple.create(up,up),true,false,TrackMaterial.ANDESITE);
        List<Vec3> points=new ArrayList<>(),tangents=new ArrayList<>();
        for(int i=0;i<=256;i++){double t=i/256d;points.add(from.lerp(to,t).add(0,0,40*Math.sin(Math.PI*t)));tangents.add(new Vec3(96,0,40*Math.PI*Math.cos(Math.PI*t)).normalize());}
        var slip=new SlipCurve(points,tangents,up,10,4,90);
        require(SlipRegistry.curve(curve)==null,"fresh cache fixture");
        // All other synthetic layout checks have finished; this fixture owns the snapshot.
        SlipRegistry.install("minecraft:overworld",List.of(new TurnoutLayouts.Component(Map.of("a",4d,"b",4d,"c",4d,"d",4d),
            Map.of(SlipRegistry.signature(curve),slip,SlipRegistry.signature(curve.secondary()),slip.reverse()),Set.of())),false);
        try{
            add.invoke(instance,curve);
            var expected=segmentedCells(slip);
            require(new HashSet<>(cells.get(curve)).equals(expected),"cache cells must follow the effective slip, not cubic controls or zero vectors");
            require(expected.stream().anyMatch(p->p.getZ()>=2),"fixture must distinguish deformed track from the original");
            var expectedPrimary=new HashSet<>(cells.get(curve));
            add.invoke(instance,curve.secondary());require(new HashSet<>(cells.get(curve)).equals(expectedPrimary),"secondary cache normalization");
            for(double t:new double[]{0,.17,.5,.93,1}){
                var dest=new Vector3d(Double.NaN);var p=slip.position(t);Object controls=new Object();
                Operation<Vector3d> forbidden=args->{throw new AssertionError("slip must bypass cubic position");};
                require(vector.invoke(instance,controls,t,dest,forbidden,curve)==dest,"vector destination identity");
                require(dest.distance(p.x,p.y,p.z)<1e-9,"all destination coordinates written");
            }
            remove.invoke(instance,curve);require(cells.get(curve).isEmpty()&&inverse.values().stream().noneMatch(c->c==curve),"cache removal in both indices");
            SlipRegistry.clear(false);SlipRegistry.attach(curve,"minecraft:overworld",false);
            var dest=new Vector3d();Object controls=new Object();int[] calls={0};
            Operation<Vector3d> fallback=args->{require(args[0]==controls&&args[2]==dest&&(double)args[1]==.3,"forward original arguments");calls[0]++;return dest.set(7,8,9);};
            require(vector.invoke(instance,controls,.3,dest,fallback,curve)==dest&&dest.equals(new Vector3d(7,8,9))&&calls[0]==1,"ordinary curve fallback");
            add.invoke(instance,curve);require(cells.get(curve).stream().noneMatch(p->p.getZ()>=1),"layout removal restores original cache bounds");
            remove.invoke(instance,curve);
            System.out.println("OMIYA_SIMURAIL_CACHE_CHECKS_PASS: 0.1.6 vector, exact cache cells, destination identity/XYZ, fallback, secondary and removal");
        }finally{remove.invoke(instance,curve);SlipRegistry.clear(false);}
    }
    private static Set<Vec3i> segmentedCells(SlipCurve curve){
        Set<Vec3i> cells=new HashSet<>();int count=(int)Math.ceil(curve.length/16);
        for(int i=0;i<count;i++)cells.addAll(boxCells(new AABB(curve.position((double)i/count),curve.position((i+1d)/count)).inflate(.5)));
        return cells;
    }
    private static Set<Vec3i> boxCells(AABB box){
        Set<Vec3i> cells=new HashSet<>();
        for(int x=(int)Math.floor(box.minX/16);x<Math.ceil(box.maxX/16);x++)
            for(int y=(int)Math.floor(box.minY/16);y<Math.ceil(box.maxY/16);y++)
                for(int z=(int)Math.floor(box.minZ/16);z<Math.ceil(box.maxZ/16);z++)cells.add(new Vec3i(x,y,z));
        return cells;
    }
}
