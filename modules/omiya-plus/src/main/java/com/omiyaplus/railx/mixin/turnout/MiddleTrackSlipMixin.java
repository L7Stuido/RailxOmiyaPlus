package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;

@Mixin(targets="com.lhwdev.minecraft.railx.middleTrack.MiddleTrackBlockEntity",remap=false)
public abstract class MiddleTrackSlipMixin {
    @Inject(method={"getConnections","getConnectionValues"},at=@At("RETURN"))
    private void omiya$attach(CallbackInfoReturnable<List<BezierConnection>> ci){var level=((BlockEntity)(Object)this).getLevel();if(level!=null)for(var c:ci.getReturnValue())SlipRegistry.attach(c,level.dimension().location().toString(),level.isClientSide);}
}
