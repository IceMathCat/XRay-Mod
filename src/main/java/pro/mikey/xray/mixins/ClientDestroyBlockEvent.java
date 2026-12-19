package pro.mikey.xray.mixins;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pro.mikey.xray.xray.Events;

/**
 * Pushes every client side block change into the XRay cache. 1.20.1 routes
 * server updates through setServerVerifiedBlockState and marks meshes through
 * setBlocksDirty, so listening to setBlock alone leaves stale outlines behind.
 * Every hook simply re-reads the current state, which keeps the cache exact no
 * matter which path wrote it.
 */
@Mixin(ClientLevel.class)
public abstract class ClientDestroyBlockEvent {
    @Inject(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN")
    )
    private void xray$afterSetBlock(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) {
            xray$sync(pos);
        }
    }

    @Inject(
            method = "setServerVerifiedBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)V",
            at = @At("RETURN"),
            require = 0
    )
    private void xray$afterServerVerified(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        xray$sync(pos);
    }

    @Inject(
            method = "setBlocksDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("RETURN"),
            require = 0
    )
    private void xray$afterBlocksDirty(BlockPos pos, BlockState previous, BlockState current, CallbackInfo ci) {
        xray$sync(pos);
    }

    private void xray$sync(BlockPos pos) {
        ClientLevel level = (ClientLevel) (Object) this;
        Events.onBlockStateChanged(pos, level.getBlockState(pos));
    }
}
