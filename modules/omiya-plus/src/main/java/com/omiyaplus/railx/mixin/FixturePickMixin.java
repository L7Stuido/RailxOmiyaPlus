package com.omiyaplus.railx.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.omiyaplus.railx.board.FixturePicking;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class FixturePickMixin {
    @ModifyExpressionValue(method="pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult omiya$pickFixture(HitResult original,Entity camera,double blockRange,double entityRange,float partial){
        return FixturePicking.pick(original,camera,blockRange,entityRange,partial);
    }
}