package com.omiyaplus.railx.platform;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** The same arc-length map deforms the migrated model and rasterizes its solid deck. */
public final class PlatformGeometry {
    // 1 cm above a full block top avoids near-coplanar depth flicker at distance.
    // The shared node/curve models have the same 16.16 px surface height.
    public static final double HALF_WIDTH = 1, BOTTOM = -15.99 / 16, TOP = 16.16 / 16;
    public static final int GRID = 32;
    private final int samples;
    public final PlatformCurve curve;
    public final double length;
    public final AABB bounds;
    private final double[] distances;
    private final List<AABB> boxes;

    public PlatformGeometry(PlatformCurve curve) {
        this.curve = curve;
        samples=curve.samples();distances=new double[samples+1];
        Vec3 last = curve.position(0);
        for (int i=1;i<=samples;i++) {
            Vec3 next=curve.position(i/(double)samples);
            distances[i]=distances[i-1]+last.distanceTo(next); last=next;
            if (curve.tangent(i/(double)samples).lengthSqr()<.99) throw new IllegalArgumentException("Degenerate platform tangent");
        }
        length=distances[samples];
        if (length>PlatformCurve.MAX_ARC_LENGTH) throw new IllegalArgumentException("Platform too long");
        // The two end blocks each provide their own half metre. Avoid overlapping models.
        for (double s=startInset();s<length-endInset();s+=.25) {
            double t=parameter(s), next=parameter(Math.min(length-endInset(),s+.25));
            if (curve.tangent(t).dot(curve.tangent(next)) < .98)
                throw new IllegalArgumentException("Platform radius too tight");
        }
        boxes=rasterize();
        AABB box=boxes.getFirst(); for (AABB b:boxes) box=box.minmax(b); bounds=box.inflate(.02);
    }
    public double parameter(double s) {
        s=Math.clamp(s,0,length);
        int i=Arrays.binarySearch(distances,s);
        if(i>=0)return i/(double)samples;
        i=-i-1;
        if(i==0)return 0; if(i>samples)return 1;
        return (i-1+(s-distances[i-1])/(distances[i]-distances[i-1]))/samples;
    }
    public Vec3 point(double s, double lateral, double y) {
        double t=parameter(s);
        return curve.position(t).add(frame(t).transform(lateral,y,0));
    }
    public PlatformFrame frame(double t) { return PlatformFrame.of(curve.tangent(t),curve.normal(t)); }
    public List<AABB> boxes() { return boxes; }
    public double startInset() { return curve.nativeCurve()?0:.5; }
    public double endInset() { return curve.nativeCurve()?0:.5; }

    private List<AABB> rasterize() {
        // Existing angle/height wrench controls can tilt an already connected node.
        // Keep the indexed solid aligned with the changed curve rather than throwing from notifyUpdate.
        if(curve.nativeCurve()&&(Math.abs(curve.p1().y-curve.p0().y)>1e-7||Math.abs(curve.p2().y-curve.p0().y)>1e-7
            ||Math.abs(curve.p3().y-curve.p0().y)>1e-7||curve.n0().distanceToSqr(new Vec3(0,1,0))>1e-12||curve.n1().distanceToSqr(new Vec3(0,1,0))>1e-12))return tiltedBoxes();
        Map<Integer,List<double[]>> rows=new TreeMap<>();
        for(double s=startInset();s<length-endInset()-1e-8;s+=.25) {
            double end=Math.min(length-endInset(),s+.25);
            List<Vec3> poly=List.of(point(s,-1,0),point(s,1,0),point(end,1,0),point(end,-1,0));
            double minX=poly.stream().mapToDouble(p->p.x).min().orElseThrow(), maxX=poly.stream().mapToDouble(p->p.x).max().orElseThrow();
            for(int x=(int)Math.floor(minX*GRID);x<(int)Math.ceil(maxX*GRID);x++) {
                List<Vec3> clipped=clip(clip(poly,x/(double)GRID,true),(x+1)/(double)GRID,false);
                if(clipped.size()<3)continue;
                double lo=clipped.stream().mapToDouble(p->p.z).min().orElseThrow();
                double hi=clipped.stream().mapToDouble(p->p.z).max().orElseThrow();
                if(hi-lo<1e-9)continue;
                rows.computeIfAbsent(x,k->new ArrayList<>()).add(new double[]{Math.floor(lo*GRID)/GRID,Math.ceil(hi*GRID)/GRID});
            }
        }
        List<AABB> result=new ArrayList<>();
        rows.forEach((x,ranges)->{
            ranges.sort(Comparator.comparingDouble(r->r[0]));
            double lo=ranges.getFirst()[0],hi=ranges.getFirst()[1];
            for(int i=1;i<ranges.size();i++) {
                double[] r=ranges.get(i);
                if(r[0]<=hi+1e-8)hi=Math.max(hi,r[1]);
                else { addBox(result,x,lo,hi);lo=r[0];hi=r[1]; }
            }
            addBox(result,x,lo,hi);
        });
        return List.copyOf(result);
    }
    private List<AABB> tiltedBoxes() {
        List<AABB> result=new ArrayList<>();
        for(double s=startInset();s<length-endInset()-1e-8;s+=.125) {
            double end=Math.min(length-endInset(),s+.125);
            // Narrow strips keep the stepped standing surface within a small fraction of a block.
            for(double x=-1;x<1-1e-8;x+=.125) {
                AABB box=null;
                for(double z:new double[]{s,end})for(double side:new double[]{x,x+.125})for(double y:new double[]{BOTTOM,TOP}) {
                    Vec3 p=point(z,side,y);box=box==null?new AABB(p,p):box.minmax(new AABB(p,p));
                }
                result.add(box);
            }
        }
        return List.copyOf(result);
    }
    private void addBox(List<AABB> out,int x,double lo,double hi) {
        out.add(new AABB(x/(double)GRID,curve.a().y+BOTTOM,lo,(x+1)/(double)GRID,curve.a().y+TOP,hi));
    }
    private static List<Vec3> clip(List<Vec3> input,double x,boolean keepRight) {
        List<Vec3> out=new ArrayList<>(); if(input.isEmpty())return out;
        Vec3 last=input.getLast(); boolean was=keepRight?last.x>=x:last.x<=x;
        for(Vec3 p:input) {
            boolean in=keepRight?p.x>=x:p.x<=x;
            if(in!=was)out.add(last.lerp(p,(x-last.x)/(p.x-last.x)));
            if(in)out.add(p);last=p;was=in;
        }
        return out;
    }
}
