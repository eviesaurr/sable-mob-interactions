package com.eviesaurr.sablemobinteractions.worldgen.vehicle.nodes;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
public class VehicleNodeCommand {

    private static final int DEFAULT_RADIUS = 64;
    private static final int LIST_LIMIT = 30;

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vehiclenode")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource())))
                .then(Commands.literal("remove")
                        .executes(context -> remove(context.getSource(), DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 4096))
                                .executes(context -> remove(context.getSource(), IntegerArgumentType.getInteger(context, "radius"))))));
    }

    private static double distance(VehicleSpawnData.Node node, Vec3 origin) {
        double dx = node.pos.getX() + 0.5 - origin.x;
        double dz = node.pos.getZ() + 0.5 - origin.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static int list(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        VehicleSpawnData data = VehicleSpawnData.get(level);
        Vec3 origin = source.getPosition();
        List<VehicleSpawnData.Node> sorted = new ArrayList<>(data.nodes);
        sorted.sort(Comparator.comparingDouble(node -> distance(node, origin)));
        if (sorted.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No vehicle nodes are registered in this dimension"), false);
            return 0;
        }
        int shown = 0;
        for (VehicleSpawnData.Node node : sorted) {
            if (shown >= LIST_LIMIT) {
                break;
            }
            String line = node.tier.getPath() + " at " + node.pos.getX() + " " + node.pos.getY() + " " + node.pos.getZ()
                    + " (" + (int) distance(node, origin) + " blocks away)";
            source.sendSuccess(() -> Component.literal(line), false);
            shown++;
        }
        if (sorted.size() > shown) {
            String more = "... and " + (sorted.size() - shown) + " more";
            source.sendSuccess(() -> Component.literal(more), false);
        }
        return sorted.size();
    }

    private static int remove(CommandSourceStack source, int radius) {
        ServerLevel level = source.getLevel();
        VehicleSpawnData data = VehicleSpawnData.get(level);
        Vec3 origin = source.getPosition();
        VehicleSpawnData.Node nearest = null;
        double best = radius;
        for (VehicleSpawnData.Node node : data.nodes) {
            double d = distance(node, origin);
            if (d <= best) {
                best = d;
                nearest = node;
            }
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No vehicle node within " + radius + " blocks"));
            return 0;
        }
        data.nodes.remove(nearest);
        data.pending.remove(nearest.key());
        data.setDirty();
        String message = "Removed " + nearest.tier.getPath() + " node at " + nearest.pos.getX() + " "
                + nearest.pos.getY() + " " + nearest.pos.getZ() + " (" + (int) best + " blocks away)";
        source.sendSuccess(() -> Component.literal(message), true);
        return 1;
    }
}