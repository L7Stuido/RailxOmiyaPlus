package com.omiyaplus.railx.switches.client;

/** Solves blade heel clearance before any original steel is hidden. */
public record TurnoutDimensions(double bladeLength, double totalLength, int side) {
    static TurnoutDimensions doubleSlip(RailRoute a,RailRoute b,double toe,double halfWidth,double gap){
        return doubleSlip(a,b,toe,toe,toe,halfWidth,gap);
    }
    static TurnoutDimensions doubleSlip(RailRoute a,RailRoute b,double toe,double oppositeA,double oppositeB,double halfWidth,double gap){
        // Central geometry is independent of the lengths of the four approach leads.
        double available=Math.min(a.length-oppositeA-toe,b.length-oppositeB-toe)/2,required=2*halfWidth+gap+.012;
        return fit(a,b,toe,available,required);
    }
    static TurnoutDimensions fitProfile(RailRoute a,RailRoute b,double toe,double oppositeA,double oppositeB,
                                        double foot,double head,double gap){
        if(head<=0 || head>foot)return null;
        double available=Math.min(a.length-oppositeA-toe,b.length-oppositeB-toe)/2;
        // Feet must clear each other; the flange runs beside the head, above the feet.
        double required=Math.max(2*foot,2*head+gap)+.001;
        var result=fit(a,b,toe,available,required);
        if(result!=null || available<.7) return result;
        // At half the free span the opposing fixed heels may share a station.
        var frame=a.at(toe+available);
        double split=b.project(frame.center()).center().subtract(frame.center()).dot(frame.right());
        return Math.abs(split)>=required ? new TurnoutDimensions(available,Math.min(a.length,b.length),split>0?1:-1) : null;
    }
    private static TurnoutDimensions fit(RailRoute a,RailRoute b,double toe,double available,double required){
        if(available<.7)return null;
        for(double fraction=.86;fraction<=.991;fraction+=.01){
            double length=available*fraction;var f=a.at(toe+length);
            double split=b.project(f.center()).center().subtract(f.center()).dot(f.right());
            if(Math.abs(split)<required)continue;
            return new TurnoutDimensions(length,Math.min(a.length,b.length),split>0?1:-1);
        }return null;
    }
    public static TurnoutDimensions solve(RailRoute a, RailRoute b, double halfWidth, double gap, double ratio) {
        double available = Math.min(a.length, b.length) - 0.15;
        double cap = Math.min(a.oppositeFork ? a.length * 0.47 : available,
            b.oppositeFork ? b.length * 0.47 : available);
        if (cap < 0.6) return null;
        int side = 0;
        double frog = available, firstClear = -1;
        double required = 2 * halfWidth + gap + 0.08;
        for (double s = 0.25; s <= available; s += 0.25) {
            var f = a.at(s);
            double split = b.project(f.center()).center().subtract(f.center()).dot(f.right());
            if (side == 0 && Math.abs(split) > 0.015) side = split > 0 ? 1 : -1;
            if (firstClear < 0 && Math.abs(split) >= required) firstClear = s;
            if (Math.abs(split) >= 2 * Math.min(a.gaugeHalf, b.gaugeHalf)) { frog = s; break; }
        }
        if (side == 0 || firstClear < 0 || firstClear > cap) return null;
        // A symmetric or sharply diverging fork reaches its actual inner-rail
        // crossing earlier than a nearest-centreline gauge estimate suggests.
        var ta=new TurnoutLayout.Track(a,a.length,halfWidth,gap,0);
        var tb=new TurnoutLayout.Track(b,b.length,halfWidth,gap,0);
        crossing: for(double s=.25;s<Math.min(frog+3,available);s+=.25){
            var p=a.rail(s,side);var q=a.rail(s+.25,side);var near=b.project(p);
            for(double t=Math.max(.25,near.distance()-3);t<Math.min(available,near.distance()+3);t+=.25){
                var hit=TurnoutLayout.intersect(new TurnoutLayout.Segment(ta,side,s,s+.25,p,q),
                    new TurnoutLayout.Segment(tb,-side,t,t+.25,b.rail(t,-side),b.rail(t+.25,-side)));
                if(hit!=null){frog=Math.min(hit.sa(),hit.sb());break crossing;}
            }
        }
        double length = Math.min(cap, Math.max(firstClear, frog * ratio));
        // A reverse curve can reconverge: only choose a heel with a clear static continuation.
        while (length > firstClear && separation(a, b, length) < required) length -= 0.25;
        if (separation(a, b, length) < required) return null;
        return new TurnoutDimensions(length, Math.min(available, frog + 3), side);
    }
    private static double separation(RailRoute a, RailRoute b, double s) {
        var f = a.at(s);
        return Math.abs(b.project(f.center()).center().subtract(f.center()).dot(f.right()));
    }
}
