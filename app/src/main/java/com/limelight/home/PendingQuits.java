package com.limelight.home;

import android.os.SystemClock;

import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Games that are being quit, from the stream's menu or from home. Until the PC has done it, it still says that the game
 * runs; after a stream it is told only a second or more after the home screen is back. A slow PC can still carry it out
 * much later, so none is forgotten before its request has returned, which NvHTTP.quitApp() always does. Any thread.
 */
public final class PendingQuits {
    /** What is known of a PC's quits. */
    private static final class Pc {
        int pending;
        long lastEndedMs;
    }

    /** One quit. {@link #end} it whatever comes of it: until then nothing starts on that PC. */
    public static final class Quit {
        private final Pc pc;
        private boolean ended;

        private Quit(Pc pc) {
            this.pc = pc;
        }

        /** The PC has answered, or it is certain that it won't be told any more. A second call does nothing. */
        public void end() {
            synchronized (PendingQuits.class) {
                if (!ended) {
                    ended = true;
                    pc.pending--;
                    pc.lastEndedMs = SystemClock.elapsedRealtime();
                }
            }
        }
    }

    /** By the PC's uuid. */
    private static final Map<String, Pc> quits = new HashMap<>();

    private PendingQuits() {}

    public static synchronized Quit begin(@Nullable String uuid) {
        Pc pc = quits.get(uuid);
        if (pc == null) {
            pc = new Pc();
            quits.put(uuid, pc);
        }
        pc.pending++;
        return new Quit(pc);
    }

    public static synchronized boolean isPending(@Nullable String uuid) {
        Pc pc = quits.get(uuid);
        return pc != null && pc.pending > 0;
    }

    /** Whether what the PC said to a poll sent then may be about a game that is being quit. */
    public static synchronized boolean mayPrecedeEnd(@Nullable String uuid, long polledAtMs) {
        Pc pc = quits.get(uuid);
        return pc != null && (isPending(uuid) || polledAtMs < pc.lastEndedMs);
    }
}
