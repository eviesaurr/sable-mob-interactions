package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class VehicleSubLevels {

    private VehicleSubLevels() {
    }

    public static Set<UUID> vehicleIds(ServerLevel level) {
        Set<UUID> ids = new HashSet<>();
        for (VehicleSpawnData.ActiveVehicle vehicle : VehicleSpawnData.get(level).active) {
            if (vehicle.subLevelId != null) {
                ids.add(vehicle.subLevelId);
            }
        }
        return ids;
    }

    public static Set<UUID> pilotedVehicleIds(ServerLevel level) {
        Set<UUID> ids = new HashSet<>();
        for (VehicleSpawnData.ActiveVehicle vehicle : VehicleSpawnData.get(level).active) {
            if (vehicle.subLevelId == null || vehicle.pilotDead || vehicle.pilotId == null) {
                continue;
            }
            Entity pilot = level.getEntity(vehicle.pilotId);
            if (pilot != null && pilot.isAlive()) {
                ids.add(vehicle.subLevelId);
            }
        }
        return ids;
    }
}
