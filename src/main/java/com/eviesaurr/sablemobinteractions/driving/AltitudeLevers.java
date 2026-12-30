package com.eviesaurr.sablemobinteractions.driving;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AltitudeLevers {

    private static final String LEVER_CLASS = "dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity";
    private static final long RESCAN_TICKS = 200L;
    private static final long STEP_TICKS = 4L;

    private static final Map<UUID, List<BlockPos>> LEVERS = new HashMap<>();
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();
    private static final Map<UUID, Long> LAST_STEP = new HashMap<>();

    private static Method setSignal;
    private static Method getState;
    private static boolean lookedUp;

    private AltitudeLevers() {
    }

    public static void apply(ServerLevel level, SubLevel subLevel, int desired) {
        if (!resolve()) {
            return;
        }
        UUID id = subLevel.getUniqueId();
        long now = level.getGameTime();

        List<BlockPos> levers = LEVERS.get(id);
        Long scanned = LAST_SCAN.get(id);
        if (levers == null || levers.isEmpty() || scanned == null || now - scanned >= RESCAN_TICKS) {
            levers = scan(level, subLevel);
            LEVERS.put(id, levers);
            LAST_SCAN.put(id, now);
        }

        Long last = LAST_STEP.get(id);
        if (last != null && now - last < STEP_TICKS) {
            return;
        }

        boolean changed = false;
        for (BlockPos pos : levers) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity == null || !entity.getClass().getName().equals(LEVER_CLASS)) {
                continue;
            }
            try {
                int current = (int) getState.invoke(entity);
                if (current == desired) {
                    continue;
                }
                int next = current + Integer.signum(desired - current);
                boolean inverted = isInverted(entity.getBlockState());
                setSignal.invoke(entity, inverted ? 15 - next : next);
                changed = true;
            } catch (Throwable ignored) {
            }
        }
        if (changed) {
            LAST_STEP.put(id, now);
        }
    }

    private static List<BlockPos> scan(ServerLevel level, SubLevel subLevel) {
        List<BlockPos> found = new ArrayList<>();
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) {
                continue;
            }
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                BlockEntity entity = level.getBlockEntity(pos);
                if (entity != null && entity.getClass().getName().equals(LEVER_CLASS)) {
                    found.add(pos.immutable());
                }
            }
        }
        return found;
    }

    private static boolean isInverted(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof BooleanProperty bool && bool.getName().equals("inverted")) {
                return state.getValue(bool);
            }
        }
        return false;
    }

    private static boolean resolve() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                Class<?> type = Class.forName(LEVER_CLASS);
                setSignal = type.getMethod("setSignal", int.class);
                getState = type.getMethod("getState");
            } catch (Throwable t) {
                setSignal = null;
                getState = null;
            }
        }
        return setSignal != null && getState != null;
    }
}