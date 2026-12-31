package com.limelight.home;

import android.app.Activity;
import android.text.InputType;

import androidx.annotation.Nullable;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.binding.PlatformBinding;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.ui.kit.InputWindow;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.Dialog;
import com.limelight.utils.NetworkErrors;
import com.limelight.utils.ServerHelper;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pairing with a PC, and waking it.
 *
 * <p>The PIN's window can be closed and pairing begun again while the PC still holds the first request. So attempts can
 * overlap, and one that is no longer the newest ends without a trace: it closes nothing, says nothing, doesn't have the
 * PCs asked again. All of that belongs to the newest one. A failed pairing is taken back by the newest attempt with that PC,
 * whatever has begun with another one.
 */
public class ConsolePairing {
    interface Host extends HomeUpdates {
        /** The PC is paired now, or was already. */
        void onPaired(ComputerDetails computer);
    }

    /** The number of the newest attempt. For the whole app: home can be made again while an attempt goes on. */
    private static final AtomicInteger newest = new AtomicInteger();
    /** The same for each PC, by its UUID. A PC only has to do with the attempts to pair it. */
    private static final Map<String, Integer> newestForPc = Collections.synchronizedMap(new HashMap<>());
    /** Held while a pairing is taken back, so that no attempt begins in the middle of it. */
    private static final Object takingBack = new Object();
    /** The UUIDs of the PCs that an attempt paired after a newer one had begun. */
    private static final Set<String> pairedByOlder = Collections.synchronizedSet(new HashSet<>());
    /** The PIN of the newest attempt. It may be closed already. Main thread only. */
    @Nullable
    private static Dialog pinOnScreen;

    private final Activity activity;
    private final Host host;

    ConsolePairing(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    private void say(int text, boolean longer) {
        ShortMessage.show(activity, text, longer);
    }

    private static boolean isNewest(int attempt) {
        return attempt == newest.get();
    }

    /** With a PIN made here and entered on the PC, or with the PIN and passphrase of a one-time password. */
    void pair(ComputerDetails computer, @Nullable String otp, @Nullable String passphrase) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            say(R.string.pair_pc_offline, false);
            return;
        }
        ComputerManagerBinder binder = host.binder();
        if (binder == null) {
            say(R.string.error_manager_not_running, true);
            return;
        }

