package com.eviesaurr.sablemobinteractions.worldgen.vehicle.nodes;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class VehicleNodeMarkerRegistry {

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SableMobInteractions.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SableMobInteractions.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SableMobInteractions.MOD_ID);

    public static final DeferredBlock<VehicleNodeMarkerBlock> MARKER_BLOCK = BLOCKS.registerBlock(
            "vehicle_node_marker", VehicleNodeMarkerBlock::new, BlockBehaviour.Properties.of().strength(0.5F));

    public static final DeferredItem<BlockItem> MARKER_ITEM = ITEMS.registerSimpleBlockItem("vehicle_node_marker", MARKER_BLOCK);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VehicleNodeMarkerBlockEntity>> MARKER_ENTITY =
            BLOCK_ENTITIES.register("vehicle_node_marker",
                    () -> BlockEntityType.Builder.of(VehicleNodeMarkerBlockEntity::new, MARKER_BLOCK.get()).build(null));

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }
}