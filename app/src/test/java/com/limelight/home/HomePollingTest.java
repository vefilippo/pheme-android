package com.limelight.home;

import static com.limelight.home.HomeBench.games;
import static com.limelight.home.HomeBench.pc;
import static com.limelight.home.HomeBench.settle;
import static com.limelight.home.HomeBench.waitFor;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** The home screen with a service that polls by the real one's rules. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomePollingTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private HomeBench home;
    private PollingRules service;
    private MockWebServer server;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() throws Exception {
        home = new HomeBench();
        // A PC that says it is paired
        server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse().setBody("<root status_code=\"200\"><PairStatus>1</PairStatus></root>");
            }
        });
        server.start();
    }

    @After
    public void tearDown() throws Exception {
        if (home.controller != null && !home.activity.isDestroyed()) {
            home.controller.pause().stop().destroy();
        }
        if (service != null) {
            service.end();
        }
        server.shutdown();
    }

    private ComputerDetails unpaired(String uuid, String name) {
        ComputerDetails pc = home.save(pc(uuid, name));
        pc.pairState = PairState.NOT_PAIRED;
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        return pc;
    }

    private Intent link() {
        return new Intent(home.app, PcView.class).putExtra("hostname", "127.0.0.1").putExtra("port", server.getPort())
                .putExtra("pin", "1234").putExtra("passphrase", "secret");
    }

    @Test
    public void linkForAPcThatWasJustSeen_pairs_andThePcIsPolledAfterwards() {
        ComputerDetails pc = unpaired("a", "Living-room PC");
        home.save(pc("b", "Studio PC"));
        service = new PollingRules(home);
        // The very first reports, from inside startPolling(), say that it is online
        home.open(link());
        waitFor(() -> home.pollingStarts == 2);
        pc.pairState = PairState.PAIRED;
        pc.rawAppList = games("Desktop");
        int before = service.polls("a"), beforeOther = service.polls("b");
        waitFor(() -> service.polls("a") > before + 2 && service.polls("b") > beforeOther + 2);
        waitFor(() -> home.gameCount() == 1);
        assertEquals("Online", home.cardText(0));
        verify(home.binder, times(1)).waitForPollingStopped();
    }

    /** The task keeps the intent it began with, and the list of recent apps opens it again. */
    @Test
    public void linkFromTheRecentApps_isIgnored() {
        ComputerDetails pc = unpaired("a", "Living-room PC");
        service = new PollingRules(home);
        home.open(link().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY));
        seenNow(pc);
        verify(home.binder, never()).waitForPollingStopped();
        assertNoLink(home.activity.getIntent());
    }

    @Test
    public void linkOnceTaken_isNoLongerInTheIntent() {
        linkThatWaits();
        assertNoLink(home.activity.getIntent());
        home.controller.pause().newIntent(link()).resume();
        assertNoLink(home.activity.getIntent());
    }

    private static void assertNoLink(Intent intent) {
        for (String extra : new String[]{"hostname", "port", "pin", "passphrase"}) {
            assertFalse(extra, intent.hasExtra(extra));
        }
    }

    @Test
    public void linkOpenedWhileHomeIsThere_pairs_andThePcIsPolledAfterwards() {
        unpaired("a", "Living-room PC");
        service = new PollingRules(home);
        home.open();
        home.controller.pause().newIntent(link()).resume();
        waitFor(() -> home.pollingStarts == 3);
        int before = service.polls("a");
        waitFor(() -> service.polls("a") > before + 2);
        verify(home.binder, times(1)).waitForPollingStopped();
    }

    @Test
    public void shortcut_asksForTheGamesOnce_andLeavingEndsIt() {
        home.save(pc("a", "Living-room PC"));
        home.save(pc("b", "Studio PC"));
        service = new PollingRules(home);
        home.open(new Intent(home.app, PcView.class).putExtra("UUID", "b").putExtra("Name", "Studio PC"));
        assertEquals(1, service.listPolls());
        home.controller.pause();
        assertEquals(0, service.listPolls());
        home.controller.resume();
        settle();
        assertEquals(1, service.listPolls());
    }

    @Test
    public void activityMadeAgain_asksForTheGamesOnce() {
        home.save(pc("a", "Living-room PC"));
        service = new PollingRules(home);
        home.open();
        recreate();
        assertEquals(1, service.listPolls());
        home.controller.pause();
        assertEquals(0, service.listPolls());
    }

    /** Without a chance to do anything between, as when the system does it. */
    private void recreate() {
        Bundle state = new Bundle();
        home.controller.pause().stop().saveInstanceState(state).destroy();
        settle();
        Intent intent = home.activity.getIntent();
        home.listener = null;
        home.controller = Robolectric.buildActivity(PcView.class, intent).setup(state);
        home.activity = home.controller.get();
        waitFor(() -> home.listener != null);
        settle();
    }

    @Test
    public void linkWhosePcIsNotSeenYet_isStillUsedAfterRecreation_butOnlyOnce() {
        ComputerDetails pc = unpaired("a", "Living-room PC");
        pc.activeAddress = null;
        service = new PollingRules(home);
        home.open(link());
        assertEquals(1, home.pollingStarts);
        recreate();
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        waitFor(() -> home.pollingStarts == 3);
        verify(home.binder, times(1)).waitForPollingStopped();

        recreate();
        settle();
        verify(home.binder, times(1)).waitForPollingStopped();
        // Only the saved state has it, never a file
        assertFalse(home.app.getSharedPreferences("Home", 0).getAll().toString().contains("secret"));
    }

    /** A link that arrives with the way back to a home that has to be made again, because of its language. */
    @Test
    public void linkWhileTheLanguageChanged_isUsedOnce_byTheNewHome() {
        ComputerDetails pc = unpaired("a", "Living-room PC");
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        service = new PollingRules(home);
        home.open();
        PcView before = home.activity;
        java.util.List<Boolean> oldOneWasThere = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(call -> oldOneWasThere.add(!before.isDestroyed())).when(home.binder).waitForPollingStopped();
        home.controller.pause().stop();
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(home.app).edit().putString("list_languages", "it").commit();
        home.controller.restart().start().newIntent(link()).resume();
        waitFor(() -> !oldOneWasThere.isEmpty());
        settle();
        home.activity = home.controller.get();
        recreate();
        settle();
        assertEquals(java.util.Collections.singletonList(false), oldOneWasThere);
    }

    private ComputerDetails linkThatWaits() {
        ComputerDetails pc = unpaired("a", "Living-room PC");
        pc.activeAddress = null;
        service = new PollingRules(home);
        home.open(link());
        return pc;
    }

    private void seenNow(ComputerDetails pc) {
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        int before = service.polls("a");
        waitFor(() -> service.polls("a") > before + 2);
        settle();
    }

    @Test
    public void linkWaitsForFiveMinutes_notLonger() {
        ComputerDetails pc = linkThatWaits();
        ShadowLooper.idleMainLooper(5, TimeUnit.MINUTES);
        seenNow(pc);
        verify(home.binder, never()).waitForPollingStopped();
        Bundle state = new Bundle();
        home.controller.pause().stop().saveInstanceState(state);
        assertFalse(describe(state).contains("secret"));
    }

    @Test
    public void linkStillWorksShortlyBeforeThat() {
        ComputerDetails pc = linkThatWaits();
        ShadowLooper.idleMainLooper(290, TimeUnit.SECONDS);
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        waitFor(() -> home.pollingStarts == 2);
        verify(home.binder, times(1)).waitForPollingStopped();
    }

    /** The time goes on while the app isn't there. */
    @Test
    public void linkInTheSavedState_getsOldToo() {
        ComputerDetails pc = linkThatWaits();
        ShadowLooper.idleMainLooper(3, TimeUnit.MINUTES);
        recreate();
        ShadowLooper.idleMainLooper(3, TimeUnit.MINUTES);
        recreate();
        seenNow(pc);
        verify(home.binder, never()).waitForPollingStopped();
    }

    private static String describe(Bundle state) {
        StringBuilder text = new StringBuilder();
        for (String key : state.keySet()) {
            Object value = state.get(key);
            text.append(key).append('=').append(value instanceof Bundle ? describe((Bundle) value) : value).append(' ');
        }
        return text.toString();
    }

    @Test
    public void madeAgainBeforeTheScreenCameUp_theIntentIsStillRead() {
        home.save(pc("a", "Living-room PC"));
        home.save(pc("b", "Studio PC"));
        service = new PollingRules(home);
        // The first start of all: the GL renderer is asked for first
        SharedPreferences renderer = home.app.getSharedPreferences("GlPreferences", 0);
        renderer.edit().clear().commit();
        Intent shortcut = new Intent(home.app, PcView.class).putExtra("UUID", "b").putExtra("Name", "Studio PC");
        home.controller = Robolectric.buildActivity(PcView.class, shortcut).setup();
        home.activity = home.controller.get();
        assertNull(home.activity.findViewById(R.id.op_home_page));
        renderer.edit().putString("Renderer", "TestRenderer").putString("Fingerprint", Build.FINGERPRINT).commit();
        recreate();
        assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
    }
}
