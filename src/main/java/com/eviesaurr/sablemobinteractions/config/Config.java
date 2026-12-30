package com.eviesaurr.sablemobinteractions.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public class Config {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<List<? extends String>> ENDERMAN_STEAL_MOD_NAMESPACES;

    public static final ModConfigSpec.DoubleValue ZOMBIE_SEARCH_RADIUS;
    public static final ModConfigSpec.DoubleValue ZOMBIE_ATTACK_RANGE;

    public static final ModConfigSpec.DoubleValue SKELETON_SEARCH_RADIUS;
    public static final ModConfigSpec.DoubleValue SKELETON_ATTACK_RANGE;
    public static final ModConfigSpec.IntValue SKELETON_FIRE_COOLDOWN_TICKS;

    public static final ModConfigSpec.BooleanValue ALLOW_CREEPER_GRIEFING;

    public static final ModConfigSpec.DoubleValue GENERIC_MONSTER_SEARCH_RADIUS;
    public static final ModConfigSpec.DoubleValue GENERIC_MONSTER_ATTACK_RANGE;

    public static final ModConfigSpec.BooleanValue ALLOW_ENDERMAN_STEALING;

    public static final ModConfigSpec.BooleanValue ALLOW_MOB_VEHICLE_PILOTING;

    public static final ModConfigSpec.BooleanValue SCALE_HITS_BY_HARDNESS;
    public static final ModConfigSpec.IntValue BASE_HITS_TO_BREAK;
    public static final ModConfigSpec.DoubleValue PLAYER_PRESENCE_RANGE;

    public static final ModConfigSpec.BooleanValue TURRETS_TARGET_SUBLEVELS;
    public static final ModConfigSpec.BooleanValue ENEMY_TURRET_BLOCKS_TARGET_SUBLEVELS;
    public static final ModConfigSpec.BooleanValue TURRET_BULLETS_DAMAGE_SUBLEVELS;
    public static final ModConfigSpec.DoubleValue TURRET_BULLET_HIT_CHANCE;
    public static final ModConfigSpec.BooleanValue TURRETS_TARGET_ANY_SUBLEVEL;

    public static final ModConfigSpec.BooleanValue GENERATE_DEFAULT_ROADS;
    public static final ModConfigSpec.BooleanValue INSTALL_DEFAULT_VEHICLES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("zombie");
        builder.translation("sablemobinteractions.configuration.zombie");
        ZOMBIE_SEARCH_RADIUS = builder
                .translation("sablemobinteractions.configuration.zombie.searchRadius")
                .defineInRange("searchRadius", 32.0, 1.0, 128.0);
        ZOMBIE_ATTACK_RANGE = builder
                .translation("sablemobinteractions.configuration.zombie.attackRange")
                .defineInRange("attackRange", 1.5, 0.5, 8.0);
        builder.pop();

        builder.push("skeleton");
        builder.translation("sablemobinteractions.configuration.skeleton");

        SKELETON_SEARCH_RADIUS = builder
                .translation("sablemobinteractions.configuration.skeleton.searchRadius")
                .defineInRange("searchRadius", 32.0, 1.0, 128.0);

        SKELETON_ATTACK_RANGE = builder
                .translation("sablemobinteractions.configuration.skeleton.attackRange")
                .defineInRange("attackRange", 15.0, 1.0, 64.0);

        SKELETON_FIRE_COOLDOWN_TICKS = builder
                .translation("sablemobinteractions.configuration.skeleton.fireCooldownTicks")
                .defineInRange("fireCooldownTicks", 40, 5, 200);
        builder.pop();

        builder.push("creeper");
        builder.translation("sablemobinteractions.configuration.creeper");
        ALLOW_CREEPER_GRIEFING = builder
                .translation("sablemobinteractions.configuration.creeper.allowGriefing")
                .comment("If true, creepers will target and explode near sub-level blocks. Keep off if you don't want creepers able to damage your ships/vehicles at all.")
                .define("allowGriefing", false);
        builder.pop();

        builder.push("generic_monster");
        builder.translation("sablemobinteractions.configuration.generic_monster");

        GENERIC_MONSTER_SEARCH_RADIUS = builder
                .translation("sablemobinteractions.configuration.generic_monster.searchRadius")
                .defineInRange("searchRadius", 32.0, 1.0, 128.0);

        GENERIC_MONSTER_ATTACK_RANGE = builder
                .translation("sablemobinteractions.configuration.generic_monster.attackRange")
                .defineInRange("attackRange", 2.5, 0.5, 8.0);
        builder.pop();

        builder.push("enderman_steal");
        builder.translation("sablemobinteractions.configuration.enderman_steal");
        ALLOW_ENDERMAN_STEALING = builder
                .translation("sablemobinteractions.configuration.enderman_steal.allowStealing")
                .comment("If true, Endermen can steal sub-level blocks. Turn off to disable this entirely.")
                .define("allowStealing", false);
        ENDERMAN_STEAL_MOD_NAMESPACES = builder
                .translation("sablemobinteractions.configuration.enderman_steal.allowedModNamespaces")
                .comment("Mod IDs whose blocks Endermen are allowed to steal from sub-levels entirely, in addition to the enderman_stealable block tag.")
                .defineList("allowedModNamespaces", () -> List.of("create_aeronautics"), o -> o instanceof String);
        builder.pop();

        builder.push("mob_vehicle_piloting");
        builder.translation("sablemobinteractions.configuration.mob_vehicle_piloting");
        ALLOW_MOB_VEHICLE_PILOTING = builder
                .translation("sablemobinteractions.configuration.mob_vehicle_piloting.allowPiloting")
                .comment("If true, mobs seated in a Mob Pilot Seat will wander/steer the vehicle on their own. Turn off if you only want player-driven vehicles.")
                .define("allowPiloting", true);
        builder.pop();

        builder.push("block_breaking");

        builder.translation("sablemobinteractions.configuration.block_breaking");
        BASE_HITS_TO_BREAK = builder
                .translation("sablemobinteractions.configuration.block_breaking.baseHitsToBreak")
                .comment("Base number of hits mobs not mounting auto-cannons need to break a sub-level block, before any hardness scaling is applied.")
                .defineInRange("baseHitsToBreak", 16, 1, 200);

        SCALE_HITS_BY_HARDNESS = builder
                .translation("sablemobinteractions.configuration.block_breaking.scaleHitsByHardness")
                .comment("If true and Create: Big Cannons is installed, blocks with higher armor hardness/toughness take proportionally more hits to break.")
                .define("scaleHitsByHardness", true);
        builder.pop();


        builder.push("general");
        builder.translation("sablemobinteractions.configuration.general");
        PLAYER_PRESENCE_RANGE = builder
                .translation("sablemobinteractions.configuration.general.playerPresenceRange")
                .comment("A sub-level is only a valid target if a player is within this many blocks of it. Set to 0 to disable this check entirely.")
                .defineInRange("playerPresenceRange", 5.0, 0.0, 512.0);
        builder.pop();

        builder.push("turrets");
        builder.translation("sablemobinteractions.configuration.turrets");
        TURRETS_TARGET_SUBLEVELS = builder
                .translation("sablemobinteractions.configuration.turrets.targetSubLevels")
                .comment("If true, Scorched Guns turrets with a targeting module will shoot sub-levels. Player-module turrets shoot ships with a player aboard, hostile-module turrets shoot piloted enemy vehicles.")
                .define("targetSubLevels", true);
        ENEMY_TURRET_BLOCKS_TARGET_SUBLEVELS = builder
                .translation("sablemobinteractions.configuration.turrets.enemyTurretBlocksTargetSubLevels")
                .comment("If true, standalone enemy turret blocks will also shoot ships with a player aboard when no player is in range.")
                .define("enemyTurretBlocksTargetSubLevels", true);
        TURRET_BULLETS_DAMAGE_SUBLEVELS = builder
                .translation("sablemobinteractions.configuration.turrets.bulletsDamageSubLevels")
                .comment("If true, turret bullets damage the sub-level blocks they hit.")
                .define("bulletsDamageSubLevels", true);
        TURRET_BULLET_HIT_CHANCE = builder
                .translation("sablemobinteractions.configuration.turrets.bulletHitChance")
                .comment("Chance that a turret bullet hitting a sub-level block counts as one hit towards breaking it. Lower values make turrets break blocks more slowly.")
                .defineInRange("bulletHitChance", 0.5, 0.0, 1.0);
        TURRETS_TARGET_ANY_SUBLEVEL = builder
                .translation("sablemobinteractions.configuration.turrets.targetAnySubLevel")
                .comment("If true, turrets shoot the nearest block of any other sub-level while a player is nearby, the same way mobs do. If false, the stricter rules apply: player-module turrets only shoot sub-levels with a player aboard, and hostile-module turrets only shoot sub-levels with a mob seated on them.")
                .define("targetAnySubLevel", true);
        builder.pop();

        builder.push("vehicles");
        builder.translation("sablemobinteractions.configuration.vehicles");
        INSTALL_DEFAULT_VEHICLES = builder
                .translation("sablemobinteractions.configuration.vehicles.installDefaultVehicles")
                .comment("If false, the built-in vehicles are not copied into new worlds, so the tier folders start empty. Does not remove vehicles already installed in an existing world.")
                .define("installDefaultVehicles", false);
        GENERATE_DEFAULT_ROADS = builder
                .translation("sablemobinteractions.configuration.vehicles.generateDefaultRoads")
                .comment("If false, vehicle nodes still generate but the built-in road and pad structures are not placed. Only affects newly generated chunks.")
                .define("generateDefaultRoads", false);
        builder.pop();

        SPEC = builder.build();
    }
}