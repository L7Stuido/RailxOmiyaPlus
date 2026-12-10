package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class FixtureSelection {
    @SubscribeEvent public static void outline(RenderHighlightEvent.Block e){
        var level=Minecraft.getInstance().level;if(level==null)return;
        var pos=e.getTarget().getBlockPos();if(!(level.getBlockEntity(pos) instanceof BoardEntity b))return;
        e.setCanceled(true);
        var pose=e.getPoseStack();var delta=Vec3.atLowerCornerOf(pos).subtract(e.getCamera().getPosition());
        var lines=e.getMultiBufferSource().getBuffer(RenderType.lines());var base=Fixture.transform(b.fixture(),b.design(),b.placement());
        for(var box:Fixture.selection(b.fixture(),b.design(),b.placement(),b.isOpen())){
            if(!Fixture.visible(box.group(),b.fixture(),b.design().mount()))continue;
            pose.pushPose();pose.translate(delta.x,delta.y,delta.z);pose.mulPose(Fixture.part(base,box.group(),b.isOpen()));
            LevelRenderer.renderLineBox(pose,lines,Fixture.local(box).inflate(.002),0,0,0,.45f);pose.popPose();
        }
    }
}
