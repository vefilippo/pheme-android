package com.limelight;

/** The end of a stream. */
final class StreamEnd {
    private boolean hurried;

    /** Something else waits for the end now, and can do without it. On any thread, also before stop(). */
    synchronized void hurry() {
        hurried = true;
        notifyAll();
    }

    /**
     * Runs stop on a thread of its own and waits for it, but no longer than the limit once there is a hurry. It then
     * goes on by itself. Not for the main thread.
     *
     * @return whether it has ended
     */
    boolean stop(Runnable stop, long limitMs) {
        // Of this call: an earlier stop may still be going on
        boolean[] ended = new boolean[1];
        new Thread(() -> {
            try {
                stop.run();
            } finally {
                synchronized (this) {
                    ended[0] = true;
                    notifyAll();
                }
            }
        }, "Stream end").start();
        long start = System.nanoTime();
        synchronized (this) {
            try {
                while (!ended[0]) {
                    if (!hurried) {
                        // It may never end, so don't wake up to look
                        wait();
                        continue;
                    }
                    long left = limitMs - (System.nanoTime() - start) / 1_000_000;
                    if (left <= 0) {
                        LimeLog.warning("The stream has not ended after " + limitMs + " ms");
                        return false;
                    }
                    wait(left);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }
}
