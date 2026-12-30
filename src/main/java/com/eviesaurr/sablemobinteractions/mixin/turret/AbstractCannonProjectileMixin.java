package com.eviesaurr.sablemobinteractions.mixin.turret;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile", remap = false)
public abstract class AbstractCannonProjectileMixin {

    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private void sablemobinteractions$spareHostileCrew(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        Projectile self = (Projectile) (Object) this;
        if (self.getOwner() instanceof Enemy && entity instanceof Enemy) {
            cir.setReturnValue(false);
        }
    }
}