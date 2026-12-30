package com.eviesaurr.sablemobinteractions.mixin.turret;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AutocannonBreechBlock;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

@Pseudo
@Mixin(targets = "rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity", remap = false)
public abstract class PitchOrientedContraptionEntityMixin {

    @Unique
    private static final double SEAT_DROP = 1.25D;

    @Inject(method = "getPassengerPosition", at = @At("HEAD"), cancellable = true, remap = false)
    private void sablemobinteractions$seatMobBehindBreech(Entity passenger, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        if (!(passenger instanceof Mob)) {
            return;
        }
        PitchOrientedContraptionEntity self = (PitchOrientedContraptionEntity) (Object) this;
        Contraption contraption = self.getContraption();
        if (!(contraption instanceof MountedAutocannonContraption)) {
            return;
        }
        BlockPos seat = contraption.getSeatOf(passenger.getUUID());
        if (seat == null) {
            return;
        }
        var info = contraption.getBlocks().get(seat);
        if (info == null || !(info.state().getBlock() instanceof AutocannonBreechBlock)) {
            return;
        }
        Direction facing = self.getInitialOrientation();
        Vec3 normal = new Vec3(facing.step());
        Vec3 local = Vec3.atCenterOf(seat.relative(facing.getOpposite())).add(normal.scale(-0.25D));
        cir.setReturnValue(self.toGlobalVector(local, partialTicks).subtract(0.0D, SEAT_DROP, 0.0D));
    }
}