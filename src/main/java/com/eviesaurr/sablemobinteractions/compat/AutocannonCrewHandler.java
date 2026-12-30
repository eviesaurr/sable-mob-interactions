package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class AutocannonCrewHandler {

    public static final String GUNNER_KEY = "smi_gunner";
    private static final String IDLE_KEY = "smi_gunner_idle";
    private static final int IDLE_LIMIT = 100;

    private AutocannonCrewHandler() {
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!BigCannonsCompat.isLoaded()) {
            return;
        }
        if (event.getEntity() instanceof Mob mob) {
            CompoundTag data = mob.getPersistentData();
            if (mob.isPassenger()) {
                if (data.contains(IDLE_KEY)) {
                    data.remove(IDLE_KEY);
                }
                AutocannonCrewFacing.faceMuzzle(mob);
                if (!mob.level().isClientSide()) {
                    AutocannonGunner.tick(mob);
                }
            } else if (!mob.level().isClientSide() && data.getBoolean(GUNNER_KEY)) {
                int idle = data.getInt(IDLE_KEY) + 1;
                if (idle > IDLE_LIMIT) {
                    mob.discard();
                } else {
                    data.putInt(IDLE_KEY, idle);
                }
            }
        } else if (event.getEntity().level().isClientSide()) {
            AutocannonClientAim.sync(event.getEntity());
        }
    }
}