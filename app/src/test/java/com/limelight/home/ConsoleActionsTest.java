package com.limelight.home;

import static com.limelight.home.ConsoleActions.Id.*;
import static org.junit.Assert.assertEquals;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.junit.Test;

import java.util.Arrays;

/** The card menu: same actions, order and conditions as the old PC screen's menu. */
public class ConsoleActionsTest {
    private static ComputerDetails pc(ComputerDetails.State state, PairState pair, int running, boolean nvidia) {
        ComputerDetails d = new ComputerDetails();
        d.state = state;
        d.pairState = pair;
        d.runningGameId = running;
        d.nvidiaServer = nvidia;
        return d;
    }

    private static void assertActions(ComputerDetails d, ConsoleActions.Id... expected) {
        assertEquals(Arrays.asList(expected), ConsoleActions.forComputer(d));
    }

    @Test
    public void offlineOffersWakeFirst() {
        assertActions(pc(ComputerDetails.State.OFFLINE, PairState.PAIRED, 7, false),
                WAKE, NVIDIA_NOTICE, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void checkingOffersTheSameAsOffline() {
        assertActions(pc(ComputerDetails.State.UNKNOWN, null, 0, false),
                WAKE, NVIDIA_NOTICE, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void notPairedApolloOffersBothPairings() {
        assertActions(pc(ComputerDetails.State.ONLINE, PairState.NOT_PAIRED, 7, false),
                PAIR_OTP, PAIR_PIN, OPEN_APOLLO, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void notPairedGeForceShowsTheNotice() {
        assertActions(pc(ComputerDetails.State.ONLINE, PairState.NOT_PAIRED, 0, true),
                PAIR_OTP, PAIR_PIN, NVIDIA_NOTICE, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void pairedAndIdle() {
        assertActions(pc(ComputerDetails.State.ONLINE, PairState.PAIRED, 0, false),
                OPEN_APOLLO, SHOW_ALL, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void pairedWithAGameOffersResumeAndQuit() {
        assertActions(pc(ComputerDetails.State.ONLINE, PairState.PAIRED, 7, false),
                RESUME, QUIT, OPEN_APOLLO, SHOW_ALL, TEST_NETWORK, DELETE, DETAILS);
    }

    @Test
    public void pairedGeForceShowsTheNotice() {
        assertActions(pc(ComputerDetails.State.ONLINE, PairState.PAIRED, 0, true),
                NVIDIA_NOTICE, SHOW_ALL, TEST_NETWORK, DELETE, DETAILS);
    }
}
