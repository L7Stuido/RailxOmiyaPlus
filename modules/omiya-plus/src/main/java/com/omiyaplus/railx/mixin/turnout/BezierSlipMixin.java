package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.world.phys.*;
import net.minecraft.core.BlockPos;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=BezierConnection.class,priority=900)
public abstract class BezierSlipMixin implements SlipAccess {
    @Shadow @Final private AtomicReference<BezierConnection.SegmentAngles> bakedSegments;
    @Shadow @Final private AtomicReference<BezierConnection.GirderAngles> bakedGirders;
    @Unique private volatile SlipCurve omiya$slip;
    @Unique private Object omiya$stamp;
    @Unique private long omiya$sourceStamp;
    @Unique private com.lhwdev.minecraft.railx.common.fakeTracks.FakeTrackState omiya$fake;
    @Unique private SlipCurve omiya$fakeCurve;
    @Override public SlipCurve omiya$curve(){return omiya$slip;}
    @Override public Object omiya$stamp(){return omiya$stamp;}
    @Override public void omiya$stamp(Object stamp){omiya$stamp=stamp;}
    @Override public long omiya$sourceStamp(){return omiya$sourceStamp;}
    @Override public void omiya$sourceStamp(long stamp){omiya$sourceStamp=stamp;}
    @Override public void omiya$curve(SlipCurve curve){omiya$slip=curve;bakedSegments.set(null);bakedGirders.set(null);}
    @Inject(method="getRalix$fakeTrackState",at=@At("HEAD"),cancellable=true,remap=false)
    private void omiya$fakeState(CallbackInfoReturnable<com.lhwdev.minecraft.railx.common.fakeTracks.FakeTrackState> ci){
        if(omiya$slip==null){omiya$fake=null;omiya$fakeCurve=null;return;}
        if(omiya$fake==null||omiya$fakeCurve!=omiya$slip||omiya$fake.isInvalid()){
            omiya$fakeCurve=omiya$slip;omiya$fake=com.lhwdev.minecraft.railx.common.fakeTracks.FakeTracks.INSTANCE.createFakeTrackState((BezierConnection)(Object)this);
        }ci.setReturnValue(omiya$fake);
    }
    @Inject(method="getPosition",at=@At("HEAD"),cancellable=true) private void omiya$position(double t,CallbackInfoReturnable<Vec3> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.position(t));}
    @Inject(method="getNormal",at=@At("HEAD"),cancellable=true) private void omiya$normal(double t,CallbackInfoReturnable<Vec3> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.normal(t));}
    @Inject(method="getLength",at=@At("HEAD"),cancellable=true) private void omiya$length(CallbackInfoReturnable<Double> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.length);}
    @Inject(method="getRadius",at=@At("HEAD"),cancellable=true) private void omiya$radius(CallbackInfoReturnable<Double> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.radius);}
    @Inject(method="getBounds",at=@At("HEAD"),cancellable=true) private void omiya$bounds(CallbackInfoReturnable<AABB> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.bounds);}
    @Inject(method="getSegmentCount",at=@At("HEAD"),cancellable=true) private void omiya$count(CallbackInfoReturnable<Integer> ci){if(omiya$slip!=null)ci.setReturnValue(omiya$slip.segments());}
    @Inject(method="getSegmentT",at=@At("HEAD"),cancellable=true) private void omiya$parameter(int index,CallbackInfoReturnable<Float> ci){if(omiya$slip!=null)ci.setReturnValue((float)index/omiya$slip.segments());}
    @Inject(method="getStepLUT",at=@At("HEAD"),cancellable=true) private void omiya$steps(CallbackInfoReturnable<float[]> ci){if(omiya$slip!=null){float[] steps=new float[omiya$slip.segments()+1];Arrays.fill(steps,1);ci.setReturnValue(steps);}}
    @Inject(method="incrementT",at=@At("HEAD"),cancellable=true) private void omiya$advance(double t,double distance,CallbackInfoReturnable<Double> ci){if(omiya$slip!=null)ci.setReturnValue(t+distance);}
    @Inject(method={"secondary","clone"},at=@At("RETURN")) private void omiya$copy(CallbackInfoReturnable<BezierConnection> ci){
        if(omiya$slip==null)return;var self=(BezierConnection)(Object)this;var result=ci.getReturnValue();
        ((SlipAccess)result).omiya$curve(self.bePositions.getFirst().equals(result.bePositions.getFirst())?omiya$slip:omiya$slip.reverse());((SlipAccess)result).omiya$stamp(omiya$stamp);
    }
    @Inject(method="iterator",at=@At("HEAD"),cancellable=true) private void omiya$iterator(CallbackInfoReturnable<Iterator<BezierConnection.Segment>> ci){
        var curve=omiya$slip;if(curve==null)return;var self=(BezierConnection)(Object)this;
        Vec3 offset=Vec3.atLowerCornerOf(self.bePositions.getFirst()).scale(-1).add(0,3/16d,0);
        ci.setReturnValue(new Iterator<>(){int index;public boolean hasNext(){return index<=curve.segments();}
            public BezierConnection.Segment next(){if(!hasNext())throw new NoSuchElementException();var s=new BezierConnection.Segment();s.index=index;double t=(double)index++/curve.segments();s.position=curve.position(t).add(offset);s.derivative=curve.tangent(t);s.faceNormal=curve.normal(t);s.normal=s.faceNormal.cross(s.derivative).normalize();return s;}});
    }
}
