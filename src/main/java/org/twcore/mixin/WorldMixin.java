package org.twcore.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.twcore.blockvolume.BlockVolumeEvents;

/**
 * 方块体系统的运行时感知入口：方块状态变化后驱动结构维护。
 *
 * <p>所有方块变化（放置/破坏/替换）最终都经过 {@link Level} 的
 * {@code setBlock(BlockPos, BlockState, int, int)}（其它重载均为委托），
 * 在此 RETURN 处统一处理，覆盖玩家、活塞、命令、爆炸、液体等一切变化路径。
 * 处理逻辑见 {@link BlockVolumeEvents#onBlockChanged}。</p>
 */
@Mixin(Level.class)
public class WorldMixin {

	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
	private void onBlockStateChanged(BlockPos pos, BlockState state, int flags, int maxUpdateDepth,
									CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue()) {
			BlockVolumeEvents.onBlockChanged((Level) (Object) this, pos, state);
		}
	}
}
