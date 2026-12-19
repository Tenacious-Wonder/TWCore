package org.twcore.api.event;

import net.minecraft.resources.ResourceLocation;

import java.util.Comparator;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
	private static final Logger LOGGER = LoggerFactory.getLogger(TwEvent.class);

	/** 已注册的回调与它所属的阶段。 */
	private record Entry<T>(ResourceLocation phase, T listener) {
	}

	private final List<ResourceLocation> phases;
	private final Set<ResourceLocation> knownPhases = new LinkedHashSet<>();
	private final List<PhaseOrdering> phaseOrderings = new ArrayList<>();
	private record PhaseOrdering(ResourceLocation earlier, ResourceLocation later) { }
	private final Function<List<T>, T> invokerFactory;
	private final List<Entry<T>> entries = new CopyOnWriteArrayList<>();
	private volatile T cachedInvoker;

	private TwEvent(List<ResourceLocation> phases, Function<List<T>, T> invokerFactory) {
		this.phases = List.copyOf(phases);
		this.knownPhases.addAll(phases);
		if (!this.phases.contains(TwEventPhases.NORMAL)) {
			throw new IllegalArgumentException("Declared phases must include the default phase " + TwEventPhases.NORMAL);
		}
		if (this.phases.stream().distinct().count() != this.phases.size()) {
			throw new IllegalArgumentException("Event phases must be unique");
		}
		this.invokerFactory = invokerFactory;
	}

	/**
	 * 创建一个只有单一阶段的事件。
	 *
	 * @param invokerFactory 把有序回调列表包装成派发器的工厂
	 * @param <T>            回调类型
	 */
	public static <T> TwEvent<T> arrayBacked(Class<T> type, Function<List<T>, T> invokerFactory) {
		if (type == null) throw new NullPointerException("type");
		if (invokerFactory == null) throw new NullPointerException("invokerFactory");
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
		if (type == null) throw new NullPointerException("type");
		if (invokerFactory == null) throw new NullPointerException("invokerFactory");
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
	 * @param phase    阶段；未知阶段会按需创建，与 Fabric Event.register 语义一致
	 * @param listener 回调
	 */
	public void register(ResourceLocation phase, T listener) {
		if (listener == null) throw new NullPointerException("listener");
		if (phase == null) throw new NullPointerException("phase");
		synchronized (this) {
			knownPhases.add(phase);
			entries.add(new Entry<>(phase, listener));
			cachedInvoker = null;
		}
	}

	/**
	 * 声明阶段顺序约束：{@code earlier} 阶段的监听器先于 {@code later} 阶段执行。
	 * 未知阶段会按需创建。约束采用稳定拓扑排序；若形成环，会记录警告并尽力满足可满足的约束，
	 * 其余阶段按稳定插入顺序排列，与 Fabric Event 的宽松语义一致。
	 */
	public synchronized void addPhaseOrdering(ResourceLocation earlier, ResourceLocation later) {
		if (earlier == null || later == null) throw new NullPointerException("phase");
		if (earlier.equals(later)) throw new IllegalArgumentException("A phase cannot be ordered before itself");
		knownPhases.add(earlier);
		knownPhases.add(later);
		PhaseOrdering ordering = new PhaseOrdering(earlier, later);
		if (phaseOrderings.contains(ordering)) return;
		phaseOrderings.add(ordering);
		List<ResourceLocation> ordered = orderedPhases();
		if (hasCycle()) {
			LOGGER.warn("Incompatible event phase ordering constraints for {}: cycle detected; some constraints may be ignored", this);
		}
		cachedInvoker = null;
	}

	private List<ResourceLocation> orderedPhases() {
		List<ResourceLocation> result = new ArrayList<>();
		Set<ResourceLocation> remaining = new LinkedHashSet<>(knownPhases);
		while (!remaining.isEmpty()) {
			ResourceLocation next = remaining.stream()
					.filter(candidate -> phaseOrderings.stream().noneMatch(edge -> edge.later().equals(candidate) && remaining.contains(edge.earlier())))
					.findFirst().orElse(null);
			if (next == null) {
				// A cycle makes a complete topological order impossible. Keep the result deterministic
				// and preserve insertion order for the unresolved remainder, as Fabric does best-effort.
				result.addAll(remaining);
				break;
			}
			result.add(next);
			remaining.remove(next);
		}
		return result;
	}

	private boolean hasCycle() {
		Set<ResourceLocation> remaining = new LinkedHashSet<>(knownPhases);
		while (!remaining.isEmpty()) {
			ResourceLocation next = remaining.stream()
					.filter(candidate -> phaseOrderings.stream().noneMatch(edge -> edge.later().equals(candidate) && remaining.contains(edge.earlier())))
					.findFirst().orElse(null);
			if (next == null) return true;
			remaining.remove(next);
		}
		return false;
	}

	/**
	 * 按阶段与注册顺序取出派发器。派发器会缓存，新增监听器时失效，避免高频事件每次
	 * 触发都重新排序和分配回调包装对象。
	 *
	 * @return 依次调用所有回调的派发器
	 */
	public T invoker() {
		T current = cachedInvoker;
		if (current != null) return current;

		synchronized (this) {
			current = cachedInvoker;
			if (current == null) {
				List<ResourceLocation> phaseOrder = orderedPhases();
				List<T> ordered = entries.stream()
						.sorted(Comparator.comparingInt(entry -> phaseOrder.indexOf(entry.phase())))
						.map(Entry::listener)
						.toList();
				current = invokerFactory.apply(ordered);
				if (current == null) throw new IllegalStateException("Event invoker factory returned null");
				cachedInvoker = current;
			}
		}
		return current;
	}
}
