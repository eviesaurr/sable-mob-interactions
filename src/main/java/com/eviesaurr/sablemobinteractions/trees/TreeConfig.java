package com.eviesaurr.sablemobinteractions.trees;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class TreeConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.BooleanValue DEBUG_LOG;
    public static final ModConfigSpec.DoubleValue MIN_SPEED;
    public static final ModConfigSpec.DoubleValue MIN_SPEED_FLOOR;
    public static final ModConfigSpec.DoubleValue MIN_MOMENTUM;
    public static final ModConfigSpec.IntValue MAX_LOGS;
    public static final ModConfigSpec.IntValue MAX_BLOCKS;
    public static final ModConfigSpec.IntValue MIN_LEAVES;
    public static final ModConfigSpec.IntValue MAX_PER_TICK;
    public static final ModConfigSpec.IntValue MAX_ACTIVE;
    public static final ModConfigSpec.IntValue SETTLE_MAX_TICKS;
    public static final ModConfigSpec.DoubleValue TOPPLE_SPEED;
    public static final ModConfigSpec.DoubleValue MAX_LINEAR_SPEED;
    public static final ModConfigSpec.DoubleValue MAX_ANGULAR_SPEED;
    public static final ModConfigSpec.DoubleValue SHATTER_MOMENTUM;
    public static final ModConfigSpec.DoubleValue VINE_LEAF_KEEP_CHANCE;

    private static final String KEY = "sablemobinteractions.configuration.tree_toppling.";

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation("sablemobinteractions.configuration.tree_toppling").push("tree_toppling");

        ENABLED = builder.translation(KEY + "enabled").define("enabled", true);
        DEBUG_LOG = builder.translation(KEY + "debugLog").comment("Logs every log collision with the impact speed, mass and momentum, for tuning the thresholds").define("debugLog", true);
        MIN_SPEED = builder.translation(KEY + "minSpeed").comment("A vehicle hitting a log at or above this impact speed knocks the tree over").defineInRange("minSpeed", 7.0, 0.5, 100.0);
        MIN_SPEED_FLOOR = builder.translation(KEY + "minSpeedFloor").comment("Heavy vehicles still need at least this impact speed").defineInRange("minSpeedFloor", 2.0, 0.1, 100.0);
        MIN_MOMENTUM = builder.translation(KEY + "minMomentum").comment("Vehicle mass times impact speed at or above this knocks the tree over, so heavy vehicles can do it slowly").defineInRange("minMomentum", 250.0, 1.0, 1000000.0);
        MAX_LOGS = builder.translation(KEY + "maxLogs").comment("Trees with more logs than this are too big to knock over").defineInRange("maxLogs", 12, 1, 200);
        MAX_BLOCKS = builder.translation(KEY + "maxBlocks").comment("Trees with more logs and leaves than this are too big to knock over").defineInRange("maxBlocks", 160, 1, 2000);
        MIN_LEAVES = builder.translation(KEY + "minLeaves").comment("A log structure needs at least this many natural leaves to count as a tree").defineInRange("minLeaves", 3, 0, 200);
        MAX_PER_TICK = builder.translation(KEY + "maxPerTick").comment("Trees processed per server tick").defineInRange("maxPerTick", 1, 1, 16);
        MAX_ACTIVE = builder.translation(KEY + "maxActive").comment("Toppling trees allowed at the same time").defineInRange("maxActive", 8, 1, 64);
        SETTLE_MAX_TICKS = builder.translation(KEY + "settleMaxTicks").comment("A toppling tree is turned back into blocks after this many ticks at most").defineInRange("settleMaxTicks", 300, 40, 2400);
        TOPPLE_SPEED = builder.translation(KEY + "toppleSpeed").comment("Base tipping speed in radians per second").defineInRange("toppleSpeed", 0.9, 0.1, 6.0);
        MAX_LINEAR_SPEED = builder.translation(KEY + "maxLinearSpeed").comment("A toppling tree is slowed down if it moves faster than this, so it falls instead of flying").defineInRange("maxLinearSpeed", 5.0, 0.5, 100.0);
        MAX_ANGULAR_SPEED = builder.translation(KEY + "maxAngularSpeed").comment("A toppling tree is slowed down if it spins faster than this, in radians per second").defineInRange("maxAngularSpeed", 2.0, 0.2, 20.0);
        SHATTER_MOMENTUM = builder.translation(KEY + "shatterMomentum").comment("Hits with at least this momentum turn the tree into drops instead of placing the logs back down").defineInRange("shatterMomentum", 1000.0, 1.0, 1000000.0);
        VINE_LEAF_KEEP_CHANCE = builder.translation(KEY + "vineLeafKeepChance").comment("For trees with vines on them, the vines break and only this fraction of the leaves land as blocks").defineInRange("vineLeafKeepChance", 0.25, 0.0, 1.0);

        builder.pop();
        SPEC = builder.build();
    }

    private TreeConfig() {
    }
}