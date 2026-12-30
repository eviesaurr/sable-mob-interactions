package com.eviesaurr.sablemobinteractions.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record BlockCrackPayload(int id, BlockPos pos, int stage) implements CustomPacketPayload {

    public static final Type<BlockCrackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("sablemobinteractions", "block_crack"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlockCrackPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BlockCrackPayload::id,
            BlockPos.STREAM_CODEC, BlockCrackPayload::pos,
            ByteBufCodecs.VAR_INT, BlockCrackPayload::stage,
            BlockCrackPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}