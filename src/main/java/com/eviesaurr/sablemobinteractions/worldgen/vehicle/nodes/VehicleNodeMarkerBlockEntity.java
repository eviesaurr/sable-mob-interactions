package com.eviesaurr.sablemobinteractions.worldgen.vehicle.nodes;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnData;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleTierManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class VehicleNodeMarkerBlockEntity extends BlockEntity {

    private static final ResourceLocation DEFAULT_TIER =
            ResourceLocation.fromNamespaceAndPath("sablemobinteractions", "tier_1_scrap");
    private static final int CHECK_INTERVAL = 20;
    private static final double BUILDER_RANGE = 64.0D;
    private static final double PLAYER_RANGE = 96.0D;

    private ResourceLocation tier = DEFAULT_TIER;
    private boolean warned;

    public VehicleNodeMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(VehicleNodeMarkerRegistry.MARKER_ENTITY.get(), pos, state);
    }

    public ResourceLocation getTier() {
        return tier;
    }

    public ResourceLocation cycleTier() {
        List<ResourceLocation> ids = new ArrayList<>(VehicleTierManager.getTiers().keySet());
        if (ids.isEmpty()) {
            return tier;
        }
        ids.sort(Comparator.comparing(ResourceLocation::toString));
        int index = ids.indexOf(tier);
        tier = ids.get((index + 1) % ids.size());
        setChanged();
        return tier;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Tier", tier.toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Tier")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("Tier"));
            if (parsed != null) {
                tier = parsed;
            }
        }
    }

    private static boolean builderNearby(ServerLevel level, BlockPos pos) {
        double rangeSquared = BUILDER_RANGE * BUILDER_RANGE;
        for (ServerPlayer player : level.players()) {
            if ((player.isCreative() || player.isSpectator()) && player.distanceToSqr(pos.getCenter()) < rangeSquared) {
                return true;
            }
        }
        return false;
    }

    private static boolean survivalPlayerNearby(ServerLevel level, BlockPos pos) {
        double rangeSquared = PLAYER_RANGE * PLAYER_RANGE;
        for (ServerPlayer player : level.players()) {
            if (!player.isCreative() && !player.isSpectator() && player.distanceToSqr(pos.getCenter()) < rangeSquared) {
                return true;
            }
        }
        return false;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, VehicleNodeMarkerBlockEntity entity) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (level.getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        if (builderNearby(serverLevel, pos) || !survivalPlayerNearby(serverLevel, pos)) {
            return;
        }
        if (!VehicleTierManager.getTiers().containsKey(entity.tier)) {
            if (!entity.warned) {
                entity.warned = true;
                SableMobInteractions.LOGGER.warn("Vehicle node marker at {} uses unknown tier {}, leaving it in place", pos, entity.tier);
            }
            return;
        }
        VehicleSpawnData data = VehicleSpawnData.get(serverLevel);
        boolean added = data.addNode(entity.tier, pos);
        SableMobInteractions.LOGGER.info("Vehicle node marker at {} for tier {}: {}", pos, entity.tier,
                added ? "registered a node" : "node already registered");
        serverLevel.removeBlock(pos, false);
    }
}