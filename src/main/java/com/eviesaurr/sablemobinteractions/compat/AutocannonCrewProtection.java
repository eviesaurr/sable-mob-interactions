package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.mojang.logging.LogUtils;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class AutocannonCrewProtection {

    private static final Logger LOGGER = LogUtils.getLogger();

    private AutocannonCrewProtection() {
    }

    @SubscribeEvent
    public static void onProjectileJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !BigCannonsCompat.isLoaded()) {
            return;
        }
        Mob shooter = AutocannonGunner.currentShooter();
        if (shooter == null) {
            return;
        }
        if (event.getEntity() instanceof AbstractCannonProjectile projectile) {
            projectile.setOwner(shooter);
        } else if (event.getEntity() instanceof ItemEntity) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!BigCannonsCompat.isLoaded()) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob) || !(mob instanceof Enemy || mob instanceof Villager)) {
            return;
        }
        if (!isSeatedGunner(mob)) {
            return;
        }
        String damageId = event.getSource().type().msgId();
        if (event.getSource().is(DamageTypes.IN_WALL) || damageId.contains("cannon_blast")) {
            event.setCanceled(true);
        }
    }

    private static boolean isSeatedGunner(Mob mob) {
        return mob.getVehicle() instanceof PitchOrientedContraptionEntity cannon
                && cannon.getContraption() instanceof MountedAutocannonContraption;
    }
}