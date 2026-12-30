package com.eviesaurr.sablemobinteractions.sublevel;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class SubLevelPortalWatcher {

    private static final boolean ENABLED = true;
    private static final boolean TRANSFER = true;
    private static final int SCAN_INTERVAL_TICKS = 2;
    private static final int MAX_SEARCH_RADIUS = 128;
    private static final long MIN_BLOCK_TICKS = 200L;

    private static final Map<UUID, BlockPos> INSIDE = new HashMap<>();
    private static final Map<UUID, Block> BLOCKED = new HashMap<>();

    private record Block(ResourceKey<Level> level, long until) {
    }

    private record Pending(ServerLevel level, ServerSubLevel subLevel, BlockPos portal) {
    }

    private SubLevelPortalWatcher() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        SubLevelPortalTransfer.tickMounts(server);
        if (!ENABLED || server.getTickCount() % SCAN_INTERVAL_TICKS != 0) {
            return;
        }
        long now = server.getTickCount();
        Set<UUID> seen = new HashSet<>();
        List<Pending> pending = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension() != Level.OVERWORLD && level.dimension() != Level.NETHER) {
                continue;
            }
            scan(level, now, seen, pending);
        }
        INSIDE.entrySet().removeIf(entry -> {
            if (seen.contains(entry.getKey())) {
                return false;
            }
            SableMobInteractions.LOGGER.info("Sub-level {} left portal at {}", entry.getKey(), entry.getValue());
            return true;
        });
        if (!TRANSFER) {
            return;
        }
        for (Pending item : pending) {
            UUID id = item.subLevel().getUniqueId();
            INSIDE.remove(id);
            ResourceKey<Level> destination = item.level().dimension() == Level.OVERWORLD ? Level.NETHER : Level.OVERWORLD;
            if (SubLevelPortalTransfer.transfer(server, item.level(), item.subLevel(), item.portal())) {
                BLOCKED.put(id, new Block(destination, now + MIN_BLOCK_TICKS));
            }
        }
    }

    private static void scan(ServerLevel level, long now, Set<UUID> seen, List<Pending> pending) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        for (ServerSubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved()) {
                continue;
            }
            UUID id = subLevel.getUniqueId();
            Block block = BLOCKED.get(id);
            if (block != null && block.level() != level.dimension()) {
                continue;
            }
            Optional<BlockPos> portal = findOverlappingPortal(level, subLevel);
            if (portal.isEmpty()) {
                if (block != null && now >= block.until()) {
                    BLOCKED.remove(id);
                }
                continue;
            }
            seen.add(id);
            if (block != null) {
                continue;
            }
            if (INSIDE.put(id, portal.get()) == null) {
                SableMobInteractions.LOGGER.info("Sub-level {} entered portal at {} in {}", id, portal.get(), level.dimension().location());
                pending.add(new Pending(level, subLevel, portal.get()));
            }
        }
    }

    private static Optional<BlockPos> findOverlappingPortal(ServerLevel level, ServerSubLevel subLevel) {
        BoundingBox3dc bounds = subLevel.boundingBox();
        double halfDiagonal = 0.5D * Math.sqrt(bounds.width() * bounds.width() + bounds.height() * bounds.height() + bounds.length() * bounds.length());
        int radius = (int) Math.min(MAX_SEARCH_RADIUS, Math.ceil(halfDiagonal) + 1);
        var center = bounds.center();
        BlockPos centerPos = BlockPos.containing(center.x, center.y, center.z);
        BoundingBox3ic local = subLevel.getPlot().getBoundingBox();
        return level.getPoiManager()
                .getInRange(holder -> holder.is(PoiTypes.NETHER_PORTAL), centerPos, radius, PoiManager.Occupancy.ANY)
                .map(PoiRecord::getPos)
                .filter(pos -> overlaps(subLevel, local, pos))
                .findFirst();
    }

    private static boolean overlaps(ServerSubLevel subLevel, BoundingBox3ic local, BlockPos portalPos) {
        Vec3 point = subLevel.logicalPose().transformPositionInverse(Vec3.atCenterOf(portalPos));
        return point.x >= local.minX() - 0.5D && point.x <= local.maxX() + 1.5D
                && point.y >= local.minY() - 0.5D && point.y <= local.maxY() + 1.5D
                && point.z >= local.minZ() - 0.5D && point.z <= local.maxZ() + 1.5D;
    }
}