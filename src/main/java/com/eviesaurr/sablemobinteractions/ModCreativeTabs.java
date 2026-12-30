package com.eviesaurr.sablemobinteractions;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SableMobInteractions.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> HOSTILE_TAKEOVER = TABS.register(
            "hostile_takeover",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + SableMobInteractions.MOD_ID + ".hostile_takeover"))
                    .icon(() -> new ItemStack(ModItems.MOB_TRANSMITTER.get()))
                    .build());

    public static void register(IEventBus modEventBus) {
        TABS.register(modEventBus);
    }
}