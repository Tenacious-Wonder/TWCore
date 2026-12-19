package org.twcore.api.event;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TwEventTest {

    @Test
    void callbacksRunByDeclaredPhaseAndThenRegistrationOrder() {
        ResourceLocation high = ResourceLocation.fromNamespaceAndPath("test", "high");
        ResourceLocation normal = TwEventPhases.NORMAL;
        ResourceLocation low = ResourceLocation.fromNamespaceAndPath("test", "low");
        List<String> calls = new ArrayList<>();

        TwEvent<Runnable> event = TwEvent.withPhases(
                Runnable.class,
                callbacks -> () -> callbacks.forEach(Runnable::run),
                high, normal, low);

        event.register(low, () -> calls.add("low-first"));
        event.register(high, () -> calls.add("high"));
        event.register(normal, () -> calls.add("normal-first"));
        event.register(normal, () -> calls.add("normal-second"));
        event.register(low, () -> calls.add("low-second"));

        event.invoker().run();

        assertEquals(List.of("high", "normal-first", "normal-second", "low-first", "low-second"), calls);
    }

    @Test
    void unknownPhaseIsCreatedOnRegistration() {
        ResourceLocation custom = ResourceLocation.fromNamespaceAndPath("test", "created");
        List<String> calls = new ArrayList<>();
        TwEvent<Runnable> event = TwEvent.arrayBacked(
                Runnable.class, callbacks -> () -> callbacks.forEach(Runnable::run));
        event.register(custom, () -> calls.add("custom"));
        event.invoker().run();
        assertEquals(List.of("custom"), calls);
    }

    @Test
    void addPhaseOrderingOrdersDynamicallyCreatedPhases() {
        ResourceLocation first = ResourceLocation.fromNamespaceAndPath("test", "first");
        ResourceLocation second = ResourceLocation.fromNamespaceAndPath("test", "second");
        List<String> calls = new ArrayList<>();
        TwEvent<Runnable> event = TwEvent.arrayBacked(
                Runnable.class, callbacks -> () -> callbacks.forEach(Runnable::run));
        event.register(second, () -> calls.add("second"));
        event.register(first, () -> calls.add("first"));
        event.addPhaseOrdering(first, second);
        event.invoker().run();
        assertEquals(List.of("first", "second"), calls);
    }

    @Test
    void cyclicPhaseOrderingWarnsAndKeepsBestEffortDeterministicOrder() {
        ResourceLocation a = ResourceLocation.fromNamespaceAndPath("test", "a");
        ResourceLocation b = ResourceLocation.fromNamespaceAndPath("test", "b");
        List<String> calls = new ArrayList<>();
        TwEvent<Runnable> event = TwEvent.arrayBacked(
                Runnable.class, callbacks -> () -> callbacks.forEach(Runnable::run));
        event.register(a, () -> calls.add("a"));
        event.register(b, () -> calls.add("b"));
        event.addPhaseOrdering(a, b);
        event.addPhaseOrdering(b, a); // Fabric logs a warning; it does not reject the constraint.
        event.invoker().run();
        assertEquals(List.of("a", "b"), calls);
    }

    @Test
    void registrationAfterInvokerCreationInvalidatesCache() {
        ResourceLocation declared = ResourceLocation.fromNamespaceAndPath("test", "declared");
        ResourceLocation unknown = ResourceLocation.fromNamespaceAndPath("test", "unknown");
        List<String> calls = new ArrayList<>();
        TwEvent<Runnable> event = TwEvent.withPhases(
                Runnable.class, callbacks -> () -> callbacks.forEach(Runnable::run), TwEventPhases.NORMAL, declared);

        event.invoker();
        event.register(unknown, () -> calls.add("unknown"));
        event.invoker().run();
        assertEquals(List.of("unknown"), calls);
    }
    @Test
    void registeringAnotherListenerInvalidatesTheCachedInvoker() {
        List<String> calls = new ArrayList<>();
        TwEvent<Runnable> event = TwEvent.arrayBacked(
                Runnable.class, callbacks -> () -> callbacks.forEach(Runnable::run));

        Runnable firstInvoker = event.invoker();
        firstInvoker.run();
        event.register(() -> calls.add("registered-later"));

        event.invoker().run();
        assertEquals(List.of("registered-later"), calls);
    }

}