        int attempt = newest.incrementAndGet();
        newestForPc.put(computer.uuid, attempt);
        pairedByOlder.remove(computer.uuid);
        if (pinOnScreen != null) {
            // It is good for nothing now
            pinOnScreen.close();
            pinOnScreen = null;
        }
        say(R.string.pairing, false);
        host.stopUpdates();
        new Thread(() -> {
            // The PC must not be asked anything else meanwhile
            binder.waitForPollingStopped();

            boolean paired = false;
            String message;
            Dialog pinWindow = null;
            try {
                NvHTTP http = connect(computer, binder, attempt);
                synchronized (takingBack) {
                    // An older attempt may just be doing it. The PC must be done with that before it hears of this one.
                }
                if (http.getPairState() == PairState.PAIRED) {
                    message = null;
                    paired = true;
                } else {
                    if (!isNewest(attempt)) {
                        return;
                    }
                    String pin = otp != null ? otp : PairingManager.generatePinString();
                    pinWindow = showPairing(pin, passphrase != null);
                    Dialog shown = pinWindow;
                    activity.runOnUiThread(() -> {
                        if (isNewest(attempt)) {
                            pinOnScreen = shown;
                        } else {
                            shown.close();
                        }
                    });

                    PairingManager pairing = http.getPairingManager();
                    PairState state = pairing.pair(http.getServerInfo(true), pin, passphrase);
                    paired = state == PairState.PAIRED;
                    message = failure(state, computer);
                    if (paired) {
                        synchronized (takingBack) {
                            if (!isNewest(attempt)) {
                                pairedByOlder.add(computer.uuid);
                            }
                        }
                        // Pin this certificate for later HTTPS use
                        ComputerDetails live = binder.getComputer(computer.uuid);
                        if (live != null) {
                            live.serverCert = pairing.getPairedCert();
                        }
                        // Forces a refresh before the pair state is read again
                        binder.invalidateStateForComputer(computer.uuid);
                    }
                }
            } catch (XmlPullParserException | IOException e) {
                message = NetworkErrors.explain(activity, "Pairing", e);
            }

            String toShow = message;
            boolean success = paired;
            Dialog toClose = pinWindow;
            // On the main thread, where attempts begin: this one can't stop being the newest halfway
            activity.runOnUiThread(() -> {
                if (!isNewest(attempt)) {
                    LimeLog.info("An older pairing attempt ended: " + (success ? "paired" : toShow));
                    if (success) {
                        // Not under the lock: the main thread must not wait for a PC
                        pairedByOlder.add(computer.uuid);
                    }
                    return;
                }
                // Here and not before: the window with the PIN may only just have been asked for
                if (toClose != null) {
                    toClose.close();
                    pinOnScreen = null;
                }
                // The older attempt may have done it meanwhile. Then the PC had no use for this one.
                boolean done = success || isPairedByOlder(computer);
                if (done) {
                    host.onPaired(computer);
                } else if (toShow != null) {
                    ShortMessage.show(activity, toShow, true);
                }
                // Only if we're still in the foreground
                host.startUpdates();
            });
        }, "Pairing").start();
    }

    private static boolean isPairedByOlder(ComputerDetails computer) {
        return pairedByOlder.contains(computer.uuid);
    }

    /** A connection for one attempt. */
    NvHTTP connect(ComputerDetails computer, ComputerManagerBinder binder, int attempt) throws IOException {
        return new NvHTTP(ServerHelper.getCurrentAddressFromComputer(computer), computer.httpsPort,
                binder.getUniqueId(), computer.serverCert, PlatformBinding.getCryptoProvider(activity)) {
            /** The PC knows devices, not attempts: it would forget what another attempt has achieved. */
            @Override
            public void unpair() throws IOException {
                synchronized (takingBack) {
                    if (Objects.equals(newestForPc.get(computer.uuid), attempt) && !isPairedByOlder(computer)) {
                        super.unpair();
                    }
                }
            }
        };
    }

    private Dialog showPairing(String pin, boolean oneTimePassword) {
        return oneTimePassword
                ? Dialog.displayDialog(activity, activity.getString(R.string.screens_otp_title),
                        activity.getString(R.string.screens_otp_waiting, pin), false)
                : Dialog.displayPin(activity, activity.getString(R.string.screens_pin_title), pin, activity.getString(R.string.screens_pin_help));
    }

    @Nullable
    private String failure(PairState state, ComputerDetails computer) {
        switch (state) {
            case PIN_WRONG:
                return activity.getString(R.string.pair_incorrect_pin);
            case FAILED:
                return activity.getString(computer.runningGameId != 0 ? R.string.pair_pc_ingame : R.string.pair_fail);
            case ALREADY_IN_PROGRESS:
                return activity.getString(R.string.pair_already_in_progress);
            default:
                return null;
        }
    }

    /** Asks for the PIN and the passphrase that Apollo shows, then pairs with them. */
    void askOneTimePassword(ComputerDetails computer) {
        List<InputWindow.Field> fields = Arrays.asList(
                new InputWindow.Field(activity.getString(R.string.screens_otp_pin), InputType.TYPE_CLASS_NUMBER, 4),
                new InputWindow.Field(activity.getString(R.string.screens_otp_passphrase),
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 200));
        InputWindow.show(activity, activity.getString(R.string.home_pair_otp), fields, activity.getString(R.string.screens_continue),
                new InputWindow.Answer() {
                    @Override
                    public CharSequence problem(List<String> values) {
                        if (values.get(0).length() != 4) {
                            return activity.getString(R.string.screens_otp_pin_short);
                        }
                        return values.get(1).length() < 4 ? activity.getString(R.string.screens_otp_passphrase_short) : null;
                    }

                    @Override
                    public void done(List<String> values) {
                        pair(computer, values.get(0), values.get(1));
                    }
                });
    }

    void wake(ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.ONLINE) {
            say(R.string.wol_pc_online, false);
            return;
        }
        if (computer.macAddress == null) {
            say(R.string.wol_no_mac, false);
            return;
        }
        new Thread(() -> {
            int message;
            try {
                WakeOnLanSender.sendWolPacket(computer);
                message = R.string.wol_waking_msg;
            } catch (IOException e) {
                message = R.string.wol_fail;
            }
            int result = message;
            activity.runOnUiThread(() -> say(result, true));
        }).start();
    }
}
