package com.eviesaurr.sablemobinteractions.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record EnemyTurretAimPayload(BlockPos pos, float yaw, float pitch) implements CustomPacketPayload {

    public static final Type<EnemyTurretAimPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("sablemobinteractions", "enemy_turret_aim"));

    public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, EnemyTurretAimPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, EnemyTurretAimPayload::pos,
            ByteBufCodecs.FLOAT, EnemyTurretAimPayload::yaw,
            ByteBufCodecs.FLOAT, EnemyTurretAimPayload::pitch,
            EnemyTurretAimPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}