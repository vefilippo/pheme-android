package com.limelight.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.binding.PlatformBinding;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.nvstream.http.LimelightCryptoProvider;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;

import java.io.IOException;
import java.net.SocketException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class ConsolePairingTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final ComputerManagerBinder binder = mock(ComputerManagerBinder.class);
    private final NvHTTP http = mock(NvHTTP.class);
    private final PairingManager manager = mock(PairingManager.class);
    private final X509Certificate certificate = mock(X509Certificate.class);
    private final ComputerDetails reported = HomeBench.pc("a", "Living-room PC"), live = HomeBench.pc("a", "Living-room PC");
    private ActivityController<Activity> controller;
    private Activity activity;
    private ConsolePairing pairing;
    /** Requests go to the address of the PC. */
    private boolean realPc;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() throws Exception {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        when(binder.getComputer("a")).thenReturn(live);
        doAnswer(call -> events.add("wait")).when(binder).waitForPollingStopped();
        doAnswer(call -> events.add("invalidate " + call.getArgument(0) + (live.serverCert == certificate ? " pinned" : "")))
                .when(binder).invalidateStateForComputer(anyString());
        when(http.getPairState()).thenReturn(PairState.NOT_PAIRED);
        when(http.getServerInfo(anyBoolean())).thenReturn("info");
        when(http.getPairingManager()).thenReturn(manager);
        when(manager.getPairedCert()).thenReturn(certificate);
        when(manager.pair(any(), any(), any())).thenReturn(PairState.PAIRED);
        pairing = new ConsolePairing(activity, new ConsolePairing.Host() {
            @Override
            public void onPaired(ComputerDetails computer) {
                events.add("paired " + computer.uuid);
            }

            @Override
            public ComputerManagerBinder binder() {
                return binder;
            }

            @Override
            public void startUpdates() {
                events.add("start");
            }

            @Override
            public void stopUpdates() {
                events.add("stop");
            }
        }) {
            @Override
            NvHTTP connect(ComputerDetails computer, ComputerManagerBinder binder, int attempt) throws IOException {
                return realPc ? super.connect(computer, binder, attempt) : http;
            }
        };
    }

    @Test
    public void newPairing_pinsTheCertificate_readsTheStateAgain_andUpdatesGoOn() throws Exception {
        when(manager.pair("info", "1234", "secret")).thenAnswer(call -> {
            events.add("pair");
            return PairState.PAIRED;
        });
        pairing.pair(reported, "1234", "secret");
        HomeBench.waitFor(() -> events.contains("start"));
        assertEquals(Arrays.asList("stop", "wait", "pair", "invalidate a pinned", "paired a", "start"), events);
        assertSame(certificate, live.serverCert);
        assertFalse("The dialog with the PIN is still there", ShadowDialog.getLatestDialog().isShowing());
    }

    @Test
    public void wrongPin_pinsNothing_andUpdatesGoOn() throws Exception {
        when(manager.pair(eq("info"), anyString(), isNull())).thenReturn(PairState.PIN_WRONG);
        pairing.pair(reported, null, null);
        HomeBench.waitFor(() -> events.contains("start"));
        assertEquals(Arrays.asList("stop", "wait", "start"), events);
        assertEquals(null, live.serverCert);
        assertEquals(activity.getString(R.string.pair_incorrect_pin), ShadowToast.getTextOfLatestToast());
    }

    private static void fields(View view, List<EditText> found) {
        if (view instanceof EditText) {
            found.add((EditText) view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                fields(((ViewGroup) view).getChildAt(i), found);
            }
        }
    }

    @Test
    public void oneTimePassword_checksTheLengths_thenPairs() throws Exception {
        pairing.askOneTimePassword(reported);
        Dialog dialog = ShadowDialog.getLatestDialog();
        List<EditText> fields = new ArrayList<>();
        fields(dialog.getWindow().getDecorView(), fields);
        EditText pin = fields.get(0), passphrase = fields.get(1);
        View go = dialog.findViewById(R.id.op_input_done);
        TextView error = dialog.findViewById(R.id.op_input_error);

        pin.setText("123");
        passphrase.setText("secret");
        go.performClick();
        assertEquals(activity.getString(R.string.screens_otp_pin_short), error.getText().toString());
        assertTrue(dialog.isShowing());

        pin.setText("12345");
        assertEquals("1234", pin.getText().toString());
        passphrase.setText("abc");
        go.performClick();
        assertEquals(activity.getString(R.string.screens_otp_passphrase_short), error.getText().toString());
        assertTrue(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);

        passphrase.setText("abcd");
        go.performClick();
        assertFalse(dialog.isShowing());
        HomeBench.waitFor(() -> events.contains("start"));
        org.mockito.Mockito.verify(manager).pair("info", "1234", "abcd");
    }

    /** One that is still waiting for the PC, with its PIN on screen. */
    private final class Attempt {
        final CountDownLatch end = new CountDownLatch(1);
        final AtomicBoolean waiting = new AtomicBoolean();
        final Dialog pin;
        volatile Callable<PairState> result;

        Attempt() {
            this(reported);
        }

        Attempt(ComputerDetails pc) {
            attempts.add(this);
            pairing.pair(pc, null, null);
            HomeBench.waitFor(waiting::get);
            HomeBench.settle();
            pin = ShadowDialog.getLatestDialog();
            assertTrue(pin.isShowing());
        }

        void end(Callable<PairState> result) {
            this.result = result;
            end.countDown();
            HomeBench.waitFor(() -> !worker.isAlive());
            HomeBench.settle();
        }

        volatile Thread worker;
    }

    private final List<Attempt> attempts = new ArrayList<>();

    private void holdAttempts() throws Exception {
        AtomicInteger next = new AtomicInteger();
        doAnswer(call -> {
            Attempt attempt = attempts.get(next.getAndIncrement());
            attempt.worker = Thread.currentThread();
            attempt.waiting.set(true);
            attempt.end.await();
            return attempt.result.call();
        }).when(manager).pair(any(), any(), any());
    }

    private void dismiss(Dialog dialog) {
        dialog.findViewById(R.id.op_message_ok).performClick();
        assertFalse(dialog.isShowing());
    }

    /** In every way an attempt can fail, it leaves the newer one alone. */
    @Test
    public void oldAttempt_thatFailsLate_changesNothing() throws Exception {
        List<Callable<PairState>> ways = Arrays.asList(() -> PairState.FAILED, () -> PairState.PIN_WRONG, () -> PairState.ALREADY_IN_PROGRESS,
                () -> {
                    throw new SocketException("Software caused connection abort");
                }, () -> {
                    throw new HostHttpResponseException(503, "busy");
                });
        for (Callable<PairState> way : ways) {
            attempts.clear();
            events.clear();
            holdAttempts();
            Attempt first = new Attempt();
            dismiss(first.pin);
            Attempt second = new Attempt();
            assertNotSame(first.pin, second.pin);
            ShadowToast.reset();

            first.end(way);
            assertTrue("The second PIN is gone", second.pin.isShowing());
            assertNull("The first attempt's failure was shown", ShadowToast.getLatestToast());
            assertEquals(Arrays.asList("stop", "wait", "stop", "wait"), events);

            second.end(() -> PairState.PAIRED);
            assertFalse(second.pin.isShowing());
            assertEquals(Arrays.asList("stop", "wait", "stop", "wait", "invalidate a pinned", "paired a", "start"), events);
            live.serverCert = null;
        }
    }

    /** Paired is paired: the user hears of it once, when the PC has turned the needless second request down. */
    @Test
    public void oldAttempt_thatSucceedsLate_countsWhenTheNewestFails() throws Exception {
        holdAttempts();
        Attempt first = new Attempt();
        dismiss(first.pin);
        Attempt second = new Attempt();
        ShadowToast.reset();
        first.end(() -> PairState.PAIRED);
        assertSame(certificate, live.serverCert);
        assertTrue(second.pin.isShowing());
        assertEquals(Arrays.asList("stop", "wait", "stop", "wait", "invalidate a pinned"), events);

        second.end(() -> PairState.FAILED);
        assertFalse(second.pin.isShowing());
        assertNull(ShadowToast.getLatestToast());
        assertEquals(Arrays.asList("paired a", "start"), events.subList(5, events.size()));
    }

    @Test
    public void oldAttempt_withAnotherPc_doesntCountForThisOne() throws Exception {
        holdAttempts();
        Attempt first = new Attempt();
        dismiss(first.pin);
        Attempt second = new Attempt(HomeBench.pc("b", "Study PC"));
        first.end(() -> PairState.PAIRED);
        second.end(() -> PairState.FAILED);
        assertFalse(events.contains("paired b"));
        assertEquals(activity.getString(R.string.pair_fail), ShadowToast.getTextOfLatestToast());
    }

    /** The first PIN is no longer good. Two would be on screen. */
    @Test
    public void newAttempt_closesThePinOfTheOldOne() throws Exception {
        holdAttempts();
        Attempt first = new Attempt();
        Attempt second = new Attempt();
        assertFalse(first.pin.isShowing());
        assertTrue(second.pin.isShowing());
        first.end(() -> PairState.FAILED);
        second.end(() -> PairState.FAILED);
    }

    @Test
    public void brokenConnection_isToldInPlainWords() throws Exception {
        for (Exception e : new Exception[]{new SocketException("Software caused connection abort"), new IOException("unexpected end of stream on http://10.0.0.2")}) {
            events.clear();
            doThrow(e).when(manager).pair(any(), any(), any());
            pairing.pair(reported, null, null);
            HomeBench.waitFor(() -> events.contains("start"));
            assertEquals(activity.getString(R.string.screens_error_broken_off), ShadowToast.getTextOfLatestToast());
        }
    }

    /** The screen went away while the PC was thinking. */
    @Test
    public void attempt_thatEndsAfterItsScreen() throws Exception {
        holdAttempts();
        Attempt only = new Attempt();
        controller.pause().stop().destroy();
        assertFalse(only.pin.isShowing());
        only.end(() -> PairState.PIN_WRONG);
        assertFalse(only.pin.isShowing());
    }

    // What the PC is told

    /** A PC that refuses each request to pair, when the test says so. The number of its "unpair" requests counts. */
    private MockWebServer refusingPc(List<CountDownLatch> answers, AtomicInteger asked, AtomicInteger unpaired, boolean wrongPin) throws Exception {
        LimelightCryptoProvider crypto = PlatformBinding.getCryptoProvider(activity);
        StringBuilder hex = new StringBuilder();
        for (byte b : crypto.getPemEncodedClientCertificate()) {
            hex.append(String.format("%02X", b));
        }
        MockWebServer server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                String path = request.getPath(), body = "";
                if (path.startsWith("/unpair")) {
                    unpaired.incrementAndGet();
                } else if (path.contains("getservercert")) {
                    answers.get(asked.getAndIncrement()).await();
                    // Without the certificate it means: busy with another device
                    body = "<paired>1</paired>" + (wrongPin ? "<plaincert>" + hex + "</plaincert>" : "");
                } else if (path.contains("clientchallenge")) {
                    body = "<paired>0</paired>";
                } else {
                    body = "<appversion>7.1.431.0</appversion><PairStatus>0</PairStatus>";
                }
                return new MockResponse().setBody("<root status_code=\"200\">" + body + "</root>");
            }
        });
        server.start();
        return server;
    }

    @Test
    public void onlyTheNewestAttempt_takesThePairingBack() throws Exception {
        realPc = true;
        when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        for (boolean wrongPin : new boolean[]{false, true}) {
            events.clear();
            List<CountDownLatch> answers = Arrays.asList(new CountDownLatch(1), new CountDownLatch(1));
            AtomicInteger asked = new AtomicInteger(), unpaired = new AtomicInteger();
            try (MockWebServer server = refusingPc(answers, asked, unpaired, wrongPin)) {
                reported.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
                int before = pairingThreads();
                pairing.pair(reported, null, null);
                HomeBench.waitFor(() -> asked.get() == 1);
                pairing.pair(reported, null, null);
                HomeBench.waitFor(() -> asked.get() == 2);

                answers.get(0).countDown();
                HomeBench.waitFor(() -> pairingThreads() == before + 1);
                assertEquals("The old attempt has undone the new one", 0, unpaired.get());
                answers.get(1).countDown();
                HomeBench.waitFor(() -> events.contains("start"));
                assertEquals("As before, a failed attempt is taken back", 1, unpaired.get());
            }
        }
    }

    /** Each PC forgets its own failed pairing, whatever the user does with another PC meanwhile. */
    @Test
    public void attemptWithAnotherPc_doesntKeepThisPcFromForgetting() throws Exception {
        realPc = true;
        when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        ComputerDetails other = HomeBench.pc("b", "Study PC");
        List<CountDownLatch> answers = Arrays.asList(new CountDownLatch(1)), otherAnswers = Arrays.asList(new CountDownLatch(1));
        AtomicInteger asked = new AtomicInteger(), unpaired = new AtomicInteger(), otherAsked = new AtomicInteger(), otherUnpaired = new AtomicInteger();
        try (MockWebServer server = refusingPc(answers, asked, unpaired, true); MockWebServer otherServer = refusingPc(otherAnswers, otherAsked, otherUnpaired, true)) {
            reported.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
            other.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", otherServer.getPort());
            int before = pairingThreads();
            pairing.pair(reported, null, null);
            HomeBench.waitFor(() -> asked.get() == 1);
            pairing.pair(other, null, null);
            HomeBench.waitFor(() -> otherAsked.get() == 1);
            HomeBench.settle();
            Dialog pin = ShadowDialog.getLatestDialog();
            ShadowToast.reset();

            answers.get(0).countDown();
            HomeBench.waitFor(() -> pairingThreads() == before + 1);
            HomeBench.settle();
            assertEquals("This PC keeps half a pairing", 1, unpaired.get());
            // For all the rest there is only one newest attempt
            assertTrue(pin.isShowing());
            assertNull(ShadowToast.getLatestToast());
            assertFalse(events.contains("start"));
            assertEquals(0, otherUnpaired.get());

            otherAnswers.get(0).countDown();
            HomeBench.waitFor(() -> events.contains("start"));
            assertEquals(1, unpaired.get());
            assertEquals(1, otherUnpaired.get());
        }
    }

    /** An older attempt paired this PC. Pairing another one must not make that forgotten. */
    @Test
    public void attemptWithAnotherPc_doesntUndoWhatAnOlderOneAchieved() throws Exception {
        when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        holdAttempts();
        Attempt first = new Attempt();
        List<CountDownLatch> answers = Arrays.asList(new CountDownLatch(1));
        AtomicInteger asked = new AtomicInteger(), unpaired = new AtomicInteger();
        try (MockWebServer server = refusingPc(answers, asked, unpaired, true)) {
            reported.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
            realPc = true;
            pairing.pair(reported, null, null);
            HomeBench.waitFor(() -> asked.get() == 1);
            realPc = false;
            first.end(() -> PairState.PAIRED);
            Attempt other = new Attempt(HomeBench.pc("b", "Study PC"));
            int before = pairingThreads();
            answers.get(0).countDown();
            HomeBench.waitFor(() -> pairingThreads() == before - 1);
            assertEquals("The PC was told to forget a good pairing", 0, unpaired.get());
            other.end(() -> PairState.PAIRED);
        }
    }

    private static int pairingThreads() {
        return (int) Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getName().equals("Pairing")).count();
    }
}
