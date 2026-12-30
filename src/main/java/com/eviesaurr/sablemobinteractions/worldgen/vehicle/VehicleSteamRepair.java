package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlock;
import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock;
import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlockEntity;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VehicleSteamRepair {

    private static final ResourceLocation SHAFT_ID = ResourceLocation.fromNamespaceAndPath("create", "shaft");
    private static final ResourceLocation POWERED_SHAFT_ID = ResourceLocation.fromNamespaceAndPath("create", "powered_shaft");

    private static final long[] PASS_AGES = {40L, 120L, 240L};

    private static final Map<UUID, Long> FIRST_SEEN = new HashMap<>();
    private static final Map<UUID, Integer> PASSES_RUN = new HashMap<>();

    private VehicleSteamRepair() {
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

        List<BlockPos> engines = new ArrayList<>();
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) {
                continue;
            }
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                if (level.getBlockEntity(pos) instanceof SteamEngineBlockEntity) {
                    engines.add(pos.immutable());
                }
            }
        }

        for (BlockPos enginePos : engines) {
            BlockState engine = level.getBlockState(enginePos);
            if (!(engine.getBlock() instanceof SteamEngineBlock)) {
                continue;
            }
            BlockPos shaftPos = SteamEngineBlock.getShaftPos(engine, enginePos);
            BlockState shaft = level.getBlockState(shaftPos);

            if (shaft.getBlock() == BuiltInRegistries.BLOCK.get(SHAFT_ID) && SteamEngineBlock.isShaftValid(engine, shaft)) {
                level.setBlock(shaftPos, PoweredShaftBlock.getEquivalent(shaft), 3);
            } else if (shaft.isAir()) {
                Direction.Axis axis = guessAxis(level, engine, shaftPos);
                if (axis == null) {
                    SableMobInteractions.LOGGER.warn("Steam engine at {} has no shaft at {} and no neighbour to infer its axis from", enginePos, shaftPos);
                    continue;
                }
                level.setBlock(shaftPos, BuiltInRegistries.BLOCK.get(POWERED_SHAFT_ID).defaultBlockState().setValue(PoweredShaftBlock.AXIS, axis), 3);
            }
        }
    }

    private static Direction.Axis guessAxis(ServerLevel level, BlockState engine, BlockPos shaftPos) {
        Direction.Axis facingAxis = SteamEngineBlock.getFacing(engine).getAxis();
        Direction.Axis best = null;
        int bestScore = 0;
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (axis == facingAxis) {
                continue;
            }
            int score = 0;
            for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                BlockState neighbour = level.getBlockState(shaftPos.relative(Direction.fromAxisAndDirection(axis, sign)));
                if (neighbour.hasProperty(BlockStateProperties.AXIS) && neighbour.getValue(BlockStateProperties.AXIS) == axis) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = axis;
            }
        }
        return best;
    }
}