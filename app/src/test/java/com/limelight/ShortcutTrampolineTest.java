package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.home.PendingQuits;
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
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A launcher shortcut to a PC. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class ShortcutTrampolineTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private static final String UUID = "11111111-2222-3333-4444-555555555555";

    private final Application app = ApplicationProvider.getApplicationContext();
    private final ComputerDetails pc = new ComputerDetails();
    private volatile ComputerManagerListener listener;
    /** The first report has been made. That is on a thread of the app's own. */
    private volatile boolean reported;
    private ShortcutTrampoline trampoline;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        pc.uuid = UUID;
        pc.name = "Living-room PC";
        pc.state = ComputerDetails.State.ONLINE;
        pc.pairState = PairState.PAIRED;
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", 1);

        ComputerManagerService.ComputerManagerBinder binder = mock(ComputerManagerService.ComputerManagerBinder.class);
        when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        when(binder.getComputer(anyString())).thenReturn(pc);
        doAnswer(call -> {
            listener = call.getArgument(0);
            pc.polledAtMs = SystemClock.elapsedRealtime();
            listener.notifyComputerUpdated(pc);
            reported = true;
            return null;
        }).when(binder).startPolling(any());
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, ComputerManagerService.class), binder);
    }

    /** The activities it leaves behind, the lowest first. */
    private List<Intent> open(Intent shortcut) throws InterruptedException {
        trampoline = Robolectric.buildActivity(ShortcutTrampoline.class, shortcut).setup().get();
        return opened();
    }

    private List<Intent> opened() throws InterruptedException {
        for (int i = 0; !trampoline.isFinishing(); i++) {
            if (i > 12_000) {
                fail("The shortcut opened nothing");
            }
            Thread.sleep(5);
            ShadowLooper.idleMainLooper();
        }
        List<Intent> stack = new ArrayList<>();
        for (Intent next; (next = shadowOf(trampoline).getNextStartedActivity()) != null; ) {
            // Robolectric notes the ones of startActivities() from the last to the first
            stack.add(0, next);
        }
        return stack;
    }

    /** The binding and the reports come from other threads. */
    private static void settle() throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            Thread.sleep(5);
            ShadowLooper.idleMainLooper();
        }
    }

    private static String screen(Intent intent) {
        return intent.getComponent().getClassName();
    }

    private Intent shortcut() {
        return new Intent(app, ShortcutTrampoline.class).putExtra("UUID", UUID).putExtra("Name", "Living-room PC");
    }

    @Test
    public void pcShortcut_opensHomeWithThatPc() throws Exception {
        List<Intent> stack = open(shortcut().putExtra("hostname", "192.0.2.1").putExtra("pin", "1234").putExtra("passphrase", "x"));
        assertEquals(1, stack.size());
        Intent home = stack.get(0);
        assertEquals(PcView.class.getName(), screen(home));
        assertEquals(UUID, home.getStringExtra("UUID"));
        assertEquals("Living-room PC", home.getStringExtra("Name"));
        assertTrue((home.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0);
        assertFalse(home.getBooleanExtra("ShowHiddenApps", true));
        // Any app can send this intent: it must not get to pair
        assertNull(home.getStringExtra("hostname"));
        assertNull(home.getStringExtra("pin"));
    }

    @Test
    public void whileAGameRuns_theStreamIsOnTop_andHomeWithThatPcBelow() throws Exception {
        pc.runningGameId = 5;
        List<Intent> stack = open(shortcut());
        assertEquals(2, stack.size());
        assertEquals(PcView.class.getName(), screen(stack.get(0)));
        assertEquals(UUID, stack.get(0).getStringExtra("UUID"));
        assertEquals(Game.class.getName(), screen(stack.get(1)));
        assertEquals(5, stack.get(1).getIntExtra(Game.EXTRA_APP_ID, 0));
        // Nobody was asked, so if another one has begun by then it stays
        assertEquals(0, stack.get(1).getIntExtra(Game.EXTRA_AGREED_TO_QUIT, 0));
    }

    // A game was just quit, and the PC still says that it runs

    @After
    public void forgetQuits() {
        ReflectionHelpers.<Map<?, ?>>getStaticField(PendingQuits.class, "quits").clear();
    }

    private void openWhileQuitting(Intent shortcut) throws InterruptedException {
        pc.runningGameId = 5;
        trampoline = Robolectric.buildActivity(ShortcutTrampoline.class, shortcut).setup().get();
        for (int i = 0; !reported && i < 12_000; i++) {
            Thread.sleep(5);
        }
        assertTrue(reported);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertFalse("It didn't wait", trampoline.isFinishing());
        assertNull(shadowOf(trampoline).peekNextStartedActivity());
    }

    private void says(int running) {
        pc.runningGameId = running;
        pc.polledAtMs = SystemClock.elapsedRealtime();
        listener.notifyComputerUpdated(pc);
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void pcShortcut_whileItsGameIsBeingQuit_waits_andOpensHomeOnly() throws Exception {
        PendingQuits.Quit quit = PendingQuits.begin(UUID);
        openWhileQuitting(shortcut());
        quit.end();
        says(0);
        List<Intent> stack = opened();
        assertEquals(1, stack.size());
        assertEquals(PcView.class.getName(), screen(stack.get(0)));
    }

    @Test
    public void pcShortcut_whenTheQuitTakesLong_opensHomeWithoutTheStream() throws Exception {
        PendingQuits.begin(UUID);
        openWhileQuitting(shortcut());
        says(5);
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        List<Intent> stack = opened();
        assertEquals(1, stack.size());
        assertEquals(PcView.class.getName(), screen(stack.get(0)));
    }

    @Test
    public void gameShortcut_whileThatGameIsBeingQuit_waits_andStartsItAfresh() throws Exception {
        PendingQuits.Quit quit = PendingQuits.begin(UUID);
        openWhileQuitting(shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier"));
        says(5);
        assertFalse(trampoline.isFinishing());
        quit.end();
        says(0);
        List<Intent> stack = opened();
        assertEquals(1, stack.size());
        assertEquals(5, stack.get(0).getIntExtra(Game.EXTRA_APP_ID, 0));
    }

    @Test
    public void gameShortcut_whenTheQuitTakesLong_saysSo() throws Exception {
        PendingQuits.Quit quit = PendingQuits.begin(UUID);
        openWhileQuitting(shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier"));
        for (int i = 0; i < 4; i++) {
            says(5);
            ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS);
        }
        assertNull(shadowOf(trampoline).peekNextStartedActivity());
        assertEquals("The PC is still closing the game. Try again in a moment.", error());
        // Too late
        quit.end();
        says(0);
        assertNull(shadowOf(trampoline).peekNextStartedActivity());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
    }

    /** The text of the window that is on screen. */
    private static String error() {
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        return ((android.widget.TextView) ShadowDialog.getLatestDialog().findViewById(R.id.op_message_text)).getText().toString();
    }

    /** It answered once, before it went silent. */
    @Test
    public void gameShortcut_whenThePcGoesSilentWhileQuitting_saysSo_andBackLeaves() throws Exception {
        PendingQuits.begin(UUID);
        openWhileQuitting(shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier"));
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertEquals(trampoline.getString(R.string.screens_shortcut_pc_silent), error());
        assertNull(shadowOf(trampoline).peekNextStartedActivity());
        ShadowDialog.getLatestDialog().onBackPressed();
        assertTrue(trampoline.isFinishing());
    }

    @Test
    public void gameShortcut_whenThePcIsOfflineWhileQuitting_saysThatToo() throws Exception {
        PendingQuits.begin(UUID);
        openWhileQuitting(shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier"));
        pc.state = ComputerDetails.State.OFFLINE;
        says(5);
        assertEquals(trampoline.getString(R.string.screens_shortcut_pc_silent), error());
    }

    @Test
    public void gameShortcut_whenThePcIsOff_saysSo() throws Exception {
        pc.state = ComputerDetails.State.OFFLINE;
        trampoline = Robolectric.buildActivity(ShortcutTrampoline.class, shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier")).setup().get();
        for (int i = 0; listener == null && i < 2000; i++) {
            Thread.sleep(5);
        }
        settle();
        assertEquals(trampoline.getString(R.string.error_pc_offline), error());
    }

    /** One error, and nothing goes on behind it. */
    @Test
    public void launcherFile_thatCantBeRead_andAGameThatIsNone() {
        Intent file = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.example.none/x.art"), app, ShortcutTrampoline.class);
        for (Intent intent : new Intent[]{file, shortcut().putExtra("AppUUID", "not a uuid").putExtra("AppName", "Star Courier")}) {
            int before = ShadowDialog.getShownDialogs().size();
            trampoline = Robolectric.buildActivity(ShortcutTrampoline.class, intent).setup().get();
            ShadowLooper.idleMainLooper();
            assertEquals(before + 1, ShadowDialog.getShownDialogs().size());
            assertEquals(trampoline.getString(intent == file ? R.string.screens_shortcut_bad_file : R.string.scut_invalid_app_id), error());
            assertNull(listener);
        }
    }

    /** The PC runs another game: No is where the focus is, and Back is No. */
    @Test
    public void gameShortcut_whileAnotherGameRuns_asks() throws Exception {
        pc.runningGameId = 7;
        // Only Apollo knows UUIDs. Without one it is just as much another game.
        String[] uuids = {"another", null, "", "another", null, ""};
        for (int round = 0; round < uuids.length; round++) {
            boolean yes = round >= 3;
            pc.runningGameUUID = uuids[round];
            listener = null;
            trampoline = Robolectric.buildActivity(ShortcutTrampoline.class, shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier")).setup().get();
            for (int i = 0; listener == null && i < 2000; i++) {
                Thread.sleep(5);
            }
            settle();
            android.app.Dialog question = ShadowDialog.getLatestDialog();
            assertTrue("Nothing was asked, UUID " + pc.runningGameUUID, question != null && question.isShowing());
            android.view.View no = question.findViewById(R.id.op_question_no);
            assertEquals(no, question.getCurrentFocus());
            (yes ? question.findViewById(R.id.op_question_yes) : no).performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(trampoline.isFinishing());
            Intent next = shadowOf(trampoline).getNextStartedActivity();
            assertEquals(yes, next != null);
            if (yes) {
                assertEquals("The stream must know which game may be quit", 7, next.getIntExtra(Game.EXTRA_AGREED_TO_QUIT, 0));
            }
        }
    }

    @Test
    public void gameShortcut_opensOnlyTheStream() throws Exception {
        List<Intent> stack = open(shortcut().putExtra("AppId", "5").putExtra("AppName", "Star Courier"));
        assertEquals(1, stack.size());
        assertEquals(Game.class.getName(), screen(stack.get(0)));
    }
}
