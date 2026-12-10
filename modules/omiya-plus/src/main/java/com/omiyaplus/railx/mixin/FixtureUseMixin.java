package com.omiyaplus.railx.mixin;

import com.omiyaplus.railx.board.*;
import com.simibubi.create.AllItems;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class FixtureUseMixin {
    @Inject(method="useItemOn",at=@At("HEAD"),cancellable=true)
    private void omiya$useExtendedFixture(LocalPlayer player,InteractionHand hand,BlockHitResult hit,CallbackInfoReturnable<InteractionResult> result){
        var stack=player.getItemInHand(hand);
        if(!stack.isEmpty() && !AllItems.WRENCH.isIn(stack))return;
        if(!(player.level().getBlockEntity(hit.getBlockPos()) instanceof BoardEntity))return;
        var relative=hit.getLocation().subtract(hit.getBlockPos().getCenter());
        if(Math.max(Math.abs(relative.x),Math.max(Math.abs(relative.y),Math.abs(relative.z)))<=1
            && player.canInteractWithBlock(hit.getBlockPos(),1))return;
        PacketDistributor.sendToServer(new BoardNetwork.UseFixture(hit.getBlockPos(),hand));
        result.setReturnValue(InteractionResult.SUCCESS);
    }
}
