package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.goal.MountAutocannonGoal;
import com.eviesaurr.sablemobinteractions.goal.StayAtAutocannonGoal;
import net.minecraft.world.entity.monster.Monster;

public final class AutocannonCrewCompat {

    private AutocannonCrewCompat() {
    }

    public static void attach(Monster monster) {
        if (!BigCannonsCompat.isLoaded()) {
            return;
        }
        monster.goalSelector.addGoal(0, new StayAtAutocannonGoal(monster));
        monster.goalSelector.addGoal(1, new MountAutocannonGoal(monster));
    }
}