package com.eviesaurr.sablemobinteractions.sublevel;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.index.SableTags;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import dev.ryanhcode.sable.util.SableNBTUtils;
import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.portal.PortalForcer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

public final class SubLevelPortalTransfer {

    private static final Set<String> POSITIONED_LISTS = Set.of("block_entities", "block_ticks", "fluid_ticks");

    private record Carried(CompoundTag tag, List<Entity> members, List<ServerPlayer> riders) {
    }

    private record PortalInfo(Vec3 center, Direction.Axis axis) {
    }

    private record Ride(ServerPlayer player, UUID vehicle, UUID root, Vec3 seat, CompoundTag rootTag) {
    }

    private record PendingMount(ServerPlayer player, ServerLevel level, UUID vehicle, UUID root, CompoundTag rootTag, long due) {
    }

    private static final boolean CARRY_RIDERS = true;
    private static final int MOUNT_DELAY_TICKS = 10;
    private static final List<PendingMount> PENDING_MOUNTS = new ArrayList<>();

    private SubLevelPortalTransfer() {
    }

    public static boolean transfer(MinecraftServer server, ServerLevel source, ServerSubLevel subLevel, BlockPos entryPortal) {
        ServerLevel target = targetFor(server, source);
        if (target == null) {
            return false;
        }
        ServerSubLevelContainer sourceContainer = SubLevelContainer.getContainer(source);
        ServerSubLevelContainer targetContainer = SubLevelContainer.getContainer(target);
        if (sourceContainer == null || targetContainer == null) {
            return false;
        }
        UUID id = subLevel.getUniqueId();
        if (targetContainer.getSubLevel(id) != null) {
            SableMobInteractions.LOGGER.warn("Portal transfer of {} skipped, a sub-level with that id already exists in {}", id, target.dimension().location());
            return false;
        }
        if (targetContainer.getHoldingChunkMap().getHoldingSubLevel(id) != null) {
            SableMobInteractions.LOGGER.warn("Portal transfer of {} found a stale saved copy in {}", id, target.dimension().location());
        }
        SubLevelData data = SubLevelSerializer.toData(subLevel, List.of());
        CompoundTag original = data.fullTag().copy();
        CompoundTag tag = data.fullTag();

        CompoundTag plot = tag.getCompound("plot");
        int plotX = plot.getInt("plot_x");
        int plotZ = plot.getInt("plot_z");
        int[] slot = findFreeSlot(targetContainer, plotX, plotZ);
        if (slot == null) {
            SableMobInteractions.LOGGER.warn("Portal transfer of {} skipped, no free plot slot in {}", id, target.dimension().location());
            return false;
        }
        int blockSize = 16 << targetContainer.getLogPlotSize();
        int deltaX = (slot[0] - plotX) * blockSize;
        int deltaZ = (slot[1] - plotZ) * blockSize;
        plot.putInt("plot_x", slot[0]);
        plot.putInt("plot_z", slot[1]);

        int deltaY = target.getMinBuildHeight() - source.getMinBuildHeight();
        Pose3d pose = SableNBTUtils.readPose3d(tag.getCompound("pose"));
        double scale = source.dimensionType().coordinateScale() / target.dimensionType().coordinateScale();
        PortalInfo entry = portalInfo(source, entryPortal);
        PortalInfo exit = entry == null ? null : findExit(target, source, entryPortal, entry, scale);
        double rotation = 0.0D;
        if (entry != null && exit != null) {
            Vector3d offset = new Vector3d(pose.position().x - entry.center().x, pose.position().y - entry.center().y, pose.position().z - entry.center().z);
            if (entry.axis() != exit.axis()) {
                rotation = Math.PI / 2.0D;
            }
            Quaterniond turn = new Quaterniond().rotationY(rotation);
            double inSide = entry.axis() == Direction.Axis.X ? offset.z : offset.x;
            turn.transform(offset);
            if (Math.abs(inSide) >= 0.5D) {
                if (exit.axis() == Direction.Axis.X) {
                    offset.z = -offset.z;
                } else {
                    offset.x = -offset.x;
                }
            }
            pose.position().set(exit.center().x + offset.x, exit.center().y + offset.y, exit.center().z + offset.z);
            Quaterniond orientation = new Quaterniond(turn).mul(pose.orientation());
            pose.orientation().set(orientation);
        } else {
            pose.position().x *= scale;
            pose.position().z *= scale;
            pose.position().y = clampHeight(target, pose.position().y);
        }
        String problem = clearanceProblem(source, subLevel, target, pose);
        if (problem != null) {
            SableMobInteractions.LOGGER.info("Portal transfer of {} blocked: {}", id, problem);
            notifyBlocked(source, subLevel, "Portal block - " + problem);
            return false;
        }
        float yawDelta = (float) -Math.toDegrees(rotation);
        pose.rotationPoint().x += deltaX;
        pose.rotationPoint().y += deltaY;
        pose.rotationPoint().z += deltaZ;
        tag.put("pose", SableNBTUtils.writePose3d(pose));
        shiftPositions(tag.getCompound("plot"), deltaX, deltaY, deltaZ);

        List<Carried> carried = collectCarried(source, subLevel);
        List<Ride> rides = collectRides(carried);
        for (Ride ride : rides) {
            ride.player().stopRiding();
        }
        for (Carried item : carried) {
            for (int index = item.members().size() - 1; index >= 0; index--) {
                item.members().get(index).discard();
            }
        }

        sourceContainer.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);

