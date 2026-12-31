package com.limelight.home;

import android.app.Activity;
import android.app.ActivityManager;

import androidx.annotation.Nullable;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.Question;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.DetailsText;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.ServerHelper;

import java.util.ArrayList;
import java.util.List;

/** The menu of a PC's card, and what its actions do. */
final class ConsoleMenu {
    interface Host extends HomeUpdates {
        void showAllGames(String uuid);

        void remove(ComputerDetails computer);

        /** The PC as it was last reported. */
        @Nullable
        ComputerDetails computer(String uuid);
    }

    private final Activity activity;
    private final Host host;
    private final ConsolePairing pairing;
    private final RunningNames names;
    private final StartGate gate;

    ConsoleMenu(Activity activity, Host host, ConsolePairing pairing, RunningNames names, StartGate gate) {
        this.activity = activity;
        this.host = host;
        this.pairing = pairing;
        this.names = names;
        this.gate = gate;
    }

    /** The list stands still while the menu is open. */
    void open(ComputerDetails computer, CharSequence status) {
        if (ActionSheet.isOpenOver(activity)) {
            // The updates are that one's to start again
            return;
        }
        List<ActionItem> items = new ArrayList<>();
        for (ConsoleActions.Id action : ConsoleActions.forComputer(computer)) {
            boolean danger = action == ConsoleActions.Id.QUIT || action == ConsoleActions.Id.DELETE;
            items.add(new ActionItem(action.ordinal(), activity.getString(label(action)), danger, null));
        }
        host.stopUpdates();
        if (!ActionSheet.show(activity, computer.name, status, items,
                id -> run(ConsoleActions.Id.values()[id], computer), host::startUpdates).isShowing()) {
            host.startUpdates();
        }
    }

    private static int label(ConsoleActions.Id action) {
        switch (action) {
            case WAKE: return R.string.home_wake;
            case PAIR_OTP: return R.string.home_pair_otp;
            case PAIR_PIN: return R.string.home_pair_pin;
            case RESUME: return R.string.home_resume;
            case QUIT: return R.string.home_quit;
            case OPEN_APOLLO: return R.string.home_open_apollo;
            case NVIDIA_NOTICE: return R.string.home_nvidia_notice;
            case SHOW_ALL: return R.string.home_show_all;
            case TEST_NETWORK: return R.string.home_test_network;
            case DELETE: return R.string.home_remove;
            default: return R.string.home_details;
        }
    }

    private void run(ConsoleActions.Id action, ComputerDetails computer) {
        switch (action) {
            case WAKE:
                pairing.wake(computer);
                break;
            case PAIR_OTP:
                pairing.askOneTimePassword(computer);
                break;
            case PAIR_PIN:
                pairing.pair(computer, null, null);
                break;
            case RESUME:
                gate.start(computer.uuid, computer.runningGameId, 0, agreed -> resume(computer, agreed));
                break;
            case QUIT:
                gate.quit(computer.uuid, computer.runningGameId, 0, running -> quit(computer.uuid, running));
                break;
            case OPEN_APOLLO:
                openApollo(computer);
                break;
            case NVIDIA_NOTICE:
                HelpLauncher.launchGameStreamEolFaq(activity);
                break;
            case SHOW_ALL:
                host.showAllGames(computer.uuid);
                break;
            case TEST_NETWORK:
                ServerHelper.doNetworkTest(activity);
                break;
            case DELETE:
                askRemove(computer);
                break;
            case DETAILS:
                Dialog.displayDialog(activity, activity.getString(R.string.title_details), DetailsText.of(activity, computer), false);
                break;
        }
    }

    /** The service, or null after saying that it isn't running. */
    @Nullable
    private ComputerManagerBinder binder() {
        ComputerManagerBinder binder = host.binder();
        if (binder == null) {
            ShortMessage.show(activity, R.string.error_manager_not_running, true);
        }
        return binder;
    }

    private String name(String uuid, int appId) {
        String name = names.get(uuid, appId);
        return name != null ? name : "app";
    }

    private void resume(ComputerDetails computer, int agreedToQuit) {
        ComputerManagerBinder binder = binder();
        ComputerDetails now = host.computer(computer.uuid);
        if (binder != null && now != null) {
            ServerHelper.doStart(activity, new NvApp(name(computer.uuid, computer.runningGameId), null, computer.runningGameId, false), now, binder, false, agreedToQuit);
        }
    }

    private void quit(String uuid, int appId) {
        ComputerManagerBinder binder = binder();
        ComputerDetails computer = host.computer(uuid);
        if (binder != null && computer != null) {
            ServerHelper.doQuit(activity, computer, new NvApp(name(uuid, appId), null, appId, false), binder, null);
        }
    }

    private void openApollo(ComputerDetails computer) {
        if (computer.activeAddress == null) {
            ShortMessage.show(activity, R.string.pcview_error_no_management_url, true);
            return;
        }
        HelpLauncher.launchUrl(activity,
                "https://" + computer.activeAddress.address + ":" + (computer.guessExternalPort() + 1));
    }

    private void askRemove(ComputerDetails computer) {
        if (ActivityManager.isUserAMonkey()) {
            LimeLog.info("Ignoring delete PC request from monkey");
            return;
        }
        Question.show(activity, activity.getString(R.string.home_remove_title, computer.name),
                activity.getString(R.string.home_remove_message), activity.getString(R.string.home_remove), true, () -> {
                    if (binder() != null) {
                        host.remove(computer);
                    }
                }, null);
    }
}
