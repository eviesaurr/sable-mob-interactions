package com.eviesaurr.sablemobinteractions.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public final class AutocannonClientAim {

    private AutocannonClientAim() {
    }

    public static void sync(Entity entity) {
        if (!(entity instanceof PitchOrientedContraptionEntity cannon)
                || !(cannon.getContraption() instanceof MountedAutocannonContraption)
                || cannon.getControllingPassenger() != null
                || !(cannon.getFirstPassenger() instanceof Mob)) {
            return;
        }
        cannon.prevYaw = cannon.yaw;
        cannon.prevPitch = cannon.pitch;
        cannon.yaw = cannon.getYRot();
        cannon.pitch = cannon.getXRot();
    }
}