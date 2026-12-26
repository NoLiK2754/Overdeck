package com.durakmod.core.radio;

import com.durakmod.core.media.RadioSlotTracker;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * Server-side coordinator enforcing the global limit of simultaneously playing radios.
 */
public final class ActiveRadioManager {
    private static final RadioSlotTracker<GlobalPos> TRACKER =
            new RadioSlotTracker<>(RadioSlotTracker.DEFAULT_MAX_SLOTS);

    private ActiveRadioManager() {
    }

    public static boolean tryAcquire(@Nullable MinecraftServer server, @Nullable GlobalPos pos) {
        if (pos == null) {
            return false;
        }
        if (server != null) {
            validateAll(server);
        }
        return TRACKER.tryAcquire(pos);
    }

    public static void release(@Nullable GlobalPos pos) {
        if (pos != null) {
            TRACKER.release(pos);
        }
    }

    public static void clear() {
        TRACKER.clear();
    }

    public static void validateAll(@Nullable MinecraftServer server) {
        if (server == null) {
            return;
        }
        TRACKER.retainIf(pos -> {
            ServerLevel level = server.getLevel(pos.dimension());
            return level != null
                    && level.isLoaded(pos.pos())
                    && level.getBlockEntity(pos.pos()) instanceof RadioSource src
                    && src.isRadioPlaying();
        });
    }
}
