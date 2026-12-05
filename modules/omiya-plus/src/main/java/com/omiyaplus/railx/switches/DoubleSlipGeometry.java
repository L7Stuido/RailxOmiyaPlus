package com.omiyaplus.railx.switches;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Tangent leads and a continuous inward transition curve inside the rail diamond. */
public final class DoubleSlipGeometry {
    public record Plan(Vec3 center,Vec3 up,double halfGauge,List<SlipCurve> routes){}
    /** Each endpoint tangent points into the layout. Shared leads are built once,
     * keeping both routes coincident up to the internal toe. */
    public static Plan solve(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 up,double halfGauge,List<Vec3> inward){
        if(inward.size()!=4)throw new IllegalArgumentException("direction");
        var base=solve(a,b,c,d,up,halfGauge);
        var ends=List.of(base.routes.get(0),base.routes.get(1),base.routes.get(1).reverse(),base.routes.get(0).reverse());
        List<Lead> leads=new ArrayList<>();
        for(int i=0;i<4;i++){
            var curve=ends.get(i);var direction=inward.get(i).normalize();
            if(!Double.isFinite(direction.lengthSqr())||direction.lengthSqr()<.99||Math.abs(direction.dot(base.up))>.0001)throw new IllegalArgumentException("direction");
            leads.add(new Lead(curve.position(0),curve.position(curve.bladeStart/curve.length),direction,curve.tangent(0),halfGauge));
        }
        int[][] pairs={{0,3},{1,2},{1,3},{0,2}};List<SlipCurve> routes=new ArrayList<>();
        for(int i=0;i<4;i++){
            var core=base.routes.get(i);var front=leads.get(pairs[i][0]);var back=leads.get(pairs[i][1]);
            List<Vec3> p=new ArrayList<>(front.points),t=new ArrayList<>(front.tangents);
            double station=0;
            for(int j=1;j<core.points.size();j++){
                station+=core.points.get(j).distanceTo(core.points.get(j-1));
                if(station>core.bladeStart+1e-7&&station<core.bladeEnd-1e-7){p.add(core.points.get(j));t.add(core.tangents.get(j));}
            }
            p.add(back.points.getLast());t.add(back.tangents.getLast().scale(-1));double heel=polylineLength(p);
            for(int j=back.points.size()-2;j>=0;j--){p.add(back.points.get(j));t.add(back.tangents.get(j).scale(-1));}
            if(p.size()>SlipCurve.MAX_POINTS||polylineLength(p)>512)throw new IllegalArgumentException("size");
            routes.add(new SlipCurve(p,t,base.up,Math.min(core.radius,Math.min(front.radius,back.radius)),front.length,heel,core.sharedLead));
        }
        return new Plan(base.center,base.up,halfGauge,List.copyOf(routes));
    }
    /** Quintic Bezier: exact endpoint tangents and zero curvature at both joins.
     * Radius and forward travel are checked before any layout is installed. */
    private static final class Lead {
        final List<Vec3> points=new ArrayList<>(),tangents=new ArrayList<>();
        final double length,radius;
        Lead(Vec3 from,Vec3 to,Vec3 in,Vec3 out,double gauge){
            var delta=to.subtract(from);double span=delta.length();var chord=delta.normalize();
            if(span<.1||in.dot(chord)<.1||out.dot(chord)<.1)throw new IllegalArgumentException("direction");
            var control=List.of(Vec3.ZERO,in.scale(span/5),in.scale(2*span/5),delta.subtract(out.scale(2*span/5)),delta.subtract(out.scale(span/5)),delta);
            var first=new ArrayList<Vec3>();var second=new ArrayList<Vec3>();
            for(int i=1;i<control.size();i++)first.add(control.get(i).subtract(control.get(i-1)).scale(5));
            for(int i=1;i<first.size();i++)second.add(first.get(i).subtract(first.get(i-1)).scale(4));
            int count=Math.max(32,(int)Math.ceil(span*8));double curvature=0;
            if(count>SlipCurve.MAX_POINTS-1)throw new IllegalArgumentException("size");
            for(int i=0;i<=count*2;i++){
                double u=i/(2d*count);var derivative=evaluate(first,u);var tangent=derivative.normalize();
                if(derivative.lengthSqr()<1e-8||tangent.dot(chord)<.1)throw new IllegalArgumentException("direction");
                curvature=Math.max(curvature,derivative.cross(evaluate(second,u)).length()/Math.pow(derivative.length(),3));
                if(i%2==0){points.add(from.add(evaluate(control,u)));tangents.add(tangent);}
            }
            radius=curvature<1e-9?1e9:1/curvature;
            if(radius<3*gauge/.965)throw new IllegalArgumentException("radius");
            length=polylineLength(points);
        }
        private static Vec3 evaluate(List<Vec3> control,double u){
            Vec3[] work=control.toArray(Vec3[]::new);for(int n=work.length-1;n>0;n--)for(int i=0;i<n;i++)work[i]=work[i].lerp(work[i+1],u);return work[0];
        }
    }
    public static Plan solve(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 up,double halfGauge){
        up=up.normalize();var ad=d.subtract(a).normalize();var bc=c.subtract(b).normalize();
        double dot=Math.clamp(ad.dot(bc),-1,1),angle=Math.acos(dot),sin=ad.cross(bc).length();
        if(!Double.isFinite(sin)||sin<1e-6||dot<=0)throw new IllegalArgumentException("angle");
        if(halfGauge<.3||halfGauge>1.6)throw new IllegalArgumentException("gauge");
        var delta=b.subtract(a);double along=delta.cross(bc).dot(up)/ad.cross(bc).dot(up);var center=a.add(ad.scale(along));
        // Only the crossed pairing is a candidate. Its intersection must lie
        // inside both chords; the other K2,2 pairing often has parallel chords.
        double other=center.subtract(b).dot(bc);
        if(!Double.isFinite(along)||along<=0||along>=a.distanceTo(d)||other<=0||other>=b.distanceTo(c))throw new IllegalArgumentException("angle");
        if(center.distanceTo(a)<4||center.distanceTo(b)<4||center.distanceTo(c)<4||center.distanceTo(d)<4)throw new IllegalArgumentException("short");
        if(Math.abs(center.subtract(b).cross(bc).dot(up))>.02||Math.abs(ad.dot(up))>.01||Math.abs(bc.dot(up))>.01)throw new IllegalArgumentException("plane");
        for(var p:List.of(a,b,c,d))if(Math.abs(p.subtract(center).dot(up))>.02)throw new IllegalArgumentException("plane");
        // The toe lies within the acute corners of the actual rail diamond.
        // Leave the acute corner outside the toe, while using the rest of the
        // diamond for a long transition instead of two short end fillets.
        double reach=.95*halfGauge/(Math.sin(angle/2)*Math.cos(angle/2));
        if(reach>Collections.min(List.of(a.distanceTo(center),b.distanceTo(center),c.distanceTo(center),d.distanceTo(center)))-1)throw new IllegalArgumentException("clearance");
        return new Plan(center,up,halfGauge,List.of(straight(a,d,up,reach,center),straight(b,c,up,reach,center),
            fillet(b,d,center,bc,ad,up,reach,halfGauge),fillet(a,c,center,ad,bc,up,reach,halfGauge)));
    }
    private static SlipCurve straight(Vec3 from,Vec3 to,Vec3 up,double reach,Vec3 center){
        double length=from.distanceTo(to),toe=from.distanceTo(center)-reach;int n=(int)Math.ceil(length*8);List<Vec3> p=new ArrayList<>(),t=new ArrayList<>();var direction=to.subtract(from).normalize();
        for(int i=0;i<=n;i++){p.add(from.lerp(to,(double)i/n));t.add(direction);}return new SlipCurve(p,t,up,1e9,toe,toe+2*reach);
    }
    private static SlipCurve fillet(Vec3 from,Vec3 to,Vec3 intersection,Vec3 in,Vec3 out,Vec3 up,double reach,double halfGauge){
        var start=intersection.subtract(in.scale(reach));var end=intersection.add(out.scale(reach));double sign=Math.signum(in.cross(out).dot(up));
        double theta=Math.acos(Math.clamp(in.dot(out),-1,1));
        // A single symmetric heading profile uses all of the internal span.
        // Its displacement is parallel to in + out, so scaling to the chord
        // preserves both endpoint tangents without a central straight or kink.
        Transition turn=null;
        // Narrow gauges need more separation at the fixed heels. Redistribute
        // some curvature towards the shoulders until that clearance exists;
        // keep positive curvature through the middle in every accepted case.
        for(int attempt=0;attempt<=25;attempt++){
            var candidate=new Transition(theta,start.distanceTo(end),attempt<=24?attempt*.04:.98);
            if(candidate.heelClearance(in,up,sign)<.363)continue;
            turn=candidate;break;
        }
        if(turn==null)throw new IllegalArgumentException("clearance");
        if(turn.radius<3*halfGauge/.965)throw new IllegalArgumentException("radius");
        List<Vec3> p=new ArrayList<>(),t=new ArrayList<>();
        appendLine(p,t,from,start,in);turn.append(p,t,start,in,up,sign);
        if(p.getLast().distanceToSqr(end)>1e-12)throw new IllegalArgumentException("clearance");
        p.set(p.size()-1,end);t.set(t.size()-1,out);
        double heel=polylineLength(p);appendLine(p,t,end,to,out);
        return new SlipCurve(p,t,up,turn.radius,from.distanceTo(start),heel);
    }
    private static double polylineLength(List<Vec3> points){double result=0;for(int i=1;i<points.size();i++)result+=points.get(i).distanceTo(points.get(i-1));return result;}
    private static void appendLine(List<Vec3> points,List<Vec3> tangents,Vec3 from,Vec3 to,Vec3 tangent){
        if(from.distanceToSqr(to)<1e-14)return;
        int count=Math.max(1,(int)Math.ceil(from.distanceTo(to)*8));
        for(int i=points.isEmpty()?0:1;i<=count;i++){points.add(from.lerp(to,(double)i/count));tangents.add(tangent);}
    }
    /** One continuous curvature field. Broad bends are preferred; a shoulder
     * component keeps narrow-gauge blade heels clear without a central straight. */
    private static final class Transition {
        private static final double EASE=.14,SHOULDER=.20;
        final List<Vec3> points=new ArrayList<>();final List<Double> angles=new ArrayList<>();
        final double radius,length;
        Transition(double angle,double chord,double shoulderWeight){
            // Resolve short curvature ramps locally; long leads stay at 8/m.
            int minimum=shoulderWeight>0?224:48;
            int count=Math.max(minimum,2*(int)Math.ceil(chord*4));
            Vec3 point=Vec3.ZERO;points.add(point);angles.add(0d);
            for(int i=1;i<=count;i++){
                double a=(i-1d)/count,b=(double)i/count,m=(a+b)/2;
                Vec3 delta=direction(angle*heading(a,shoulderWeight)).add(direction(angle*heading(m,shoulderWeight)).scale(4)).add(direction(angle*heading(b,shoulderWeight))).scale(1d/count/6);
                point=point.add(delta);points.add(point);angles.add(angle*heading(b,shoulderWeight));
            }
            length=chord/point.length();
            radius=length*(1-EASE)/(angle*(1-shoulderWeight+shoulderWeight*.5/SHOULDER));
            points.replaceAll(p->p.scale(length));
        }
        double heelClearance(Vec3 forward,Vec3 up,double sign){
            var reference=forward.scale(length*.49);double best=Double.POSITIVE_INFINITY,separation=0;
            var a=Vec3.ZERO;
            for(int i=1;i<points.size();i++){
                var b=offset(forward,up,sign,i);var segment=b.subtract(a);
                double u=Math.clamp(reference.subtract(a).dot(segment)/segment.lengthSqr(),0,1);
                var delta=a.add(segment.scale(u)).subtract(reference);double error=delta.lengthSqr();
                if(error<best){best=error;separation=Math.abs(delta.dot(up.cross(forward)));}a=b;
            }
            return separation;
        }
        private static double heading(double t,double shoulderWeight){
            double shoulder=t<SHOULDER?.5*heading(t/SHOULDER):t>1-SHOULDER?1-.5*heading((1-t)/SHOULDER):.5;
            return (1-shoulderWeight)*heading(t)+shoulderWeight*shoulder;
        }
        private static double heading(double t){
            if(t>1-EASE)return 1-heading(1-t);
            if(t>=EASE)return (t-EASE/2)/(1-EASE);
            double u=t/EASE;return EASE*(u*u*u-.5*u*u*u*u)/(1-EASE);
        }
        private static Vec3 direction(double angle){return new Vec3(Math.cos(angle),0,Math.sin(angle));}
        Vec3 offset(Vec3 forward,Vec3 up,double sign,int i){var v=points.get(i);return forward.scale(v.x).add(up.cross(forward).scale(sign*v.z));}
        void append(List<Vec3> p,List<Vec3> t,Vec3 origin,Vec3 forward,Vec3 up,double sign){
            for(int i=1;i<points.size();i++){p.add(origin.add(offset(forward,up,sign,i)));t.add(rotate(forward,up,sign*angles.get(i)));}
        }
    }
    private static Vec3 rotate(Vec3 v,Vec3 up,double angle){return v.scale(Math.cos(angle)).add(up.cross(v).scale(Math.sin(angle)));}
}
