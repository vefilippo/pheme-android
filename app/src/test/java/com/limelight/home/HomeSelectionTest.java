package com.limelight.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class HomeSelectionTest {
    private static ComputerDetails pc(String uuid, ComputerDetails.State state, PairState pair) {
        ComputerDetails d = new ComputerDetails();
        d.uuid = uuid;
        d.state = state;
        d.pairState = pair;
        return d;
    }

    private static final List<ComputerDetails> PCS = Arrays.asList(
            pc("off", ComputerDetails.State.OFFLINE, PairState.PAIRED),
            pc("new", ComputerDetails.State.ONLINE, PairState.NOT_PAIRED),
            pc("first", ComputerDetails.State.ONLINE, PairState.PAIRED),
            pc("second", ComputerDetails.State.ONLINE, PairState.PAIRED));

    @Test
    public void theLastOneEvenIfOff() {
        assertEquals("off", HomeSelection.initial(PCS, "off"));
    }

    @Test
    public void aForgottenLastPcIsSkipped() {
        assertEquals("first", HomeSelection.initial(PCS, "gone"));
    }

    @Test
    public void elseTheFirstOnlineAndPaired() {
        assertEquals("first", HomeSelection.initial(PCS, null));
    }

    @Test
    public void elseNone() {
        assertNull(HomeSelection.initial(PCS.subList(0, 2), null));
        assertNull(HomeSelection.initial(Collections.<ComputerDetails>emptyList(), "off"));
    }
}