        ServerSubLevel loaded = SubLevelSerializer.fullyLoad(target, data);
        if (loaded == null) {
            SableMobInteractions.LOGGER.warn("Portal transfer of {} failed to load in {}, restoring", id, target.dimension().location());
            SubLevelData restore = SubLevelSerializer.fromData(original);
            ServerSubLevel restored = SubLevelSerializer.fullyLoad(source, restore);
            spawn(source, carried, rides, 0, 0, 0);
            remount(source, restored, rides, 0, 0, 0, 0.0F);
            return false;
        }
        spawn(target, carried, rides, deltaX, deltaY, deltaZ);
        remount(target, loaded, rides, deltaX, deltaY, deltaZ, yawDelta);
        moveSpawnRecord(source, target, id);
        SableMobInteractions.LOGGER.info("Sub-level {} carried {} entities and {} riders", id, carried.size(), rides.size());
        var box = loaded.boundingBox();
        SableMobInteractions.LOGGER.info("Sub-level {} moved from {} to {}, plot {},{} to {},{}, pose {}, world bounds y {} to {}",
                id, source.dimension().location(), target.dimension().location(), plotX, plotZ, slot[0], slot[1], pose.position(), box.minY(), box.maxY());
        SableMobInteractions.LOGGER.info("Sub-levels now: {} {} | {} {}", source.dimension().location(), describe(sourceContainer), target.dimension().location(), describe(targetContainer));
        return true;
    }

    private static List<Carried> collectCarried(ServerLevel source, ServerSubLevel subLevel) {
        BoundingBox3ic local = subLevel.getPlot().getBoundingBox();
        AABB box = new AABB(local.minX() - 2, local.minY() - 2, local.minZ() - 2, local.maxX() + 3, local.maxY() + 3, local.maxZ() + 3);
        for (ServerPlayer player : source.players()) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null) {
                SableMobInteractions.LOGGER.info("Player {} is riding {} at {}, plot box {}", player.getName().getString(), EntityType.getKey(vehicle.getType()), vehicle.position(), box);
            }
        }
        List<Entity> roots = new ArrayList<>();
        for (Entity entity : source.getAllEntities()) {
            if (entity instanceof Player || entity.isRemoved() || entity.isPassenger()) {
                continue;
            }
            if (!box.contains(entity.position())) {
                continue;
            }
            if (!CARRY_RIDERS && hasPlayerPassenger(entity)) {
                continue;
            }
            if (entity.getType().is(SableTags.DESTROY_WITH_SUB_LEVEL) && !hasPlayerPassenger(entity)) {
                SableMobInteractions.LOGGER.info("Leaving {} to Sable", EntityType.getKey(entity.getType()));
                continue;
            }
            roots.add(entity);
        }
        List<Carried> result = new ArrayList<>();
        for (Entity root : roots) {
            CompoundTag tag = new CompoundTag();
            if (!root.save(tag)) {
                continue;
            }
            List<Entity> members = new ArrayList<>();
            List<ServerPlayer> riders = new ArrayList<>();
            members.add(root);
            for (Entity passenger : root.getIndirectPassengers()) {
                if (passenger instanceof ServerPlayer player) {
                    riders.add(player);
                } else {
                    members.add(passenger);
                }
            }
            result.add(new Carried(tag, members, riders));
        }
        return result;
    }

    private static void moveSpawnRecord(ServerLevel source, ServerLevel target, UUID id) {
        VehicleSpawnData from = VehicleSpawnData.get(source);
        VehicleSpawnData to = VehicleSpawnData.get(target);
        var iterator = from.active.iterator();
        while (iterator.hasNext()) {
            VehicleSpawnData.ActiveVehicle vehicle = iterator.next();
            if (id.equals(vehicle.subLevelId)) {
                iterator.remove();
                vehicle.unseenTicks = 0;
                vehicle.missingPasses = 0;
                to.active.add(vehicle);
                from.setDirty();
                to.setDirty();
                SableMobInteractions.LOGGER.info("Moved vehicle spawn record for {} from {} to {}", id, source.dimension().location(), target.dimension().location());
                return;
            }
        }
    }

    private static boolean hasPlayerPassenger(Entity entity) {
        for (Entity passenger : entity.getIndirectPassengers()) {
            if (passenger instanceof Player) {
                return true;
            }
        }
        return false;
    }

    private static List<Ride> collectRides(List<Carried> carried) {
        List<Ride> rides = new ArrayList<>();
        for (Carried item : carried) {
            UUID root = item.members().get(0).getUUID();
            for (ServerPlayer player : item.riders()) {
                Entity vehicle = player.getVehicle();
                if (vehicle != null) {
                    rides.add(new Ride(player, vehicle.getUUID(), root, vehicle.position(), item.tag()));
                }
            }
        }
        return rides;
    }

    private static void spawn(ServerLevel level, List<Carried> carried, List<Ride> rides, int deltaX, int deltaY, int deltaZ) {
        Set<UUID> ridden = new java.util.HashSet<>();
        for (Ride ride : rides) {
            ridden.add(ride.root());
        }
        for (Carried item : carried) {
            if (ridden.contains(item.members().get(0).getUUID())) {
                continue;
            }
            spawnTag(level, item.tag(), deltaX, deltaY, deltaZ);
        }
    }

    private static void spawnTag(ServerLevel level, CompoundTag source, int deltaX, int deltaY, int deltaZ) {
        CompoundTag tag = source.copy();
        shiftEntityTag(tag, deltaX, deltaY, deltaZ);
        Entity entity = EntityType.loadEntityRecursive(tag, level, Function.identity());
        if (entity == null || !level.tryAddFreshEntityWithPassengers(entity)) {
            SableMobInteractions.LOGGER.warn("Could not place carried entity {} in {}", tag.getString("id"), level.dimension().location());
        }
    }

    private static void remount(ServerLevel level, ServerSubLevel ship, List<Ride> rides, int deltaX, int deltaY, int deltaZ, float yawDelta) {
        long due = level.getServer().getTickCount() + MOUNT_DELAY_TICKS;
        for (Ride ride : rides) {
            ServerPlayer player = ride.player();
            if (ship != null) {
                Vec3 plotSeat = ride.seat().add(deltaX, deltaY, deltaZ);
                Vec3 world = ship.logicalPose().transformPosition(plotSeat);
                Vec3 arrival = new Vec3(world.x, world.y + 1.0D, world.z);
                if (player.serverLevel() == level) {
                    player.connection.teleport(arrival.x, arrival.y, arrival.z, player.getYRot() + yawDelta, player.getXRot());
                } else {
                    Entity moved = player.changeDimension(new DimensionTransition(level, arrival, Vec3.ZERO, player.getYRot() + yawDelta, player.getXRot(), DimensionTransition.DO_NOTHING));
                    SableMobInteractions.LOGGER.info("changeDimension returned {}, player level is {}", moved, player.serverLevel().dimension().location());
                    if (player.serverLevel() != level) {
                        player.teleportTo(level, arrival.x, arrival.y, arrival.z, player.getYRot() + yawDelta, player.getXRot());
                        SableMobInteractions.LOGGER.info("teleportTo fallback used, player level is {}", player.serverLevel().dimension().location());
                    }
                }
                SableMobInteractions.LOGGER.info("Rider {} placed at {}, now in {} at {}", player.getName().getString(), arrival, player.serverLevel().dimension().location(), player.position());
            }
            player.setPortalCooldown(MOUNT_DELAY_TICKS + 60);
            PENDING_MOUNTS.add(new PendingMount(player, level, ride.vehicle(), ride.root(), ride.rootTag().copy(), due));
            if (deltaX != 0 || deltaY != 0 || deltaZ != 0) {
                shiftEntityTag(PENDING_MOUNTS.get(PENDING_MOUNTS.size() - 1).rootTag(), deltaX, deltaY, deltaZ);
            }
        }
    }

    public static void tickMounts(MinecraftServer server) {
        if (PENDING_MOUNTS.isEmpty()) {
            return;
        }
        long now = server.getTickCount();
        List<PendingMount> due = new ArrayList<>();
        PENDING_MOUNTS.removeIf(mount -> {
            if (now < mount.due()) {
                return false;
            }
            due.add(mount);
            return true;
        });
        for (PendingMount mount : due) {
            ServerPlayer player = mount.player();
            if (player.isRemoved() || player.serverLevel() != mount.level()) {
                SableMobInteractions.LOGGER.warn("Not mounting {}, removed {} level {} expected {}", player.getName().getString(), player.isRemoved(), player.serverLevel().dimension().location(), mount.level().dimension().location());
                continue;
            }
            if (mount.level().getEntity(mount.root()) == null) {
                spawnTag(mount.level(), mount.rootTag(), 0, 0, 0);
            }
            Entity vehicle = mount.level().getEntity(mount.vehicle());
            if (vehicle != null) {
                SableMobInteractions.LOGGER.info("Mounting {} in {} at {}, seat at {}", player.getName().getString(), player.serverLevel().dimension().location(), player.position(), vehicle.position());
                player.startRiding(vehicle, true);
                player.setPortalCooldown(60);
                SableMobInteractions.LOGGER.info("Mounted {} riding {} at {}", player.getName().getString(), player.getVehicle() != null, player.position());
            } else {
                SableMobInteractions.LOGGER.warn("Seat {} was not found to mount {}", mount.vehicle(), player.getName().getString());
            }
        }
    }

    private static void shiftEntityTag(CompoundTag tag, int deltaX, int deltaY, int deltaZ) {
        ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
        if (pos.size() == 3) {
            ListTag shifted = new ListTag();
            shifted.add(DoubleTag.valueOf(pos.getDouble(0) + deltaX));
            shifted.add(DoubleTag.valueOf(pos.getDouble(1) + deltaY));
            shifted.add(DoubleTag.valueOf(pos.getDouble(2) + deltaZ));
            tag.put("Pos", shifted);
        }
        shiftEntry(tag, "TileX", deltaX);
        shiftEntry(tag, "TileY", deltaY);
        shiftEntry(tag, "TileZ", deltaZ);
        ListTag passengers = tag.getList("Passengers", Tag.TAG_COMPOUND);
        for (Tag element : passengers) {
            if (element instanceof CompoundTag passenger) {
                shiftEntityTag(passenger, deltaX, deltaY, deltaZ);
            }
        }
    }

    private static String describe(ServerSubLevelContainer container) {
        StringBuilder builder = new StringBuilder("[");
        for (ServerSubLevel entry : container.getAllSubLevels()) {
            var position = entry.logicalPose().position();
            builder.append(entry.getUniqueId().toString(), 0, 8)
                    .append(entry.isRemoved() ? "(removed)" : "")
                    .append('@').append(entry.getPlot().plotPos.x).append(',').append(entry.getPlot().plotPos.z)
                    .append(String.format(" y%.0f ", position.y()))
                    .append(' ');
        }
        return builder.append(']').toString();
    }

    private static int[] findFreeSlot(ServerSubLevelContainer container, int preferredX, int preferredZ) {
        BitSet occupancy = container.getOccupancy();
        if (isFree(container, occupancy, preferredX, preferredZ)) {
            return new int[]{preferredX, preferredZ};
        }
        int side = 1 << container.getLogSideLength();
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                if (isFree(container, occupancy, x, z)) {
                    return new int[]{x, z};
                }
            }
        }
        return null;
    }

    private static boolean isFree(ServerSubLevelContainer container, BitSet occupancy, int x, int z) {
        int side = 1 << container.getLogSideLength();
        if (x < 0 || z < 0 || x >= side || z >= side) {
            return false;
        }
        return !occupancy.get(container.getIndex(x, z)) && container.getSubLevel(x, z) == null;
    }

    private static void shiftPositions(Tag tag, int deltaX, int deltaY, int deltaZ) {
        if (deltaX == 0 && deltaY == 0 && deltaZ == 0) {
            return;
        }
        if (tag instanceof CompoundTag compound) {
            for (String key : new ArrayList<>(compound.getAllKeys())) {
                Tag child = compound.get(key);
                if (child instanceof ListTag list && POSITIONED_LISTS.contains(key)) {
                    for (Tag element : list) {
                        if (element instanceof CompoundTag entry) {
                            shiftEntry(entry, "x", deltaX);
                            shiftEntry(entry, "y", deltaY);
                            shiftEntry(entry, "z", deltaZ);
                        }
                    }
                } else if (child != null) {
                    shiftPositions(child, deltaX, deltaY, deltaZ);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag element : list) {
                shiftPositions(element, deltaX, deltaY, deltaZ);
            }
        }
    }

    private static void shiftEntry(CompoundTag entry, String key, int delta) {
        if (delta != 0 && entry.contains(key, Tag.TAG_ANY_NUMERIC)) {
            entry.putInt(key, entry.getInt(key) + delta);
        }
    }

    private static PortalInfo portalInfo(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.NETHER_PORTAL)) {
            return null;
        }
        Direction.Axis axis = state.getOptionalValue(NetherPortalBlock.AXIS).orElse(Direction.Axis.X);
        BlockUtil.FoundRectangle rectangle = BlockUtil.getLargestRectangleAround(pos, axis, 21, Direction.Axis.Y, 21, candidate -> level.getBlockState(candidate) == state);
        return new PortalInfo(rectangleCenter(rectangle, axis), axis);
    }

    private static PortalInfo findExit(ServerLevel target, ServerLevel source, BlockPos entryPortal, PortalInfo entry, double scale) {
        WorldBorder border = target.getWorldBorder();
        BlockPos exitPos = border.clampToBounds(entry.center().x * scale, entry.center().y, entry.center().z * scale);
        target.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(exitPos), 3, exitPos);
        PortalForcer forcer = target.getPortalForcer();
        Optional<BlockPos> found = forcer.findClosestPortalPosition(exitPos, target.dimension() == Level.NETHER, border);
        if (found.isPresent()) {
            return portalInfo(target, found.get());
        }
        Optional<BlockUtil.FoundRectangle> created = forcer.createPortal(exitPos, entry.axis());
        return created.map(rectangle -> new PortalInfo(rectangleCenter(rectangle, entry.axis()), entry.axis())).orElse(null);
    }

    private static String clearanceProblem(ServerLevel source, ServerSubLevel subLevel, ServerLevel target, Pose3d pose) {
        BoundingBox3ic local = subLevel.getPlot().getBoundingBox();
        BlockPos.MutableBlockPos plotPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos worldPos = new BlockPos.MutableBlockPos();
        int solid = 0;
        int blocked = 0;
        for (int x = local.minX(); x <= local.maxX(); x++) {
            for (int y = local.minY(); y <= local.maxY(); y++) {
                for (int z = local.minZ(); z <= local.maxZ(); z++) {
                    plotPos.set(x, y, z);
                    if (source.getBlockState(plotPos).isAir()) {
                        continue;
                    }
                    solid++;
                    Vec3 world = pose.transformPosition(new Vec3(x + 0.5D, y + 0.5D, z + 0.5D));
                    worldPos.set(Math.floor(world.x), Math.floor(world.y), Math.floor(world.z));
                    if (worldPos.getY() < target.getMinBuildHeight() || worldPos.getY() >= target.getMaxBuildHeight()) {
                        return "Not enough space for vehicle on exit";
                    }
                    BlockState state = target.getBlockState(worldPos);
                    if (state.is(Blocks.NETHER_PORTAL)) {
                        continue;
                    }
                    if (state.getFluidState().is(FluidTags.LAVA)) {
                        return "Lava at the exit portal";
                    }
                    if (!state.getCollisionShape(target, worldPos).isEmpty()) {
                        blocked++;
                    }
                }
            }
        }
        if (blocked > Math.max(2, solid / 50)) {
            return "Not enough space for vehicle on exit";
        }
        return null;
    }

    private static void notifyBlocked(ServerLevel source, ServerSubLevel subLevel, String text) {
        var center = subLevel.logicalPose().position();
        for (ServerPlayer player : source.players()) {
            if (player.distanceToSqr(center.x(), center.y(), center.z()) < 48.0D * 48.0D) {
                player.displayClientMessage(Component.literal(text), true);
            }
        }
    }

    private static Vec3 rectangleCenter(BlockUtil.FoundRectangle rectangle, Direction.Axis axis) {
        double width = rectangle.axis1Size;
        double height = rectangle.axis2Size;
        return new Vec3(
                rectangle.minCorner.getX() + (axis == Direction.Axis.X ? width / 2.0D : 0.5D),
                rectangle.minCorner.getY() + height / 2.0D,
                rectangle.minCorner.getZ() + (axis == Direction.Axis.Z ? width / 2.0D : 0.5D));
    }

    private static ServerLevel targetFor(MinecraftServer server, ServerLevel source) {
        if (source.dimension() == Level.OVERWORLD) {
            return server.getLevel(Level.NETHER);
        }
        if (source.dimension() == Level.NETHER) {
            return server.getLevel(Level.OVERWORLD);
        }
        return null;
    }

    private static double clampHeight(ServerLevel target, double y) {
        double min = target.dimension() == Level.NETHER ? 32.0D : target.getMinBuildHeight() + 16.0D;
        double max = target.dimension() == Level.NETHER ? 120.0D : target.getMaxBuildHeight() - 16.0D;
        return Math.max(min, Math.min(max, y));
    }
}