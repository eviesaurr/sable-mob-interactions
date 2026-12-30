package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class VillageCannonCrew {

    private static final double RECRUIT_RADIUS = 24.0D;
    private static final long RECREW_COOLDOWN_TICKS = 200L;

    private static final Map<Long, Long> LAST_CREWED = new HashMap<>();
    private static final Set<Long> WARNED = new HashSet<>();
    private static Method assembleMethod;
    private static boolean methodLookedUp;
    private static Field contraptionField;
    private static boolean fieldLookedUp;

    private VillageCannonCrew() {
    }

    static BlockPos findMount(ServerLevel level, BlockPos origin, Vec3i size) {
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(size.getX(), size.getY(), size.getZ()))) {
            if (level.getBlockEntity(pos) instanceof CannonMountBlockEntity) {
                return pos.immutable();
            }
        }
        return null;
    }

    static void maintain(ServerLevel level, BlockPos mountPos) {
        if (!level.isLoaded(mountPos)) {
            return;
        }
        if (!(level.getBlockEntity(mountPos) instanceof CannonMountBlockEntity mount)) {
            return;
        }
        if (!mount.isRunning()) {
            assemble(mount, mountPos);
            if (!mount.isRunning()) {
                return;
            }
        }
        crew(level, mount, mountPos);
    }

    private static void assemble(CannonMountBlockEntity mount, BlockPos pos) {
        Method method = method();
        if (method == null) {
            return;
        }
        try {
            method.invoke(mount);
        } catch (InvocationTargetException e) {
            warnOnce(pos, "Village cannon mount at " + pos + " would not assemble: " + (e.getCause() == null ? e : e.getCause().getMessage()));
        } catch (Throwable t) {
            warnOnce(pos, "Could not assemble the village cannon mount at " + pos + ": " + t);
        }
    }

    private static void warnOnce(BlockPos pos, String message) {
        if (WARNED.add(pos.asLong())) {
            SableMobInteractions.LOGGER.warn(message);
        }
    }

    private static void crew(ServerLevel level, CannonMountBlockEntity mount, BlockPos pos) {
        PitchOrientedContraptionEntity cannon = contraptionOf(mount);
        if (cannon == null || !(cannon.getContraption() instanceof MountedAutocannonContraption autocannon)) {
            return;
        }
        long now = level.getGameTime();
        Long last = LAST_CREWED.get(pos.asLong());
        List<BlockPos> seats = autocannon.getSeats();
        for (int i = 0; i < seats.size(); i++) {
            if (autocannon.getSeatMapping().containsValue(i)) {
                continue;
            }
            if (last != null && now - last < RECREW_COOLDOWN_TICKS) {
                return;
            }
            Vec3 at = cannon.toGlobalVector(Vec3.atCenterOf(seats.get(i)), 1.0F);
            Villager villager = recruit(level, at);
            if (villager == null) {
                return;
            }
            villager.stopSleeping();
            villager.stopRiding();
            villager.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            villager.setNoAi(true);
            villager.getPersistentData().putBoolean(AutocannonCrewHandler.GUNNER_KEY, true);
            cannon.addSittingPassenger(villager, i);
            if (villager.getVehicle() == null) {
                warnOnce(pos, "Village cannon villager at " + pos + " could not be seated");
            }
            LAST_CREWED.put(pos.asLong(), now);
        }
    }

    private static Villager recruit(ServerLevel level, Vec3 at) {
        AABB box = new AABB(at, at).inflate(RECRUIT_RADIUS);
        List<Villager> candidates = level.getEntitiesOfClass(Villager.class, box, villager ->
                villager.isAlive()
                        && !villager.isBaby()
                        && !villager.isPassenger()
                        && !villager.isNoAi()
                        && villager.getVillagerData().getProfession() == VillagerProfession.NONE
                        && !villager.getPersistentData().getBoolean(AutocannonCrewHandler.GUNNER_KEY));
        Villager best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Villager candidate : candidates) {
            double distance = candidate.distanceToSqr(at);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static Method method() {
        if (!methodLookedUp) {
            methodLookedUp = true;
            try {
                Method found = CannonMountBlockEntity.class.getDeclaredMethod("assemble");
                found.setAccessible(true);
                assembleMethod = found;
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Cannon mount assemble method not found, village cannons will not assemble", t);
            }
        }
        return assembleMethod;
    }

    private static PitchOrientedContraptionEntity contraptionOf(CannonMountBlockEntity mount) {
        if (!fieldLookedUp) {
            fieldLookedUp = true;
            try {
                Field found = CannonMountBlockEntity.class.getDeclaredField("mountedContraption");
                found.setAccessible(true);
                contraptionField = found;
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Cannon mount contraption field not found, village cannons will not get crews", t);
            }
        }
        if (contraptionField == null) {
            return null;
        }
        try {
            return (PitchOrientedContraptionEntity) contraptionField.get(mount);
        } catch (Throwable t) {
            return null;
        }
    }
}