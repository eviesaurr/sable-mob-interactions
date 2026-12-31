package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.eviesaurr.sablemobinteractions.block.MobTransmitterBlockEntity;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleStructureGenerator;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSubLevels;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class StrayMotorCuller {

    private static final boolean ENABLED = true;
    private static final ResourceLocation MOTOR_ID = ResourceLocation.fromNamespaceAndPath("create", "creative_motor");
    private static final int SCAN_INTERVAL_TICKS = 10;

    private static final Set<UUID> MARKED = new HashSet<>();

    private StrayMotorCuller() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!ENABLED || server.getTickCount() % SCAN_INTERVAL_TICKS != 0) {
            return;
        }
        Block motor = BuiltInRegistries.BLOCK.get(MOTOR_ID);
        for (ServerLevel level : server.getAllLevels()) {
            scan(level, motor);
        }
    }

    private static boolean isRestricted(ServerLevel level, BlockPos pos, Block motor) {
        if (motor != Blocks.AIR && level.getBlockState(pos).is(motor)) {
            return true;
        }
        return level.getBlockEntity(pos) instanceof MobTransmitterBlockEntity;
    }

    private static void scan(ServerLevel level, Block motor) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        Set<UUID> vehicles = VehicleSubLevels.vehicleIds(level);
        MARKED.retainAll(vehicles);
        List<SubLevel> tagged = new ArrayList<>();
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved()) {
                continue;
            }
            UUID id = subLevel.getUniqueId();
            boolean tracked = vehicles.contains(id);
            if (tracked && MARKED.contains(id)) {
                continue;
            }
            List<BlockPos> marked = new ArrayList<>();
            for (var holder : subLevel.getPlot().getLoadedChunks()) {
                var chunk = holder.getChunk();
                if (chunk == null) {
                    continue;
                }
                for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                    if (!isRestricted(level, pos, motor)) {
                        continue;
                    }
                    BlockEntity entity = level.getBlockEntity(pos);
                    if (entity == null) {
                        continue;
                    }
                    if (tracked) {
                        entity.setData(VehiclePartMarker.MARK.get(), Boolean.TRUE);
                    } else if (entity.hasData(VehiclePartMarker.MARK.get())) {
                        marked.add(pos.immutable());
                    }
                }
            }
            if (tracked) {
                MARKED.add(id);
                continue;
            }
            if (!marked.isEmpty()) {
                tagged.add(subLevel);
            }
            for (BlockPos pos : marked) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        for (SubLevel subLevel : tagged) {
            VehicleStructureGenerator.purgeOrphanedVehicle(level, subLevel);
        }
    }
}