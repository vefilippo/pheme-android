package com.limelight.home;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.Nullable;

import com.limelight.R;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.kit.IntConsumer;
import com.limelight.ui.kit.ShortMessage;

/**
 * Starting a game ends the one that runs on the PC, and its unsaved progress is lost. So nothing starts, or is quit,
 * before the PC has said what it runs since the updates (last) began: what was known before a stream is no answer. A
 * press that comes earlier is kept for a moment. There is one at a time. Main thread only.
 */
final class StartGate {
    interface Host {
        /** Null until the service is ready. */
        @Nullable
        ComputerManagerBinder binder();

        /** The PC as it was last reported. */
        @Nullable
        ComputerDetails computer(String uuid);

        /** A press began or stopped waiting, or has waited long enough to be shown. */
        void onWaitChanged();
    }

    private static final long LONGEST_WAIT_MS = 5000;
    /** Most answers come sooner, and then a sign would only flicker. */
    private static final long SHOW_AFTER_MS = 300;

    private final Activity activity;
    private final Host host;
    private final RunningNames names;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = this::onWaitedTooLong, show = this::show;

    /** When the updates began. Older answers don't count. */
    private long since = Long.MAX_VALUE;

    /** What waits, or null. */
    @Nullable
    private Runnable waiting;
    private String uuid;
    private int appId;
    private boolean shown;
    private long waitingSince;

    StartGate(Activity activity, Host host, RunningNames names) {
        this.activity = activity;
        this.host = host;
        this.names = names;
    }

    void onUpdatesStarting() {
        since = SystemClock.elapsedRealtime();
    }

    /** Something else has begun, such as pairing: what waits doesn't fit any more. */
    void onUpdatesStopped() {
        since = Long.MAX_VALUE;
        cancel();
    }

    /** Call it after the host has taken note of what was reported. */
    void onComputer(ComputerDetails details) {
        if (waiting == null || !details.uuid.equals(uuid)) {
            return;
        }
        if (details.state == ComputerDetails.State.OFFLINE) {
            giveUp(PendingQuits.isPending(uuid));
        } else if (isFresh(details)) {
            Runnable action = waiting;
            cancel();
            // If it isn't paired any more, the page says so
            if (ConsoleStatus.of(details) != ConsoleStatus.NOT_PAIRED) {
                action.run();
            }
        }
    }

    private boolean isFresh(ComputerDetails computer) {
        return computer.state == ComputerDetails.State.ONLINE && computer.polledAtMs >= since
                && !PendingQuits.mayPrecedeEnd(computer.uuid, computer.polledAtMs);
    }

    /** Runs the action as soon as it is known what the PC runs, which may be now. It takes the place of what waits. */
    void whenKnown(String uuid, int appId, Runnable action) {
        cancel();
        if (host.binder() == null) {
            ShortMessage.show(activity, R.string.error_manager_not_running, true);
            return;
        }
        ComputerDetails computer = host.computer(uuid);
        if (computer == null) {
            return;
        }
        if (isFresh(computer)) {
            action.run();
            return;
        }
        if (computer.state == ComputerDetails.State.OFFLINE) {
            giveUp(PendingQuits.isPending(uuid));
            return;
        }
        this.uuid = uuid;
        this.appId = appId;
        waiting = action;
        waitingSince = SystemClock.elapsedRealtime();
        main.postDelayed(show, SHOW_AFTER_MS);
        main.postDelayed(giveUp, LONGEST_WAIT_MS);
        host.onWaitChanged();
    }

    /**
     * Starts a game, or goes on with it, when that ends no other one or the user has agreed.
     *
     * @param agreedToQuit the game that the user has agreed to quit, or 0
     * @param go gets the game that has to be quit for it, or 0. Another one can still begin before the stream does.
     */
    void start(String uuid, int appId, int agreedToQuit, IntConsumer go) {
        whenKnown(uuid, appId, () -> {
            ComputerDetails computer = host.computer(uuid);
            int running = computer == null ? 0 : computer.runningGameId;
            if (running == 0 || running == appId) {
                go.accept(0);
            } else if (running == agreedToQuit) {
                go.accept(running);
            } else {
                HomeGames.askQuit(activity, names.get(uuid, running), R.string.home_quit_start,
                        () -> start(uuid, appId, running, go));
            }
        });
    }

    /**
     * Quits the game that runs, whichever it is, when the user has agreed to that one.
     *
     * @param shownOn the game to show the wait on, or 0
     * @param agreedToQuit the game that the user has agreed to quit, or 0
     * @param go gets the game that runs
     */
    void quit(String uuid, int shownOn, int agreedToQuit, IntConsumer go) {
        whenKnown(uuid, shownOn, () -> {
            ComputerDetails computer = host.computer(uuid);
            int running = computer == null ? 0 : computer.runningGameId;
            if (running == 0) {
                ShortMessage.show(activity, R.string.home_quit_nothing, false);
            } else if (running == agreedToQuit) {
                go.accept(running);
            } else {
                HomeGames.askQuit(activity, names.get(uuid, running), R.string.home_quit, () -> quit(uuid, shownOn, running, go));
            }
        });
    }

    boolean isWaiting() {
        return waiting != null;
    }

    /** Whether to show that this PC is being asked. */
    boolean isShownFor(String uuid) {
        return shown && uuid.equals(this.uuid);
    }

    /** The game to show the wait on, or 0. */
    int shownGame() {
        return shown ? appId : 0;
    }

    void cancel() {
        if (waiting == null) {
            return;
        }
        waiting = null;
        shown = false;
        main.removeCallbacks(show);
        main.removeCallbacks(giveUp);
        host.onWaitChanged();
    }

    private void show() {
        shown = true;
        host.onWaitChanged();
    }

    private void onWaitedTooLong() {
        ComputerDetails computer = host.computer(uuid);
        // It answers, so what was missing is the end of a quit, which may have come just now
        boolean answers = computer != null && computer.state == ComputerDetails.State.ONLINE && computer.polledAtMs >= waitingSince;
        giveUp(answers || PendingQuits.isPending(uuid));
    }

    private void giveUp(boolean quitting) {
        cancel();
        if (quitting) {
            ShortMessage.show(activity, R.string.home_quit_busy, true);
        } else {
            ShortMessage.show(activity, R.string.pair_pc_offline, false);
        }
    }
}
