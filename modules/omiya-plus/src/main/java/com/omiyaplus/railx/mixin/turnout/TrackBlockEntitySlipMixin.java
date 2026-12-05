package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Map;

@Mixin(TrackBlockEntity.class)
public abstract class TrackBlockEntitySlipMixin {
    @Inject(method="getConnections",at=@At("RETURN"))
    private void omiya$attach(CallbackInfoReturnable<Map<BlockPos,BezierConnection>> ci){var level=((TrackBlockEntity)(Object)this).getLevel();if(level!=null)for(var c:ci.getReturnValue().values())SlipRegistry.attach(c,level.dimension().location().toString(),level.isClientSide);}
}
