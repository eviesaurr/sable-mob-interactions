package com.eviesaurr.sablemobinteractions.network;

import com.eviesaurr.sablemobinteractions.turret.EnemyTurretAimAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class EnemyTurretClientHandler {

    private EnemyTurretClientHandler() {
    }

    public static void apply(EnemyTurretAimPayload payload) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        BlockEntity entity = level.getBlockEntity(payload.pos());
        if ((Object) entity instanceof EnemyTurretAimAccess access) {
            access.setSyncedAim(payload.yaw(), payload.pitch(), level.getGameTime() + 6L);
        }
    }
}