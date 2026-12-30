package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class VehiclePartMarker {

    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SableMobInteractions.MOD_ID);

    public static final Supplier<AttachmentType<Boolean>> MARK = TYPES.register("vehicle_part",
            () -> AttachmentType.builder(() -> Boolean.TRUE).serialize(Codec.BOOL).build());

    private VehiclePartMarker() {
    }

    public static void register(IEventBus modEventBus) {
        TYPES.register(modEventBus);
    }
}