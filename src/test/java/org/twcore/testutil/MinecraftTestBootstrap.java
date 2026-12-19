package org.twcore.testutil;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;

import java.lang.reflect.Field;

/** Initializes only Minecraft's built-in registries for isolated JUnit tests. */
public final class MinecraftTestBootstrap {
    private static boolean initialized;

    private MinecraftTestBootstrap() {
    }

    public static synchronized void initialize() {
        if (initialized) {
            return;
        }

        SharedConstants.tryDetectVersion();
        try {
            // Mark the vanilla bootstrap as complete without invoking Forge's full
            // Bootstrap.bootStrap() path (which also initializes Forge runtime hooks).
            Field bootstrapped = Bootstrap.class.getDeclaredField("isBootstrapped");
            bootstrapped.setAccessible(true);
            bootstrapped.setBoolean(null, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to prepare Minecraft bootstrap for tests", e);
        }

        BuiltInRegistries.bootStrap();
        initialized = true;
    }
}
