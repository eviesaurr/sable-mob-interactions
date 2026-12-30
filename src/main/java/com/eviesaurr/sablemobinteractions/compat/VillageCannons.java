package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class VillageCannons {

    private static final ResourceLocation STRUCTURE = ResourceLocation.fromNamespaceAndPath(SableMobInteractions.MOD_ID, "aa_gun");
    private static final int SCAN_INTERVAL_TICKS = 100;
    private static final int SCAN_RADIUS = 96;
    private static final int SPOT_ATTEMPTS = 80;
    private static final int MIN_OFFSET = 6;
    private static final int MAX_OFFSET = 40;
    private static final int GROUND_OFFSET = 0;
    private static final int GIVE_UP_SCANS = 30;

    private static final Map<Long, Integer> FAILED_SCANS = new HashMap<>();
    private static boolean missingReported;

    private VillageCannons() {
    }

    private static final class Data extends SavedData {
        private static final String NAME = "sablemobinteractions_village_cannons";
        private final Map<Long, Long> guns = new HashMap<>();

        static Data get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), NAME);
        }

        static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data data = new Data();
            ListTag list = tag.getList("Guns", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                data.guns.put(entry.getLong("Bell"), entry.getLong("Mount"));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<Long, Long> entry : guns.entrySet()) {
                CompoundTag gun = new CompoundTag();
                gun.putLong("Bell", entry.getKey());
                gun.putLong("Mount", entry.getValue());
                list.add(gun);
            }
            tag.put("Guns", list);
            return tag;
        }

        boolean hasGunNear(BlockPos bell) {
            for (long recorded : guns.keySet()) {
                BlockPos other = BlockPos.of(recorded);
                double dx = other.getX() - bell.getX();
                double dz = other.getZ() - bell.getZ();
                if (dx * dx + dz * dz <= (double) VillageTrades.VILLAGE_RADIUS * VillageTrades.VILLAGE_RADIUS) {
                    return true;
                }
            }
            return false;
        }

        void add(BlockPos bell, BlockPos mount) {
            guns.put(bell.asLong(), mount.asLong());
            setDirty();
        }
    }

    public static boolean isVillageMount(ServerLevel level, BlockPos pos) {
        return Data.get(level).guns.containsValue(pos.asLong());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % SCAN_INTERVAL_TICKS != 0 || !BigCannonsCompat.isLoaded()) {
            return;
        }
        ServerLevel level = server.overworld();
        Data data = Data.get(level);

        List<BlockPos> bells = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            level.getPoiManager()
                    .getInRange(holder -> holder.is(PoiTypes.MEETING), player.blockPosition(), SCAN_RADIUS, PoiManager.Occupancy.ANY)
                    .map(PoiRecord::getPos)
                    .forEach(pos -> bells.add(pos.immutable()));
        }
        for (BlockPos bell : bells) {
            consider(level, data, bell);
        }
        for (long mount : new ArrayList<>(data.guns.values())) {
            VillageCannonCrew.maintain(level, BlockPos.of(mount));
        }
    }

    private static void consider(ServerLevel level, Data data, BlockPos bell) {
        if (data.hasGunNear(bell)) {
            return;
        }
        int failed = FAILED_SCANS.getOrDefault(bell.asLong(), 0);
        if (failed >= GIVE_UP_SCANS) {
            return;
        }
        Optional<StructureTemplate> found = level.getStructureManager().get(STRUCTURE);
        if (found.isEmpty()) {
            if (!missingReported) {
                missingReported = true;
                SableMobInteractions.LOGGER.warn("Village cannon structure {} not found, no village cannons will be placed", STRUCTURE);
            }
            return;
        }
        StructureTemplate template = found.get();
        BlockPos spot = findSpot(level, bell, template.getSize());
        if (spot == null) {
            FAILED_SCANS.put(bell.asLong(), failed + 1);
            return;
        }
        template.placeInWorld(level, spot, spot, new StructurePlaceSettings().setIgnoreEntities(false), level.getRandom(), 2);
        BlockPos mount = VillageCannonCrew.findMount(level, spot, template.getSize());
        if (mount == null) {
            SableMobInteractions.LOGGER.warn("Village cannon placed at {} but no cannon mount was found in it", spot);
            mount = spot;
        }
        data.add(bell, mount);
        SableMobInteractions.LOGGER.info("Placed a village cannon at {} for the village at {}", spot, bell);
    }

    private static BlockPos findSpot(ServerLevel level, BlockPos bell, Vec3i size) {
        RandomSource random = level.getRandom();
        for (int attempt = 0; attempt < SPOT_ATTEMPTS; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = MIN_OFFSET + random.nextDouble() * (MAX_OFFSET - MIN_OFFSET);
            int ox = bell.getX() + (int) Math.round(Math.cos(angle) * distance) - size.getX() / 2;
            int oz = bell.getZ() + (int) Math.round(Math.sin(angle) * distance) - size.getZ() / 2;
            Integer base = footprintBase(level, ox, oz, size);
            if (base != null) {
                return new BlockPos(ox, base + GROUND_OFFSET, oz);
            }
        }
        return null;
    }

    private static Integer footprintBase(ServerLevel level, int ox, int oz, Vec3i size) {
        for (int cx = (ox - 1) >> 4; cx <= (ox + size.getX()) >> 4; cx++) {
            for (int cz = (oz - 1) >> 4; cz <= (oz + size.getZ()) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return null;
                }
            }
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int x = ox - 1; x <= ox + size.getX(); x++) {
            for (int z = oz - 1; z <= oz + size.getZ(); z++) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (!isNaturalGround(level.getBlockState(new BlockPos(x, top - 1, z)))) {
                    return null;
                }
                min = Math.min(min, top);
                max = Math.max(max, top);
            }
        }
        if (max - min > 1) {
            return null;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = ox; x < ox + size.getX(); x++) {
            for (int z = oz; z < oz + size.getZ(); z++) {
                for (int y = max; y < max + size.getY(); y++) {
                    BlockState state = level.getBlockState(cursor.set(x, y, z));
                    if (!(state.isAir() || state.canBeReplaced()) || !state.getFluidState().isEmpty()) {
                        return null;
                    }
                }
            }
        }
        return max;
    }

    private static boolean isNaturalGround(BlockState state) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.TERRACOTTA)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.SNOW_BLOCK);
    }
}