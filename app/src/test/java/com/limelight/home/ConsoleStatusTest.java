package com.limelight.home;

import static org.junit.Assert.assertEquals;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.junit.Test;

/** One test per row of the PC table in the interface design. */
public class ConsoleStatusTest {
    private static ComputerDetails pc(ComputerDetails.State state, PairState pair, int running) {
        ComputerDetails d = new ComputerDetails();
        d.state = state;
        d.pairState = pair;
        d.runningGameId = running;
        return d;
    }

    @Test
    public void unknownStateIsChecking() {
        assertEquals(ConsoleStatus.CHECKING,
                ConsoleStatus.of(pc(ComputerDetails.State.UNKNOWN, PairState.PAIRED, 7)));
    }

    @Test
    public void pairedAndIdleIsOnline() {
        assertEquals(ConsoleStatus.ONLINE,
                ConsoleStatus.of(pc(ComputerDetails.State.ONLINE, PairState.PAIRED, 0)));
    }

    @Test
    public void pairedWithAGameIsRunning() {
        assertEquals(ConsoleStatus.RUNNING,
                ConsoleStatus.of(pc(ComputerDetails.State.ONLINE, PairState.PAIRED, 7)));
    }

    @Test
    public void onlineButNotPairedIsNotPairedEvenWithAGame() {
        assertEquals(ConsoleStatus.NOT_PAIRED,
                ConsoleStatus.of(pc(ComputerDetails.State.ONLINE, PairState.NOT_PAIRED, 7)));
        assertEquals(ConsoleStatus.NOT_PAIRED,
                ConsoleStatus.of(pc(ComputerDetails.State.ONLINE, null, 0)));
    }

    @Test
    public void offlineIsOffline() {
        assertEquals(ConsoleStatus.OFFLINE,
                ConsoleStatus.of(pc(ComputerDetails.State.OFFLINE, PairState.PAIRED, 7)));
    }
}
