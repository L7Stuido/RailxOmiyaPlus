package com.omiyaplus.railx.platform;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.placement.FineHeading;
import kotlin.Unit;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** A platform's unsigned heading must not reverse its directed connection tangents. */
public final class PlatformRotation {
    public static double delta(Vec3 axis,double heading) {
        double delta=heading-FineHeading.angle(axis);
        return delta-Math.rint(delta/Math.PI)*Math.PI;
    }
    public static boolean direction(PlatformBlockEntity be,double heading) {
        if(be.getLevel()==null||!Double.isFinite(heading))return false;
        double delta=delta(be.axis(),heading);if(Math.abs(delta)<1e-10)return false;
        var rotation=new Quaterniond().rotationY(delta);
        var direction=new FlexiDirection.Two(rotate(rotation,be.axis()),rotate(rotation,be.getShape().getNormal()));
        be.updateEachConnections(context->{
            // Use the resolved shape so a previous smoothing tilt is retained exactly once.
            be.updateState(new FlexiState(new FlexiShape.Single(direction),null));
            context.forEachConnections(connection->{
                connection.axes.setFirst(rotate(rotation,connection.axes.getFirst()));
                connection.normals.setFirst(rotate(rotation,connection.normals.getFirst()));
                FlexiTrackHeight.updateCurveStarts(be,context.getLevel(),connection);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });
        return true;
    }
    private static Vec3 rotate(Quaterniond rotation,Vec3 v) {
        var result=rotation.transform(new Vector3d(v.x,v.y,v.z));
        return new Vec3(result.x,result.y,result.z);
    }
    private PlatformRotation(){}
}
