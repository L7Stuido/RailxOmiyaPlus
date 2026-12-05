package com.omiyaplus.railx.platform.door.client;

import org.joml.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DoorModelLightingTest {
    @Test void boneRotationAndBakedElementRotationReceiveIdenticalDiffuseLight(){
        var light=new Vector3f(.2f,1,-.7f).normalize();var normal=new Vector3f(1,0,0);
        for(int degrees=0;degrees<360;degrees+=7){
            var model=new Matrix4f().rotateY((float)java.lang.Math.toRadians(degrees));
            var bone=new Matrix4f().rotateY((float)(java.lang.Math.PI/2));
            var throughBone=DoorModelLighting.localLight(new Matrix4f(model).mul(bone),light).dot(normal);
            var baked=DoorModelLighting.localLight(model,light).dot(bone.transformDirection(new Vector3f(normal)));
            assertEquals(baked,throughBone,1e-6,"parent and element transforms must have the same light");
        }
    }
    @Test void reflectedAnimatedNormalsUseWorldLightAndIgnoreTranslation(){
        var light=new Vector3f(-.2f,1,.7f).normalize();var normal=new Vector3f(.5f,.3f,.8f).normalize();
        var model=new Matrix4f().translate(20000,60,-30000).rotateY(.7f).scale(-1,1,1).rotateZ(.3f);
        float expected=light.dot(model.transformDirection(new Vector3f(normal)));
        assertEquals(expected,DoorModelLighting.localLight(model,light).dot(normal),1e-6);
        assertEquals(DoorModelLighting.localLight(model,light),DoorModelLighting.localLight(new Matrix4f(model).setTranslation(0,0,0),light));
    }
}
