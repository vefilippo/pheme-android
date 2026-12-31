package com.limelight.home;

import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;

/** The actions in a PC card's menu, in the order they are listed. */
public final class ConsoleActions {
    public enum Id {
        WAKE, PAIR_OTP, PAIR_PIN, RESUME, QUIT, OPEN_APOLLO, NVIDIA_NOTICE, SHOW_ALL, TEST_NETWORK, DELETE, DETAILS
    }

    private ConsoleActions() {}

    public static List<Id> forComputer(ComputerDetails d) {
        List<Id> actions = new ArrayList<>();
        ConsoleStatus status = ConsoleStatus.of(d);

        if (status == ConsoleStatus.OFFLINE || status == ConsoleStatus.CHECKING) {
            actions.add(Id.WAKE);
            actions.add(Id.NVIDIA_NOTICE);
        }
        else if (status == ConsoleStatus.NOT_PAIRED) {
            actions.add(Id.PAIR_OTP);
            actions.add(Id.PAIR_PIN);
            actions.add(d.nvidiaServer ? Id.NVIDIA_NOTICE : Id.OPEN_APOLLO);
        }
        else {
            if (status == ConsoleStatus.RUNNING) {
                actions.add(Id.RESUME);
                actions.add(Id.QUIT);
            }
            actions.add(d.nvidiaServer ? Id.NVIDIA_NOTICE : Id.OPEN_APOLLO);
            actions.add(Id.SHOW_ALL);
        }

        actions.add(Id.TEST_NETWORK);
        actions.add(Id.DELETE);
        actions.add(Id.DETAILS);
        return actions;
    }
}
