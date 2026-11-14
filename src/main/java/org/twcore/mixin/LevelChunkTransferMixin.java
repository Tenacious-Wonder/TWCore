package org.twcore.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.twcore.blockvolume.BlockVolumeAttachments;

/**
 * 区块从生成状态升级为正式区块时，把方块体记录交给新对象。
 *
 * <p>世界生成阶段往 {@link ProtoChunk} 写入的方块体记录只存在那个对象上，区块达到完整状态后游戏
 * 新建 {@link LevelChunk} 接管方块与方块实体，两个对象彼此独立。不在这里搬运，生成阶段产生的结构
 * 会在升级时静默丢失——只留下世界里的方块，没有任何结构记录。</p>
 *
 * <p>反序列化路径同样经过这个构造器，此时 ProtoChunk 上没有记录，搬运是空操作，不受影响。</p>
 */
@Mixin(LevelChunk.class)
public class LevelChunkTransferMixin {

	@Inject(
			method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",
			at = @At("TAIL"))
	private void twcore$transferBlockVolume(ServerLevel level, ProtoChunk protoChunk,
										   LevelChunk.PostLoadProcessor postLoad, CallbackInfo ci) {
		BlockVolumeAttachments.transfer(protoChunk, (LevelChunk) (Object) this);
	}
}
