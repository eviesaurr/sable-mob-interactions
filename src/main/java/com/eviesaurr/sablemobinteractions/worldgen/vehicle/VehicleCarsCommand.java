package com.eviesaurr.sablemobinteractions.worldgen.vehicle;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public class VehicleCarsCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sablehostiles")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("cars")
                        .then(Commands.literal("reinstall")
                                .executes(context -> reinstall(context.getSource())))
                        .then(Commands.literal("removedefaults")
                                .executes(context -> removeDefaults(context.getSource())))));
    }

    private static int reinstall(CommandSourceStack source) {
        int installed = CustomCars.reinstallDefaults(source.getServer(), VehicleTierManager.getTiers().keySet());
        source.sendSuccess(() -> Component.literal("Restored " + installed + " default car(s). Cars that already existed were left alone"), true);
        return installed;
    }

    private static int removeDefaults(CommandSourceStack source) {
        int removed = CustomCars.removeUnmodifiedDefaults(source.getServer(), VehicleTierManager.getTiers().keySet());
        source.sendSuccess(() -> Component.literal("Removed " + removed + " default car(s) that had not been edited. Edited or custom cars were kept"), true);
        return removed;
    }
}