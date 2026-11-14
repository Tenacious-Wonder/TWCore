package org.twcore.api.event;

import net.minecraft.resources.ResourceLocation;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * <h1>TW Core 事件容器</h1>
 * <p>
 * Forge 端的监听器容器：维护一组回调，并按注册时指定的阶段顺序派发。语义与 Fabric 的
 * {@code Event} 一致——只提供 {@code register} 与 {@code invoker()}，不依赖平台的事件总线，
 * 因此订阅方在 Forge / Fabric 上写出的代码相同。
 * </p>
 *
 * <h2>阶段与顺序</h2>
 * <p>
 * 同一阶段内按注册顺序派发，阶段之间按 {@link TwEventPhases} 的声明顺序派发；不指定阶段
 * 等同 {@link TwEventPhases#NORMAL}。阶段只决定顺序，不改变回调能做什么。
 * </p>
 *
 * <h2>为什么不用 Forge 事件总线</h2>
 * <p>
 * 本包中的命中 / 伤害事件需要「回调返回结果、结果逐层叠加、可提前终止」的语义。
 * Forge 的 {@code @SubscribeEvent} 监听器返回值不参与这种链式计算，若改用它，每个订阅方
 * 都要自行读取并改写可变状态，容易出错。本容器把这些语义留在事件类内部，订阅方只需返回结果。
 * </p>
 *
 * @param <T> 回调类型
 * @see TwEventPhases
 */
public final class TwEvent<T> {

	/** 已注册的回调与它所属的阶段。 */
	private record Entry<T>(ResourceLocation phase, T listener) {
	}

	private final List<ResourceLocation> phases;
	private final Function<List<T>, T> invokerFactory;
	private final List<Entry<T>> entries = new CopyOnWriteArrayList<>();

	private TwEvent(List<ResourceLocation> phases, Function<List<T>, T> invokerFactory) {
		this.phases = List.copyOf(phases);
		this.invokerFactory = invokerFactory;
	}

	/**
	 * 创建一个只有单一阶段的事件。
	 *
	 * @param invokerFactory 把有序回调列表包装成派发器的工厂
	 * @param <T>            回调类型
	 */
	public static <T> TwEvent<T> arrayBacked(Class<T> type, Function<List<T>, T> invokerFactory) {
		return new TwEvent<>(List.of(TwEventPhases.NORMAL), invokerFactory);
	}

	/**
	 * 创建一个带阶段划分的事件。
	 *
	 * @param invokerFactory 把有序回调列表包装成派发器的工厂
	 * @param phases         阶段，按派发顺序给出
	 * @param <T>            回调类型
	 */
	@SafeVarargs
	public static <T> TwEvent<T> withPhases(Class<T> type, Function<List<T>, T> invokerFactory, ResourceLocation... phases) {
		return new TwEvent<>(List.of(phases), invokerFactory);
	}

	/**
	 * 在默认阶段注册回调。
	 *
	 * @param listener 回调
	 */
	public void register(T listener) {
		register(TwEventPhases.NORMAL, listener);
	}

	/**
	 * 在指定阶段注册回调。
	 *
	 * @param phase    阶段，应在创建事件时声明过
	 * @param listener 回调
	 */
	public void register(ResourceLocation phase, T listener) {
		if (listener == null) {
			throw new NullPointerException("listener");
		}
		entries.add(new Entry<>(phase == null ? TwEventPhases.NORMAL : phase, listener));
	}

	/**
	 * 按阶段与注册顺序取出派发器。
	 *
	 * @return 依次调用所有回调的派发器
	 */
	public T invoker() {
		List<T> ordered = entries.stream()
				.sorted(Comparator.comparingInt(entry -> phaseIndex(entry.phase())))
				.map(Entry::listener)
				.toList();
		return invokerFactory.apply(ordered);
	}

	/** 未声明的阶段一律按默认阶段处理，避免订阅方写错阶段导致回调整体丢失。 */
	private int phaseIndex(ResourceLocation phase) {
		int index = phases.indexOf(phase);
		return index >= 0 ? index : phases.indexOf(TwEventPhases.NORMAL);
	}
}
