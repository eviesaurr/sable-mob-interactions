package com.eviesaurr.sablemobinteractions.network;

import net.minecraft.client.Minecraft;

public final class BlockCrackClientHandler {

    private BlockCrackClientHandler() {
    }

    public static void apply(BlockCrackPayload payload) {
        var renderer = Minecraft.getInstance().levelRenderer;
        if (renderer != null) {
            renderer.destroyBlockProgress(payload.id(), payload.pos(), payload.stage());
        }
    }
}