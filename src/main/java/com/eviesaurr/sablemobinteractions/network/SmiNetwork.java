package com.eviesaurr.sablemobinteractions.network;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = "sablemobinteractions")
public final class SmiNetwork {

    private SmiNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToClient(EnemyTurretAimPayload.TYPE, EnemyTurretAimPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> EnemyTurretClientHandler.apply(payload)));
        registrar.playToClient(BlockCrackPayload.TYPE, BlockCrackPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> BlockCrackClientHandler.apply(payload)));
    }
}