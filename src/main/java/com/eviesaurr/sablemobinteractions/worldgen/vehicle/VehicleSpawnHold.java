package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.eviesaurr.sablemobinteractions.driving.DriveGoal;
import com.eviesaurr.sablemobinteractions.driving.goals.airships.SpawnHoldGoal;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class VehicleSpawnHold {

    private static final class Hold {
        int remaining;
        final Vector3d position;
        final Quaterniond orientation;

        Hold(int remaining, Vector3d position, Quaterniond orientation) {
            this.remaining = remaining;
            this.position = position;
            this.orientation = orientation;
        }
    }

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();

    private VehicleSpawnHold() {
    }

    public static int ticksFor(VehicleTier tier) {
        for (DriveGoal goal : tier.goals()) {
            if (goal instanceof SpawnHoldGoal hold) {
                return hold.ticks();
            }
        }
        return 0;
    }

    public static void begin(SubLevel subLevel, int ticks) {
        if (ticks <= 0) {
            return;
        }
        var pose = subLevel.logicalPose();
        HOLDS.put(subLevel.getUniqueId(), new Hold(ticks, new Vector3d(pose.position()), new Quaterniond(pose.orientation())));
        SableMobInteractions.LOGGER.info("Holding vehicle {} in place for {} ticks", subLevel.getUniqueId(), ticks);
    }

    public static boolean isHeld(UUID subLevelId) {
        return HOLDS.containsKey(subLevelId);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (HOLDS.isEmpty()) {
            return;
        }
        Map<UUID, SubLevel> loaded = new HashMap<>();
        Map<UUID, ServerLevel> levels = new HashMap<>();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) {
                continue;
            }
            for (var subLevel : container.getAllSubLevels()) {
                if (HOLDS.containsKey(subLevel.getUniqueId())) {
                    loaded.put(subLevel.getUniqueId(), subLevel);
                    levels.put(subLevel.getUniqueId(), level);
                }
            }
        }

        Iterator<Map.Entry<UUID, Hold>> iterator = HOLDS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Hold> entry = iterator.next();
            Hold hold = entry.getValue();
            SubLevel subLevel = loaded.get(entry.getKey());
            if (!(subLevel instanceof ServerSubLevel serverSubLevel)) {
                iterator.remove();
                continue;
            }
            RigidBodyHandle handle = RigidBodyHandle.of(serverSubLevel);
            if (handle != null && handle.isValid()) {
                Vector3d linear = handle.getLinearVelocity(new Vector3d());
                Vector3d angular = handle.getAngularVelocity(new Vector3d());
                handle.addLinearAndAngularVelocity(linear.negate(), angular.negate());
                handle.teleport(hold.position, hold.orientation);
            }
            if (--hold.remaining <= 0) {
                iterator.remove();
            }
        }
    }
}