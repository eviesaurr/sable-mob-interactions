package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VehicleRedstoneRefresh {

    private static final long[] PASS_AGES = {60L, 200L, 400L};

    private static final Map<UUID, Long> FIRST_SEEN = new HashMap<>();
    private static final Map<UUID, Integer> PASSES_RUN = new HashMap<>();

    private VehicleRedstoneRefresh() {
    }

    public static void tick(ServerLevel level, SubLevel subLevel) {
        UUID id = subLevel.getUniqueId();
        int run = PASSES_RUN.getOrDefault(id, 0);
        if (run >= PASS_AGES.length) {
            return;
        }
        long now = level.getGameTime();
        long first = FIRST_SEEN.computeIfAbsent(id, key -> now);
        if (now - first < PASS_AGES[run]) {
            return;
        }
        PASSES_RUN.put(id, run + 1);

        AABB bounds = subLevel.getPlot().getBoundingBox().toAABB();
        List<BlockPos> sources = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                Mth.floor(bounds.minX), Mth.floor(bounds.minY), Mth.floor(bounds.minZ),
                Mth.ceil(bounds.maxX), Mth.ceil(bounds.maxY), Mth.ceil(bounds.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.isSignalSource() || isLever(state)) {
                sources.add(pos.immutable());
            }
        }

        for (BlockPos pos : sources) {
            BlockState state = level.getBlockState(pos);
            level.updateNeighborsAt(pos, state.getBlock());
            for (Direction direction : Direction.values()) {
                BlockPos neighbour = pos.relative(direction);
                BlockState neighbourState = level.getBlockState(neighbour);
                if (!neighbourState.isAir()) {
                    level.updateNeighborsAt(neighbour, neighbourState.getBlock());
                }
            }
        }
    }

    private static boolean isLever(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return path.contains("lever");
    }
}