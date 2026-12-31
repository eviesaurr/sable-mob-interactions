package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AirshipSites {

    private static final int ACTIVATION_RANGE = 128;
    private static final int SCAN_INTERVAL_TICKS = 200;
    private static final int NODE_SUPPRESS_RANGE = 256;

    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();
    private static final Map<UUID, BlockPos> LAST_VILLAGE = new HashMap<>();

    private AirshipSites() {
    }

    public static void queue(ServerLevel level, VehicleSpawnData data, BlockPos spawn, ServerPlayer player,
                             ResourceLocation tierId, VehicleTier tier, Set<String> nearby) {
        UUID playerId = player.getUUID();
        long now = level.getGameTime();
        Long last = LAST_SCAN.get(playerId);
        if (last == null || now - last >= SCAN_INTERVAL_TICKS) {
            LAST_SCAN.put(playerId, now);
            BlockPos found = level.findNearestMapStructure(StructureTags.VILLAGE, player.blockPosition(), ACTIVATION_RANGE / 16 + 1, false);
            if (found == null) {
                LAST_VILLAGE.remove(playerId);
            } else {
                LAST_VILLAGE.put(playerId, found);
            }
        }

        BlockPos village = LAST_VILLAGE.get(playerId);
        if (village == null) {
            return;
        }

        double px = village.getX() - player.getX();
        double pz = village.getZ() - player.getZ();
        if (px * px + pz * pz > (double) ACTIVATION_RANGE * ACTIVATION_RANGE) {
            return;
        }

        double sx = village.getX() - spawn.getX();
        double sz = village.getZ() - spawn.getZ();
        double fromSpawn = Math.sqrt(sx * sx + sz * sz);
        if (fromSpawn < tier.minRadius() || fromSpawn > tier.maxRadius()) {
            return;
        }

        long seed = level.getSeed()
                ^ ((long) tierId.hashCode() * 341873128712L)
                ^ ((long) village.getX() * 132897987541L)
                ^ ((long) village.getZ() * 42317861L);
        if (RandomSource.create(seed).nextDouble() >= tier.siteChance()) {
            return;
        }

        for (VehicleSpawnData.Node node : data.nodes) {
            if (!node.tier.equals(tierId)) {
                continue;
            }
            double nx = node.pos.getX() - village.getX();
            double nz = node.pos.getZ() - village.getZ();
            if (nx * nx + nz * nz <= (double) NODE_SUPPRESS_RANGE * NODE_SUPPRESS_RANGE) {
                return;
            }
        }

        String key = tierId + "|village|" + village.getX() + "|" + village.getZ();
        nearby.add(key);
        if (data.countForSite(key) == 0 && !data.pending.containsKey(key)) {
            data.pending.put(key, new VehicleSpawnData.PendingSite(
                    key, tierId, village.getX(), village.getZ(), true, tier.carsPerSite()));
            SableMobInteractions.LOGGER.info("Queued airship site {}", key);
            data.setDirty();
        }
    }
}