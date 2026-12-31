package com.limelight.phonekeyboard;

import static org.junit.Assert.assertTrue;

import org.junit.rules.ExternalResource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.concurrent.TimeUnit;

/**
 * The phone keyboard's server has one fixed port for the whole computer. This keeps it for one test at a time, also
 * among the processes that run tests side by side: who holds the port before it may use it.
 */
final class PhoneKeyboardPort extends ExternalResource {
    private ServerSocket turn;

    @Override
    protected void before() throws Exception {
        long end = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
        while (turn == null) {
            ServerSocket mine = new ServerSocket();
            try {
                mine.setReuseAddress(false);
                mine.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PhoneKeyboardServer.PORT - 1));
                turn = mine;
            } catch (IOException e) {
                mine.close();
                assertTrue("Another test keeps the port", System.nanoTime() < end);
                Thread.sleep(20);
            }
        }
    }

    @Override
    protected void after() {
        try {
            turn.close();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
