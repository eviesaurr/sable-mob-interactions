package com.eviesaurr.sablemobinteractions.mixin.trees;

import com.eviesaurr.sablemobinteractions.trees.TreeToppleCallback;
import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import net.minecraft.world.level.block.RotatedPillarBlock;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(RotatedPillarBlock.class)
public abstract class RotatedPillarBlockMixin implements BlockWithSubLevelCollisionCallback {

    @Override
    public BlockSubLevelCollisionCallback sable$getCallback() {
        return TreeToppleCallback.INSTANCE;
    }
}