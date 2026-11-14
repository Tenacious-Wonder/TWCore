package org.twcore.blockvolume;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraftforge.event.level.ChunkDataEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.twcore.TWCore;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 方块体系统挂在区块上的数据。
 *
 * <p>区块与方块体记录的绑定关系保存在内存表中，键为区块实例本身：区块卸载后条目随弱引用
 * 自然消失，内存随区块加载伸缩。需要跨服重启保留时，由 {@link #onChunkSave} 把记录写入
 * 区块 NBT、{@link #onChunkLoad} 再读回内存表；序列化复用
 * {@link BlockVolumeChunkData#CODEC}，与运行时的数据形状完全一致。</p>
 *
 * <p>只挂在服务端：方块体是服务端逻辑，客户端不参与。</p>
 */
public final class BlockVolumeAttachments {

	private static final Logger LOGGER = TWCore.LOGGER;

	/** 写入区块 NBT 的键。 */
	private static final String NBT_KEY = "tw_core:block_volume_chunk_data";

	/** 区块到方块体记录的绑定。弱引用键让条目随区块卸载自然回收。 */
	private static final Map<ChunkAccess, BlockVolumeChunkData> DATA =
			Collections.synchronizedMap(new WeakHashMap<>());

	private BlockVolumeAttachments() {
	}

	/**
	 * 读取区块上挂的方块体记录。
	 *
	 * @return 记录；该区块没有任何方块体时返回 {@code null}
	 */
	@Nullable
	public static BlockVolumeChunkData get(ChunkAccess chunk) {
		return DATA.get(chunk);
	}

	/**
	 * 读取区块上挂的方块体记录，缺失时返回空记录。
	 */
	public static BlockVolumeChunkData getOrEmpty(ChunkAccess chunk) {
		BlockVolumeChunkData data = DATA.get(chunk);
		return data == null ? BlockVolumeChunkData.EMPTY : data;
	}

	/**
	 * 覆盖写入区块上挂的方块体记录；传入 {@code null} 或空记录即清除绑定。
	 */
	public static void set(ChunkAccess chunk, @Nullable BlockVolumeChunkData data) {
		if (data == null || data.isEmpty()) {
			DATA.remove(chunk);
		} else {
			DATA.put(chunk, data);
		}
	}

	/**
	 * 把记录从生成中的区块交给升级后的正式区块。
	 *
	 * <p>世界生成写入的是 {@link net.minecraft.world.level.chunk.ProtoChunk}，区块达到完整状态后由
	 * 游戏另建一个 {@link net.minecraft.world.level.chunk.LevelChunk} 接管内容——两者是不同对象，
	 * 记录必须显式搬运，否则生成阶段产生的方块体会在区块升级时丢失。</p>
	 *
	 * @param from 生成中的区块
	 * @param to   接管内容的正式区块
	 */
	public static void transfer(ChunkAccess from, ChunkAccess to) {
		BlockVolumeChunkData data = DATA.remove(from);
		if (data != null && !data.isEmpty()) {
			DATA.put(to, data);
		}
	}

	// ==================== 持久化 ====================

	/**
	 * 区块保存前把内存记录写进区块 NBT。
	 */
	public static void onChunkSave(ChunkDataEvent.Save event) {
		BlockVolumeChunkData data = DATA.get(event.getChunk());
		if (data == null || data.isEmpty()) {
			return;
		}
		Tag tag = encode(data);
		if (tag != null) {
			event.getData().put(NBT_KEY, tag);
		}
	}

	/**
	 * 区块数据读入后把记录放回内存表。
	 */
	public static void onChunkLoad(ChunkDataEvent.Load event) {
		CompoundTag tag = event.getData();
		if (!tag.contains(NBT_KEY)) {
			return;
		}
		BlockVolumeChunkData data = decode(tag.get(NBT_KEY));
		if (data != null && !data.isEmpty()) {
			DATA.put(event.getChunk(), data);
		}
	}

	/**
	 * 把记录编码为 NBT。编码失败只记录日志——数据丢失不应阻止区块保存。
	 */
	@Nullable
	private static Tag encode(BlockVolumeChunkData data) {
		Codec<BlockVolumeChunkData> codec = BlockVolumeChunkData.CODEC;
		return codec.encodeStart(NbtOps.INSTANCE, data)
				.resultOrPartial(error -> LOGGER.warn("Failed to encode block volume data: {}", error))
				.orElse(null);
	}

	/**
	 * 从 NBT 解码记录。解码失败只记录日志，该区块的方块体记录按空处理，由区块加载校验自愈。
	 */
	@Nullable
	private static BlockVolumeChunkData decode(@Nullable Tag tag) {
		if (tag == null) {
			return null;
		}
		Codec<BlockVolumeChunkData> codec = BlockVolumeChunkData.CODEC;
		return codec.parse(NbtOps.INSTANCE, tag)
				.resultOrPartial(error -> LOGGER.warn("Failed to decode block volume data: {}", error))
				.orElse(null);
	}

	/**
	 * 唤醒附加数据表（触发静态字段初始化）。仅用于初始化阶段，无其他逻辑。
	 */
	public static void registerAll() {
	}
}
