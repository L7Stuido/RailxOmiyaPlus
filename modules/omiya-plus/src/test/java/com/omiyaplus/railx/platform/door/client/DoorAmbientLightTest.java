package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.DoorInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DoorAmbientLightTest {
    @Test void averagesSkyAndBlockIndependently() {
        assertEquals((160 << 16) | 80, DoorAmbientLight.average(240, 240 << 16, 240 << 16));
        assertEquals(0x00a000a0, DoorAmbientLight.average(0x00a000a0, 0x00a000a0, 0x00a000a0));
    }
    @Test void offCentreEndDoorRotatesAndMirrorsItsSamplingPositions() {
        for (boolean mirror : new boolean[]{false,true}) {
            var door = new DoorInstance(UUID.randomUUID(),UUID.randomUUID(),0,false,true,
                new Vec3(10.5,63,20.5),new Vec3(0,0,1),"builtin:end",mirror);
            assertEquals(new BlockPos(9,64,mirror ? 18 : 22), DoorAmbientLight.position(door,2,1));
        }
    }
}
