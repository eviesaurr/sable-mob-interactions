package com.eviesaurr.sablemobinteractions.mixin.turret;

import com.eviesaurr.sablemobinteractions.turret.TurretSubLevelTargeting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity", remap = false)
public abstract class TurretProjectileEntityMixin {

    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;)V", at = @At("RETURN"), remap = false)
    private void sablemobinteractions$tagOrigin(Level level, CallbackInfo ci) {
        TurretSubLevelTargeting.tagOrigin((Entity) (Object) this);
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private void sablemobinteractions$spareOwnCrew(EntityHitResult result, CallbackInfo ci) {
        if (TurretSubLevelTargeting.isFriendlyHit((Entity) (Object) this, result.getEntity())) {
            ci.cancel();
        }
    }

    @Inject(method = "onHitBlock", at = @At("HEAD"), remap = false)
    private void sablemobinteractions$damageSubLevel(BlockHitResult result, CallbackInfo ci) {
        TurretSubLevelTargeting.onBulletHitBlock((Entity) (Object) this, result);
    }
}