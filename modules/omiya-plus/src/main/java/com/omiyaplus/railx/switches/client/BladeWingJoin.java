package com.omiyaplus.railx.switches.client;

import java.util.*;

/** Replace the fixed blade tail at the tangent seam, ending inside the frog channel. */
final class BladeWingJoin {
    static List<GuardNetwork.Interval> replacements(List<GuardNetwork.Line> lines,List<TurnoutLayout.Crossing> crossings){
        List<GuardNetwork.Interval> result=new ArrayList<>();
        for(var line:lines)for(boolean end:new boolean[]{false,true}){
            var target=end?line.attachedEnd():line.attachedTo();if(target==null)continue;
            var anchor=(end?line.points().getLast():line.points().getFirst()).center();
            double from=target.route().project(anchor).distance(),to=Double.POSITIVE_INFINITY;
            for(var crossing:crossings)for(boolean second:new boolean[]{false,true}){
                var segment=second?crossing.b():crossing.a();double s=second?crossing.sb():crossing.sa();
                var point=segment.track().route().rail(s,segment.side());var f=target.route().project(point);
                if(f.distance()<=from+.05||f.distance()>from+32||point.distanceTo(target.route().rail(f.distance(),target.bladeSide()))>.03)continue;
                to=Math.min(to,f.distance());
            }
            if(Double.isFinite(to)&&from>=target.bladeLength())result.add(new GuardNetwork.Interval(target,target.bladeSide(),from,to));
        }
        return List.copyOf(result);
    }
    static List<RailRule> rules(RailRoute route,List<GuardNetwork.Interval> replacements){
        List<RailRule> rules=new ArrayList<>();
        for(var interval:replacements){
            var mapped=GuardNetwork.map(interval,new TurnoutLayout.Track(route,route.length,interval.track().width(),interval.track().gap(),0));
            if(mapped==null)continue;
            var path=new BladePath(route,null,route.length,mapped.side(),interval.track().width(),0,.2);
            rules.add(new RailRule(path,mapped.from(),mapped.to(),null,false,List.of(),true));
        }
        return rules;
    }
}
