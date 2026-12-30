package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class VehicleBoilerFill {

    private static final long[] PASS_AGES = {20L, 60L, 120L};
    private static final double FILL_FRACTION = 0.5;

    private static final Map<UUID, Long> FIRST_SEEN = new HashMap<>();
    private static final Map<UUID, Integer> PASSES_RUN = new HashMap<>();

    private VehicleBoilerFill() {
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

        int filled = 0;
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) {
                continue;
            }
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                if (!(level.getBlockEntity(pos) instanceof FluidTankBlockEntity tank) || !tank.isController()) {
                    continue;
                }
                var inventory = tank.getTankInventory();
                if (!inventory.getFluid().isEmpty() || inventory.getCapacity() <= 0) {
                    continue;
                }
                int amount = (int) (inventory.getCapacity() * FILL_FRACTION);
                int accepted = inventory.fill(new FluidStack(Fluids.WATER, amount), IFluidHandler.FluidAction.EXECUTE);
                if (accepted > 0) {
                    filled++;
                    tank.notifyUpdate();
                }
            }
        }
    }
}