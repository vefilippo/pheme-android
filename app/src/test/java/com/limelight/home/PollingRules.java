package com.limelight.home;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Makes a {@link HomeBench} poll by the rules of ComputerManagerService: the first reports come from inside
 * startPolling(), each PC then has a thread that ends when polling does, and startPolling() makes a new one only where
 * there is none, even if the one there has ended. Its app list pollers start a thread at every start() and end only the last.
 */
final class PollingRules {
    private static final class Tuple {
        final ComputerDetails computer;
        final AtomicInteger polls = new AtomicInteger();
        Thread thread;

        Tuple(ComputerDetails computer) {
            this.computer = computer;
        }
    }

    private final List<Tuple> tuples = new ArrayList<>();
    private final List<Thread> listThreads = new ArrayList<>();
    private volatile boolean active;
    private volatile ComputerManagerListener listener;

    PollingRules(HomeBench home) {
        for (ComputerDetails computer : home.saved.values()) {
            tuples.add(new Tuple(computer));
        }
        doAnswer(call -> {
            start(call.getArgument(0));
            home.listener = listener;
            home.pollingStarts++;
            return null;
        }).when(home.binder).startPolling(any());
        doAnswer(call -> {
            stop();
            home.listener = null;
            return null;
        }).when(home.binder).stopPolling();
        doAnswer(call -> {
            for (Tuple tuple : tuples) {
                if (tuple.computer.uuid.equals(call.getArgument(0))) {
                    tuple.computer.state = ComputerDetails.State.UNKNOWN;
                }
            }
            return null;
        }).when(home.binder).invalidateStateForComputer(anyString());
        when(home.binder.createAppListPoller(any())).thenAnswer(call -> listPoller());
    }

    private void start(ComputerManagerListener newListener) {
        active = true;
        listener = newListener;
        synchronized (tuples) {
            for (Tuple tuple : tuples) {
                newListener.notifyComputerUpdated(tuple.computer);
                if (tuple.thread == null) {
                    tuple.thread = pollingThread(tuple);
                    tuple.thread.start();
                }
            }
        }
    }

    private void stop() {
        active = false;
        synchronized (tuples) {
            for (Tuple tuple : tuples) {
                if (tuple.thread != null) {
                    tuple.thread.interrupt();
                    tuple.thread = null;
                }
            }
        }
        listener = null;
    }

    private Thread pollingThread(Tuple tuple) {
        return new Thread() {
            @Override
            public void run() {
                while (!isInterrupted() && active && tuple.thread == this) {
                    tuple.computer.state = ComputerDetails.State.ONLINE;
                    tuple.polls.incrementAndGet();
                    ComputerManagerListener now = listener;
                    if (now != null) {
                        now.notifyComputerUpdated(tuple.computer);
                    }
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        };
    }

    private ComputerManagerService.ApplistPoller listPoller() {
        ComputerManagerService.ApplistPoller poller = mock(ComputerManagerService.ApplistPoller.class);
        Thread[] last = {null};
        doAnswer(call -> {
            last[0] = new Thread(() -> {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException ignored) {
                    // Stopped
                }
            });
            last[0].start();
            synchronized (listThreads) {
                listThreads.add(last[0]);
            }
            return null;
        }).when(poller).start();
        doAnswer(call -> {
            if (last[0] != null) {
                last[0].interrupt();
                last[0].join();
                last[0] = null;
            }
            return null;
        }).when(poller).stop();
        return poller;
    }

    int polls(String uuid) {
        for (Tuple tuple : tuples) {
            if (tuple.computer.uuid.equals(uuid)) {
                return tuple.polls.get();
            }
        }
        return 0;
    }

    /** Threads that ask for a list of games now. */
    int listPolls() {
        int alive = 0;
        synchronized (listThreads) {
            for (Thread thread : listThreads) {
                alive += thread.isAlive() ? 1 : 0;
            }
        }
        return alive;
    }

    void end() {
        stop();
        synchronized (listThreads) {
            for (Thread thread : listThreads) {
                thread.interrupt();
            }
        }
    }
}
