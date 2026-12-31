package com.limelight.home;

import static com.limelight.home.HomeBench.answer;
import static com.limelight.home.HomeBench.dialog;
import static com.limelight.home.HomeBench.games;
import static com.limelight.home.HomeBench.pc;
import static com.limelight.home.HomeBench.pick;
import static com.limelight.home.HomeBench.settle;
import static com.limelight.home.HomeBench.sheetItems;
import static com.limelight.home.HomeBench.waitFor;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.widget.TextView;

import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Starting a game while it isn't known yet what the PC runs: a game may run there, and must not end without a question. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomeStartTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private static final int RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;
    private static final int UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int OK = KeyEvent.KEYCODE_DPAD_CENTER, MENU = KeyEvent.KEYCODE_MENU;
    private static final int A = 1, B = 2;
    private static final String BUSY = "The PC is still closing the game. Try again in a moment.";

    private HomeBench home;
    private ComputerDetails pc;
    private PendingQuits.Quit quit;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        home = new HomeBench();
        pc = home.save(pc("a", "Living-room PC"));
        pc.rawAppList = games("Desktop", "Star Courier");
        pc.vDisplaySupported = pc.vDisplayDriverReady = true;
    }

    @After
    public void tearDown() {
        // The clock starts again with every test
        ReflectionHelpers.<Map<?, ?>>getStaticField(PendingQuits.class, "quits").clear();
        if (home.controller != null && !home.activity.isDestroyed()) {
            home.controller.pause().stop().destroy();
        }
    }

    private void setting(String key) {
        PreferenceManager.getDefaultSharedPreferences(home.app).edit().putBoolean(key, true).commit();
    }

    private static void pass(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    /** Starts game A and leaves the stream. The PC hasn't answered since: home was last told that nothing ran. */
    private void playAndComeBack() {
        home.open();
        home.press(DOWN);
        home.press(OK);
        assertEquals(A, startedGame());
        assertEquals(0, agreedToQuit);
        comeBack();
        assertEquals("game Desktop", home.focused());
    }

    private void comeBack() {
        home.controller.pause().stop();
        pass(1000);
        home.answerAtOnce = false;
        home.controller.restart().start().resume();
        settle();
    }

    /** The PC answers a poll. */
    private void says(int running) {
        pc.runningGameId = running;
        home.report(pc);
    }

    /** The game that the last started stream may quit, or 0. */
    private int agreedToQuit;

    private int startedGame() {
        Intent stream = home.started();
        agreedToQuit = stream == null ? 0 : stream.getIntExtra(Game.EXTRA_AGREED_TO_QUIT, 0);
        assertNotNull("Nothing was started", stream);
        assertEquals(Game.class.getName(), stream.getComponent().getClassName());
        return stream.getIntExtra(Game.EXTRA_APP_ID, 0);
    }

    private void assertNothing() {
        assertNull("Something was started", home.started());
        assertNull("Something was asked", dialog());
    }

    private String badge(int index) {
        return HomeBench.text(home.cover(index), R.id.op_game_running);
    }

    private static String question() {
        assertNotNull("Nothing was asked", dialog());
        return ((TextView) dialog().findViewById(R.id.op_question_title)).getText().toString();
    }

    @Test
    public void otherGame_waitsForThePc_thenAsks() {
        playAndComeBack();
        home.press(RIGHT);
        home.press(OK);
        assertNothing();
        pass(400);
        assertEquals("Checking…", badge(1));
        assertEquals("Checking…", home.cardText(0));
        assertEquals("game Star Courier", home.focused());

        says(A);
        assertNull(home.started());
        assertEquals("Quit and start", sheetItems().get(0));
        assertNull(badge(1));
        pick("Quit and start");
        assertEquals("Quit Desktop?", question());
        answer(true);
        assertEquals(B, startedGame());
        assertEquals(A, agreedToQuit);
    }

    @Test
    public void otherGame_startsWhenThePcSaysThatNothingRuns() {
        playAndComeBack();
        home.press(RIGHT);
        home.press(OK);
        assertNothing();
        says(0);
        assertEquals(B, startedGame());
        assertNothing();
        says(0);
        assertNothing();
    }

    @Test
    public void shortWait_showsNothing() {
        playAndComeBack();
        home.press(OK);
        pass(100);
        assertNull(badge(0));
        assertEquals("Online", home.cardText(0));
    }

    @Test
    public void whatWasKnownBefore_isNoAnswer() {
        playAndComeBack();
        home.press(RIGHT);
        home.press(OK);
        // From the list of games, or when the network changes
        home.listener.notifyComputerUpdated(pc);
        settle();
        assertNothing();
        says(A);
        assertEquals("Quit and start", sheetItems().get(0));
    }

    @Test
    public void beforeTheFirstPollOfAll_itWaitsToo() {
        home.answerAtOnce = false;
        home.open();
        home.press(DOWN);
        home.press(OK);
        assertNothing();
        says(B);
        assertEquals("Quit and start", sheetItems().get(0));
    }

    @Test
    public void noAnswer_dropsThePress_andSaysSo() {
        playAndComeBack();
        home.press(RIGHT);
        home.press(OK);
        pass(4000);
        assertNull(ShadowToast.getLatestToast());
        pass(1500);
        assertEquals("The PC is off or can’t be reached.", ShadowToast.getTextOfLatestToast());
        assertNull(badge(1));
        says(0);
        assertNothing();
    }

    @Test
    public void pcGoesOff_dropsThePress_andSaysSo() {
        playAndComeBack();
        home.press(OK);
        pc.state = ComputerDetails.State.OFFLINE;
        home.report(pc);
        assertEquals("The PC is off or can’t be reached.", ShadowToast.getTextOfLatestToast());
        pc.state = ComputerDetails.State.ONLINE;
        says(0);
        assertNothing();
    }

    @Test
    public void back_dropsThePress_andStaysHome() {
        playAndComeBack();
        home.press(OK);
        home.activity.getOnBackPressedDispatcher().onBackPressed();
        settle();
        assertFalse(home.activity.isFinishing());
        says(0);
        assertNothing();
        assertNull(ShadowToast.getLatestToast());
        // The next one is Back again
        home.activity.getOnBackPressedDispatcher().onBackPressed();
        assertTrue(home.activity.isFinishing());
    }

    @Test
    public void anotherPress_takesItsPlace() {
        playAndComeBack();
        home.press(OK);
        home.press(RIGHT);
        home.press(OK);
        says(0);
        assertEquals(B, startedGame());
        assertNothing();
    }

    @Test
    public void otherPc_dropsThePress() {
        ComputerDetails other = home.save(pc("b", "Studio PC"));
        playAndComeBack();
        home.press(OK);
        home.press(UP);
        home.press(RIGHT);
        home.press(OK);
        assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
        says(0);
        home.report(other);
        assertNothing();
    }

    @Test
    public void leaving_dropsThePress() {
        playAndComeBack();
        home.press(OK);
        home.controller.pause();
        pass(10_000);
        assertNull(ShadowToast.getLatestToast());
        home.controller.resume();
        settle();
        says(0);
        assertNothing();
    }

    @Test
    public void fromTheMenuOfAGame_waitsToo() {
        playAndComeBack();
        home.press(RIGHT);
        home.press(MENU);
        pick("Start on a virtual display");
        assertNothing();
        says(A);
        assertEquals("Quit Desktop?", question());
        answer(true);
        assertEquals(B, startedGame());
    }

    @Test
    public void gameThatStartsWhileTheMenuIsOpen_isAskedAbout() {
        home.open();
        home.press(DOWN);
        home.press(RIGHT);
        home.press(MENU);
        says(A);
        pick("Start on a virtual display");
        assertNull(home.started());
        assertEquals("Quit Desktop?", question());
        // And another one while the question is
        pc.rawAppList = games("Desktop", "Star Courier", "Moss Kingdom");
        says(3);
        answer(true);
        assertNull(home.started());
        assertEquals("Quit Moss Kingdom?", question());
    }

    @Test
    public void quickResume_waitsToo() {
        setting("checkbox_resume_without_confirm");
        pc.runningGameId = A;
        home.open();
        comeBack();
        assertEquals("game Desktop", home.focused());
        home.press(OK);
        assertNothing();
        // The other one runs by now
        says(B);
        assertNull(home.started());
        assertEquals("Quit and start", sheetItems().get(0));
        dialog().dismiss();

        says(A);
        home.press(OK);
        assertEquals("At once, now that it is known", A, startedGame());
    }

    @Test
    public void resumeFromTheMenuOfAPc_waitsToo() {
        pc.runningGameId = A;
        home.open();
        comeBack();
        home.press(UP);
        home.press(MENU);
        pick("Resume");
        assertNothing();
        says(B);
        assertNull(home.started());
        assertEquals("Quit Star Courier?", question());
        answer(true);
        assertEquals(A, startedGame());
    }

    /** Games of two PCs can have the same ID. */
    @Test
    public void waitForAPcThatIsNotSelected_isShownOnItsCardOnly() {
        ComputerDetails other = home.save(pc("b", "Studio PC"));
        other.runningGameId = A;
        playAndComeBack();
        home.press(UP);
        home.press(RIGHT);
        home.press(MENU);
        pick("Resume");
        pass(400);
        assertEquals("Checking…", home.cardText(1));
        assertEquals("Online", home.cardText(0));
        assertNull(badge(0));
    }

    @Test
    public void serviceComesBack_itIsNotKnownAnyMore() {
        home.open();
        home.press(DOWN);
        ServiceConnection connection = Shadows.shadowOf(home.app).getBoundServiceConnections().get(0);
        ComponentName service = new ComponentName(home.app, ComputerManagerService.class);
        connection.onServiceDisconnected(service);
        pass(1000);
        home.answerAtOnce = false;
        connection.onServiceConnected(service, home.binder);
        waitFor(() -> home.pollingStarts == 2);
        settle();
        home.press(OK);
        assertNothing();
        says(B);
        assertEquals("Quit and start", sheetItems().get(0));
    }

    // Quit from the stream's menu: the PC ends the game a second or more after home is back

    @Test
    public void quitFromTheStream_nothingStartsByItself() {
        setting("checkbox_resume_without_confirm");
        playAndComeBack();
        quit = PendingQuits.begin("a");
        says(A);
        assertNothing();
        quit.end();
        says(0);
        assertNothing();
    }

    @Test
    public void quitFromTheStream_okOnTheSameGame_startsItAgainOnceItHasEnded() {
        setting("checkbox_resume_without_confirm");
        playAndComeBack();
        quit = PendingQuits.begin("a");
        home.press(OK);
        says(A);
        assertNothing();
        long sentBefore = SystemClock.elapsedRealtime();
        pass(100);
        quit.end();
        pc.polledAtMs = sentBefore;
        home.listener.notifyComputerUpdated(pc);
        settle();
        assertNothing();
        says(0);
        assertEquals(A, startedGame());
    }

    @Test
    public void quitFromTheStream_okOnAnotherGame_startsItWithoutAQuestion() {
        playAndComeBack();
        quit = PendingQuits.begin("a");
        says(A);
        home.press(RIGHT);
        home.press(OK);
        assertNothing();
        quit.end();
        says(0);
        assertEquals(B, startedGame());
    }

    /** The real call, to a PC that answers over TLS. */
    @Test
    public void quitThatTakes20Seconds_countsUntilThePcHasDoneIt() throws Exception {
        setting("checkbox_resume_without_confirm");
        try (QuittingPc server = new QuittingPc(A)) {
            server.describe(pc);
            home.open();
            home.press(MENU);
            pick("Quit game");
            answer(true);
            waitFor(server::isAsked);
            for (int i = 0; i < 20; i++) {
                pass(1000);
                says(A);
            }
            ShadowToast.reset();
            home.press(OK);
            says(A);
            assertNothing();
            pass(5500);
            assertEquals(BUSY, ShadowToast.getTextOfLatestToast());

            home.press(OK);
            pass(1000);
            long sentBefore = SystemClock.elapsedRealtime();
            pass(100);
            server.finishQuitting();
            waitFor(() -> !PendingQuits.isPending("a"));
            // This answer is from before the end
            pc.polledAtMs = sentBefore;
            home.listener.notifyComputerUpdated(pc);
            settle();
            assertNothing();
            waitFor(() -> "Desktop is closed".equals(ShadowToast.getTextOfLatestToast()));
            says(0);
            assertEquals("Started afresh", A, startedGame());
        }
    }

    @Test
    public void updatesStop_dropsThePress_silently() {
        playAndComeBack();
        home.press(OK);
        home.activity.stopUpdates();
        settle();
        home.activity.startUpdates();
        settle();
        says(0);
        assertNothing();
        pass(6000);
        assertNull(ShadowToast.getLatestToast());
    }

    @Test
    public void quitStillGoingOnAfterTheWait_saysSo_andNotThatThePcIsOff() {
        playAndComeBack();
        quit = PendingQuits.begin("a");
        home.press(RIGHT);
        home.press(OK);
        pass(2000);
        says(A);
        pass(3500);
        assertEquals(BUSY, ShadowToast.getTextOfLatestToast());
        quit.end();
        says(0);
        assertNothing();
    }

    @Test
    @Config(qualifiers = "it-w960dp-h540dp-television-xhdpi")
    public void quitStillGoingOn_inItalian() {
        playAndComeBack();
        quit = PendingQuits.begin("a");
        home.press(OK);
        pass(2000);
        says(A);
        pass(3500);
        assertEquals("Il PC sta ancora chiudendo il gioco. Riprova tra un attimo.", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void quitGoingOn_andThePcDoesNotAnswer_saysThatItIsClosingTheGame() {
        playAndComeBack();
        quit = PendingQuits.begin("a");
        says(A);
        pass(500);
        home.press(OK);
        pass(5500);
        assertEquals(BUSY, ShadowToast.getTextOfLatestToast());

        ShadowToast.reset();
        home.press(OK);
        pc.state = ComputerDetails.State.OFFLINE;
        home.report(pc);
        assertEquals(BUSY, ShadowToast.getTextOfLatestToast());
    }

    // Quit from the menus of home

    /** Home was last told that A runs. */
    private void comeBackWhileAWasKnownToRun() {
        pc.runningGameId = A;
        home.open();
        comeBack();
        assertEquals("game Desktop", home.focused());
    }

    @Test
    public void quitFromTheMenuOfAGame_asksAboutTheGameThatRuns() {
        comeBackWhileAWasKnownToRun();
        home.press(MENU);
        pick("Quit game");
        assertNothing();
        says(B);
        assertEquals("Quit Star Courier?", question());
        // And another one while the question is
        says(A);
        answer(true);
        assertEquals("Quit Desktop?", question());
        assertNull(ShadowToast.getLatestToast());
        answer(true);
        assertNull(dialog());
        waitFor(() -> ShadowToast.shownToastCount() > 0);
    }

    @Test
    public void quitFromTheMenuOfAPc_asksAboutTheGameThatRuns() {
        comeBackWhileAWasKnownToRun();
        home.press(UP);
        home.press(MENU);
        pick("Quit game");
        assertNothing();
        says(B);
        assertEquals("Quit Star Courier?", question());
    }

    @Test
    public void quitWhenNothingRunsAnyMore_saysSo() {
        comeBackWhileAWasKnownToRun();
        home.press(MENU);
        pick("Quit game");
        says(0);
        assertNothing();
        assertEquals("No game is running any more.", ShadowToast.getTextOfLatestToast());
        assertNull(badge(0));

        home.press(UP);
        says(A);
        home.press(MENU);
        pick("Quit game");
        ShadowToast.reset();
        says(0);
        assertNothing();
        assertEquals("No game is running any more.", ShadowToast.getTextOfLatestToast());
    }

    private void whileThePcIsQuitting_quickResumeWaits(boolean fromPcMenu) throws Exception {
        setting("checkbox_resume_without_confirm");
        // Takes the request and doesn't answer
        try (ServerSocket silent = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            pc.httpsPort = silent.getLocalPort();
            pc.runningGameId = A;
            home.open();
            if (fromPcMenu) {
                home.press(UP);
            }
            home.press(MENU);
            pick("Quit game");
            if (fromPcMenu) {
                says(A);
            }
            answer(true);
            if (fromPcMenu) {
                home.press(DOWN);
            }
            says(A);
            assertEquals("game Desktop", home.focused());
            home.press(OK);
            says(A);
            assertNothing();
        }
        // It failed, so the game still runs
        waitFor(() -> !PendingQuits.mayPrecedeEnd("a", SystemClock.elapsedRealtime()));
        assertNothing();
        says(A);
        assertEquals(A, startedGame());
    }

    @Test
    public void quitFromTheMenuOfAGame_quickResumeWaitsForItsEnd() throws Exception {
        whileThePcIsQuitting_quickResumeWaits(false);
    }

    @Test
    public void quitFromTheMenuOfAPc_quickResumeWaitsForItsEnd() throws Exception {
        whileThePcIsQuitting_quickResumeWaits(true);
    }
}
