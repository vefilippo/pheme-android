package com.limelight.home;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

/** What a PC's card says. */
public enum ConsoleStatus {
    CHECKING, ONLINE, RUNNING, NOT_PAIRED, OFFLINE;

    public static ConsoleStatus of(ComputerDetails d) {
        if (d.state == ComputerDetails.State.UNKNOWN) {
            return CHECKING;
        }
        if (d.state == ComputerDetails.State.OFFLINE) {
            return OFFLINE;
        }
        if (d.pairState != PairState.PAIRED) {
            return NOT_PAIRED;
        }
        return d.runningGameId != 0 ? RUNNING : ONLINE;
    }
}
