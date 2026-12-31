package com.limelight.home;

import androidx.annotation.Nullable;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import java.util.List;

/** Which PC is selected when the home screen opens. */
public final class HomeSelection {
    private HomeSelection() {}

    /**
     * The last one used if it is in the list, else the first one online and paired. A PC that was asked for, by a
     * shortcut or before the activity was made again, comes before these: see HomeScreen.
     */
    @Nullable
    public static String initial(List<ComputerDetails> computers, @Nullable String lastUuid) {
        for (ComputerDetails d : computers) {
            if (d.uuid.equals(lastUuid)) {
                return lastUuid;
            }
        }
        for (ComputerDetails d : computers) {
            if (d.state == ComputerDetails.State.ONLINE && d.pairState == PairState.PAIRED) {
                return d.uuid;
            }
        }
        return null;
    }
}
