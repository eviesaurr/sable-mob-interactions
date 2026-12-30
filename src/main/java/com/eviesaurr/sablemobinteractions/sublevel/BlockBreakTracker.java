package com.eviesaurr.sablemobinteractions.sublevel;

import com.eviesaurr.sablemobinteractions.config.Config;
import com.eviesaurr.sablemobinteractions.network.BlockCrackPayload;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BlockBreakTracker {

    public static final int HITS_TO_BREAK = 16;
    private static final int MIN_PARTICLES = 9;
    private static final int PARTICLES_PER_STAGE = 2;
    private static final long REPAIR_TICKS = 1200L;
    private static final long REFRESH_TICKS = 200L;
    private static final double SYNC_RADIUS = 128.0D;

    private static final class Entry {
        private final ServerLevel level;
        private final SubLevel subLevel;
        private final BlockPos localPos;
        private final BlockPos rawPos;
        private int hits;
        private int stage;
        private long lastHit;
        private long lastRefresh;

        private Entry(ServerLevel level, SubLevel subLevel, BlockPos localPos, BlockPos rawPos) {
            this.level = level;
            this.subLevel = subLevel;
            this.localPos = localPos;
            this.rawPos = rawPos;
        }
    }

    private static final Map<UUID, Map<BlockPos, Entry>> entries = new ConcurrentHashMap<>();

    public record HitResult(int hits, boolean broke) {}

    public static int getHits(SubLevel subLevel, BlockPos localPos) {
        Map<BlockPos, Entry> map = entries.get(subLevel.getUniqueId());
        if (map == null) {
            return 0;
        }
        Entry entry = map.get(localPos);
        return entry == null ? 0 : entry.hits;
    }

    public static HitResult registerHit(SubLevel subLevel, BlockPos localPos, Entity source) {
        if (!(source.level() instanceof ServerLevel serverLevel)) {
            return new HitResult(0, false);
        }
        long now = serverLevel.getGameTime();
        BlockPos rawPos = SubLevelInteraction.toRawBlockPos(subLevel, localPos);

        Map<BlockPos, Entry> map = entries.computeIfAbsent(subLevel.getUniqueId(), id -> new ConcurrentHashMap<>());
        Entry entry = map.computeIfAbsent(localPos, pos -> new Entry(serverLevel, subLevel, pos, rawPos));
        entry.hits++;
        entry.lastHit = now;

        int hitsNeeded = HITS_TO_BREAK;
        if (com.eviesaurr.sablemobinteractions.compat.BigCannonsCompat.isLoaded()
                && Config.SCALE_HITS_BY_HARDNESS.get()) {
            var state = serverLevel.getBlockState(rawPos);
            double multiplier = com.eviesaurr.sablemobinteractions.compat.BigCannonsCompat.getHitMultiplier(
                    serverLevel, state, rawPos);
            hitsNeeded = Math.max(1, (int) (HITS_TO_BREAK * multiplier));
        }

        int stage = Math.min(9, (entry.hits * 10) / hitsNeeded);

        Vec3 renderWorldPos = SubLevelInteraction.localToWorld(subLevel, localPos);

        BlockState visualState = serverLevel.getBlockState(rawPos);
        if (!visualState.isAir()) {
            int particleCount = MIN_PARTICLES + (stage * PARTICLES_PER_STAGE);
            serverLevel.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, visualState),
                    renderWorldPos.x, renderWorldPos.y, renderWorldPos.z,
                    particleCount, 0.3, 0.3, 0.3, 0.0
            );
        }

        boolean broke = entry.hits >= hitsNeeded;
        if (broke) {
            sendCrack(entry, -1);
            serverLevel.destroyBlock(rawPos, true, source);
            map.remove(localPos);
        } else {
            entry.stage = stage;
            entry.lastRefresh = now;
            sendCrack(entry, stage);
        }
        return new HitResult(entry.hits, broke);
    }

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        Iterator<Map.Entry<UUID, Map<BlockPos, Entry>>> subLevels = entries.entrySet().iterator();
        while (subLevels.hasNext()) {
            Map<BlockPos, Entry> map = subLevels.next().getValue();
            Iterator<Entry> iterator = map.values().iterator();
            while (iterator.hasNext()) {
                Entry entry = iterator.next();
                if (entry.level != level) {
                    continue;
                }
                if (entry.subLevel.isRemoved() || level.getBlockState(entry.rawPos).isAir()) {
                    iterator.remove();
                    if (!entry.subLevel.isRemoved()) {
                        sendCrack(entry, -1);
                    }
                    continue;
                }
                if (now - entry.lastHit >= REPAIR_TICKS) {
                    iterator.remove();
                    sendCrack(entry, -1);
                    continue;
                }
                if (now - entry.lastRefresh >= REFRESH_TICKS) {
                    entry.lastRefresh = now;
                    sendCrack(entry, entry.stage);
                }
            }
            if (map.isEmpty()) {
                subLevels.remove();
            }
        }
    }

    private static void sendCrack(Entry entry, int stage) {
        Vec3 world = SubLevelInteraction.localToWorld(entry.subLevel, entry.localPos);
        int id = 0x40000000 | (Long.hashCode(entry.rawPos.asLong()) & 0x3FFFFFFF);
        PacketDistributor.sendToPlayersNear(entry.level, null, world.x, world.y, world.z, SYNC_RADIUS,
                new BlockCrackPayload(id, entry.rawPos, stage));
    }

    public static void clearSubLevel(UUID subLevelId) {
        entries.remove(subLevelId);
    }
}