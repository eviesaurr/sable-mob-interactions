package com.eviesaurr.sablemobinteractions.compat;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public final class AutocannonCrewFacing {

    private AutocannonCrewFacing() {
    }

    public static void faceMuzzle(Mob mob) {
        if (!(mob.getVehicle() instanceof PitchOrientedContraptionEntity cannon)
                || !(cannon.getContraption() instanceof MountedAutocannonContraption)) {
            return;
        }
        Vec3 muzzle = cannon.applyRotation(new Vec3(cannon.getInitialOrientation().step()), 1.0F);
        if (muzzle.x * muzzle.x + muzzle.z * muzzle.z < 1.0E-4D) {
            return;
        }
        float yaw = (float) (Mth.atan2(-muzzle.x, muzzle.z) * (180.0D / Math.PI));
        mob.yBodyRot = yaw;
        mob.yBodyRotO = yaw;
    }
}