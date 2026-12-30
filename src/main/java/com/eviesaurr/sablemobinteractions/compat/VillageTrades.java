package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public final class VillageTrades extends SavedData {

    public static final int VILLAGE_RADIUS = 64;
    private static final String NAME = "sablemobinteractions_village_trades";

    private final Map<Long, Set<UUID>> traded = new HashMap<>();

    public static VillageTrades get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(VillageTrades::new, VillageTrades::load, null), NAME);
    }

    public static BlockPos villageCenter(ServerLevel level, BlockPos near) {
        return level.getPoiManager()
                .findClosest(holder -> holder.is(PoiTypes.MEETING), near, VILLAGE_RADIUS, PoiManager.Occupancy.ANY)
                .orElse(null);
    }

    public static boolean hasTraded(ServerLevel level, BlockPos villageCenter, UUID player) {
        Set<UUID> players = get(level).traded.get(villageCenter.asLong());
        return players != null && players.contains(player);
    }

    private static VillageTrades load(CompoundTag tag, HolderLookup.Provider registries) {
        VillageTrades data = new VillageTrades();
        ListTag villages = tag.getList("Villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < villages.size(); i++) {
            CompoundTag entry = villages.getCompound(i);
            Set<UUID> players = new HashSet<>();
            ListTag list = entry.getList("Players", Tag.TAG_INT_ARRAY);
            for (int j = 0; j < list.size(); j++) {
                players.add(NbtUtils.loadUUID(list.get(j)));
            }
            data.traded.put(entry.getLong("Village"), players);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag villages = new ListTag();
        for (Map.Entry<Long, Set<UUID>> entry : traded.entrySet()) {
            CompoundTag village = new CompoundTag();
            village.putLong("Village", entry.getKey());
            ListTag players = new ListTag();
            for (UUID id : entry.getValue()) {
                players.add(NbtUtils.createUUID(id));
            }
            village.put("Players", players);
            villages.add(village);
        }
        tag.put("Villages", villages);
        return tag;
    }

    @SubscribeEvent
    public static void onTrade(TradeWithVillagerEvent event) {
        if (!(event.getAbstractVillager() instanceof Villager villager)) {
            return;
        }
        if (!(villager.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos center = villageCenter(level, villager.blockPosition());
        if (center == null) {
            return;
        }
        VillageTrades data = get(level);
        if (data.traded.computeIfAbsent(center.asLong(), key -> new HashSet<>()).add(event.getEntity().getUUID())) {
            data.setDirty();
        }
    }
}