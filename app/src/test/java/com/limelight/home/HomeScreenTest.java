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
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.content.Intent;
import android.content.pm.ShortcutManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.Game;
import com.limelight.PcView;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.StreamContainer;
import com.limelight.utils.CacheHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowShortcutManager;
import org.robolectric.util.ReflectionHelpers;

import java.io.OutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

/** On a TV of the Chromecast's size, with a remote. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomeScreenTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private static final int UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int LEFT = KeyEvent.KEYCODE_DPAD_LEFT, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;
    private static final int OK = KeyEvent.KEYCODE_DPAD_CENTER;
    private static final String[] TWENTY = new String[20];

    private HomeBench home;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
        for (int i = 0; i < TWENTY.length; i++) {
            TWENTY[i] = "Game " + (i + 1);
        }
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        home = new HomeBench();
    }

    @After
    public void tearDown() {
        if (home.controller != null && !home.activity.isDestroyed()) {
            home.controller.pause().stop().destroy();
        }
    }

    private ComputerDetails livingRoom(String... games) {
        ComputerDetails pc = pc("a", "Living-room PC");
        pc.rawAppList = games.length == 0 ? null : games(games);
        return home.save(pc);
    }

    private void lastUsed(String uuid) {
        home.app.getSharedPreferences("Home", 0).edit().putString("last_console", uuid).commit();
    }

    private String lastUsed() {
        return home.app.getSharedPreferences("Home", 0).getString("last_console", null);
    }

    private void setting(String key, boolean value) {
        PreferenceManager.getDefaultSharedPreferences(home.app).edit().putBoolean(key, value).commit();
    }

    // Cards

    @Test
    public void cardSaysTheStateOfItsPc() {
        ComputerDetails running = livingRoom("Desktop", "Star Courier");
        running.runningGameId = 2;
        ComputerDetails off = home.save(pc("b", "Studio PC"));
        off.state = ComputerDetails.State.OFFLINE;
        ComputerDetails unpaired = home.save(pc("c", "Laptop"));
        unpaired.pairState = PairState.NOT_PAIRED;
        ComputerDetails checking = home.save(pc("d", "Zeta"));
        checking.state = ComputerDetails.State.UNKNOWN;
        home.save(pc("e", "Attic"));
        lastUsed("a");
        home.open();

        // In the order of their names
        assertEquals("Online", home.cardText(0));
        assertEquals("Not paired yet. Select it to pair.", home.cardText(1));
        assertEquals("Star Courier is running", home.cardText(2));
        home.consoles().scrollToPosition(4);
        settle();
        assertEquals("No signal. I’m playing dead.", home.cardText(3));
        assertEquals("Checking…", home.cardText(4));
    }

    @Test
    public void runningGameOfAPcThatIsNotSelected_isNamedFromItsSavedList() throws Exception {
        try (OutputStream out = CacheHelper.openCacheFileForOutput(home.app.getCacheDir(), "applist", "b")) {
            CacheHelper.writeStringToOutputStream(out, games("Moss Kingdom"));
        }
        livingRoom("Desktop");
        lastUsed("a");
        home.save(pc("b", "Studio PC")).runningGameId = 1;
        home.open();
        waitFor(() -> "Moss Kingdom is running".equals(home.cardText(1)));
    }

    @Test
    public void runningGameWithoutAName() {
        home.save(pc("b", "Studio PC")).runningGameId = 7;
        home.open();
        assertEquals("A game is running", home.cardText(0));
    }

    @Test
    public void okOnAPcThatIsOffOrChecked_opensItsMenu() {
        ComputerDetails off = livingRoom();
        off.state = ComputerDetails.State.OFFLINE;
        home.open();
        assertEquals("pc Living-room PC", home.focused());
        home.press(OK);
        assertEquals("Wake", sheetItems().get(0));
        dialog().dismiss();

        off.state = ComputerDetails.State.UNKNOWN;
        home.report(off);
        home.press(OK);
        assertEquals("Wake", sheetItems().get(0));
    }

    @Test
    public void okOnAnUnpairedPc_pairsWithAPin() {
        ComputerDetails pc = livingRoom();
        pc.pairState = PairState.NOT_PAIRED;
        home.open();
        home.press(OK);
        assertNull(dialog());
        verify(home.binder).stopPolling();
        // Nothing answers, so it fails, says so, and looks at the PCs again
        waitFor(() -> home.pollingStarts == 2);
        assertNull(home.started());
    }

    // The first focus

    @Test
    public void focusStartsOnTheRunningGame() {
        livingRoom("Desktop", "Moss Kingdom", "Star Courier").runningGameId = 3;
        home.open();
        assertEquals(Arrays.asList("Star Courier", "Desktop", "Moss Kingdom"), home.gameNames());
        assertEquals("game Star Courier", home.focused());
        assertEquals("Running", HomeBench.text(home.cover(0), R.id.op_game_running));
        assertNull(HomeBench.text(home.cover(1), R.id.op_game_running));
        assertNull("A stream was started", home.started());
    }

    @Test
    public void focusStartsOnThePc_whenNothingRuns() {
        livingRoom("Desktop");
        home.open();
        assertEquals("pc Living-room PC", home.focused());
        assertNull(home.started());
    }

    @Test
    public void focusWaitsForThePcToAnswer() {
        ComputerDetails pc = livingRoom("Desktop", "Star Courier");
        pc.state = ComputerDetails.State.UNKNOWN;
        lastUsed("a");
        home.open();
        assertEquals("pc Living-room PC", home.focused());
        pc.state = ComputerDetails.State.ONLINE;
        pc.runningGameId = 2;
        home.report(pc);
        assertEquals("game Star Courier", home.focused());
    }

    @Test
    public void focusDoesNotJump_onceARemoteIsUsed() {
        ComputerDetails pc = livingRoom("Desktop", "Star Courier");
        pc.state = ComputerDetails.State.UNKNOWN;
        lastUsed("a");
        home.open();
        home.press(UP);
        assertEquals("button Add a console", home.focused());
        pc.state = ComputerDetails.State.ONLINE;
        pc.runningGameId = 2;
        home.report(pc);
        assertEquals("button Add a console", home.focused());
    }

    @Test
    public void lastUsedPcIsSelected_evenIfItIsOff() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC")).state = ComputerDetails.State.OFFLINE;
        lastUsed("b");
        home.open();
        assertTrue(home.card(1).isSelected());
        assertFalse(home.card(0).isSelected());
        assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
        assertEquals("No signal. I’m playing dead.", home.text(R.id.op_home_message));
        assertEquals("pc Studio PC", home.focused());
    }

    @Test
    public void firstPcOnlineIsSelected_whenNoneWasUsed_andIsNotCalledUsed() {
        ComputerDetails off = home.save(pc("b", "Attic"));
        off.state = ComputerDetails.State.OFFLINE;
        livingRoom("Desktop");
        home.open();
        assertTrue(home.card(1).isSelected());
        assertNull(lastUsed());
    }

    // Updates

    @Test
    public void updatesKeepTheFocusOnTheSameGame() {
        ComputerDetails pc = livingRoom(TWENTY);
        home.open();
        home.press(DOWN);
        home.press(DOWN);
        home.press(RIGHT);
        assertEquals("game Game 8", home.focused());
        View view = home.focus();

        home.report(pc);
        assertSame(view, home.focus());

        // A game before it goes away
        pc.rawAppList = pc.rawAppList.replaceFirst("<App>.*?</App>", "");
        home.report(pc);
        assertEquals("game Game 8", home.focused());
        assertEquals(19, home.gameCount());
        assertInSight(home.focus());

        // It starts to run, and so becomes the first
        pc.runningGameId = 8;
        home.report(pc);
        assertEquals("game Game 8", home.focused());
        assertEquals("Game 8", home.gameName(0));
        assertInSight(home.focus());
    }

    /** It goes back to its place, which can be far down. */
    @Test
    public void runningGameEnds_theFocusStaysAtTheTop() {
        ComputerDetails pc = livingRoom(TWENTY);
        pc.runningGameId = 20;
        home.open();
        assertEquals("game Game 20", home.focused());
        home.press(RIGHT);
        home.press(LEFT);
        assertEquals("game Game 20", home.focused());

        pc.runningGameId = 0;
        home.report(pc);
        assertEquals("game Game 1", home.focused());
        assertSame(home.cover(0), home.focus());
        assertInSight(home.focus());
        // From another one it doesn't move
        pc.runningGameId = 20;
        home.report(pc);
        assertEquals("game Game 1", home.focused());
        pc.runningGameId = 0;
        home.report(pc);
        assertEquals("game Game 1", home.focused());
    }

    @Test
    public void updatesKeepTheFocusOnTheSamePc() {
        livingRoom("Desktop");
        home.open();
        assertEquals("pc Living-room PC", home.focused());
        home.press(OK);
        // Comes before it
        home.report(pc("b", "Attic"));
        assertEquals("pc Living-room PC", home.focused());
        assertSame(home.card(1), home.focus());
    }

    @Test
    public void pollThatChangesNothing_drawsNothingAgain() {
        ComputerDetails pc = livingRoom("Desktop", "Star Courier");
        pc.runningGameId = 2;
        home.open();
        boolean[] changed = {false};
        RecyclerView.AdapterDataObserver observer = new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                changed[0] = true;
            }

            @Override
            public void onItemRangeChanged(int start, int count) {
                changed[0] = true;
            }
        };
        home.page().getAdapter().registerAdapterDataObserver(observer);
        home.consoles().getAdapter().registerAdapterDataObserver(observer);
        home.listener.notifyComputerUpdated(pc);
        assertFalse(changed[0]);
        assertFalse(home.page().isLayoutRequested());
    }

    @Test
    public void selectedPcGoesOff_theFocusGoesToItsCard() {
        ComputerDetails pc = livingRoom(TWENTY);
        home.save(pc("b", "Attic"));
        lastUsed("a");
        home.open();
        home.press(DOWN);
        home.press(DOWN);
        home.press(DOWN);
        home.press(DOWN);
        assertEquals("game Game 19", home.focused());

        pc.state = ComputerDetails.State.OFFLINE;
        home.report(pc);
        assertEquals("pc Living-room PC", home.focused());
        assertInSight(home.focus());
        assertEquals(0, home.gameCount());
        assertEquals("No signal. I’m playing dead.", home.text(R.id.op_home_message));
        assertFalse(home.activity.isFinishing());

        pc.state = ComputerDetails.State.ONLINE;
        home.report(pc);
        assertEquals(20, home.gameCount());
        assertEquals("pc Living-room PC", home.focused());
        assertNull(home.text(R.id.op_home_message));
    }

    @Test
    @Config(shadows = Launcher.class)
    public void selectedPcIsNoLongerPaired_itsShortcutIsDisabled() {
        ComputerDetails pc = livingRoom("Desktop");
        Launcher.disabled.clear();
        home.open();
        ShortcutManager launcher = home.app.getSystemService(ShortcutManager.class);
        waitFor(() -> !launcher.getDynamicShortcuts().isEmpty());
        assertEquals("a", launcher.getDynamicShortcuts().get(0).getId());

        pc.pairState = PairState.NOT_PAIRED;
        home.report(pc);
        assertEquals("Not paired yet. Select it to pair.", home.text(R.id.op_home_message));
        waitFor(() -> Launcher.disabled.contains("a"));
    }

    /** Robolectric's forgets which dynamic shortcuts were disabled. */
    @Implements(ShortcutManager.class)
    public static class Launcher extends ShadowShortcutManager {
        static final Set<String> disabled = Collections.synchronizedSet(new HashSet<>());

        @Implementation(minSdk = 25)
        protected void disableShortcuts(List<String> ids, CharSequence reason) {
            disabled.addAll(ids);
        }
    }

    @Test
    public void whileThePcIsChecked_itsGamesStay() {
        ComputerDetails pc = livingRoom("Desktop", "Star Courier");
        home.open();
        home.press(DOWN);
        pc.state = ComputerDetails.State.UNKNOWN;
        home.report(pc);
        assertEquals("game Desktop", home.focused());
        assertEquals(2, home.gameCount());
    }

    // Selecting

    @Test
    public void passingOverACardDoesNotSelectIt_okDoes() {
        livingRoom("Desktop", "Star Courier");
        home.save(pc("b", "Studio PC")).rawAppList = games("Moss Kingdom");
        lastUsed("a");
        home.open();
        home.press(RIGHT);
        assertEquals("pc Studio PC", home.focused());
        assertTrue(home.card(0).isSelected());
        assertEquals(Arrays.asList("Desktop", "Star Courier"), home.gameNames());

        home.press(OK);
        assertTrue(home.card(1).isSelected());
        assertFalse(home.card(0).isSelected());
        assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
        assertEquals("b", lastUsed());
        // The PC sends its games
        home.report(home.saved.get("b"));
        assertEquals(Collections.singletonList("Moss Kingdom"), home.gameNames());
        assertEquals("pc Studio PC", home.focused());
    }

    @Test
    public void savedGamesAreThereBeforeThePcAnswers() throws Exception {
        try (OutputStream out = CacheHelper.openCacheFileForOutput(home.app.getCacheDir(), "applist", "a")) {
            CacheHelper.writeStringToOutputStream(out, games("Desktop", "Star Courier"));
        }
        livingRoom().state = ComputerDetails.State.UNKNOWN;
        lastUsed("a");
        home.open();
        waitFor(() -> home.gameCount() == 2);
    }

    @Test
    public void withoutGames_itSaysWhy() {
        ComputerDetails pc = livingRoom();
        home.open();
        assertEquals("Loading the games…", home.text(R.id.op_home_message));
        pc.rawAppList = games();
        home.report(pc);
        assertEquals("No games came from the PC. Add them in Apollo on the PC.", home.text(R.id.op_home_message));

        home.app.getSharedPreferences("HiddenApps", 0).edit().putStringSet("b", new HashSet<>(Collections.singleton("1"))).commit();
        home.report(pc("b", "Studio PC"));
        home.press(RIGHT);
        home.press(OK);
        home.saved.get("b").rawAppList = games("Desktop");
        home.report(home.saved.get("b"));
        assertTrue(home.text(R.id.op_home_message).startsWith("No games to show."));
    }

    // Nothing yet

    @Test
    public void empty() {
        home.open();
        assertEquals(View.VISIBLE, home.activity.findViewById(R.id.op_home_empty).getVisibility());
        assertEquals("No consoles yet. Add your PC to start playing.", home.text(R.id.op_home_empty_text));
        assertEquals("button Add a console", home.focused());
        assertNull(home.text(R.id.op_home_message));

        home.report(pc("a", "Living-room PC"));
        assertEquals(View.GONE, home.activity.findViewById(R.id.op_home_empty).getVisibility());
        assertEquals("pc Living-room PC", home.focused());
    }

    // The path of the arrows

    @Test
    public void arrowsFollowOnePath() {
        livingRoom(TWENTY);
        home.save(pc("b", "Studio PC"));
        lastUsed("b");
        home.saved.get("b").rawAppList = games(TWENTY);
        home.open();
        assertEquals("pc Studio PC", home.focused());
        home.press(RIGHT);
        assertEquals("pc Studio PC", home.focused());
        home.press(UP);
        assertEquals("button Add a console", home.focused());
        home.press(LEFT);
        assertEquals("button Add a console", home.focused());
        home.press(UP);
        assertEquals("button Settings", home.focused());
        home.press(UP);
        assertEquals("button Settings", home.focused());
        home.press(LEFT);
        assertEquals("button Help", home.focused());
        home.press(LEFT);
        assertEquals("button Profile: Default", home.focused());
        home.press(LEFT);
        assertEquals("button Profile: Default", home.focused());

        home.press(DOWN);
        assertEquals("button Add a console", home.focused());
        home.press(DOWN);
        // The selected one, not the one below the button
        assertEquals("pc Studio PC", home.focused());
        home.press(LEFT);
        assertEquals("pc Living-room PC", home.focused());
        home.press(LEFT);
        assertEquals("pc Living-room PC", home.focused());
        home.press(DOWN);
        assertEquals("game Game 1", home.focused());
        home.press(LEFT);
        assertEquals("game Game 1", home.focused());
        for (int i = 0; i < 7; i++) {
            home.press(RIGHT);
        }
        assertEquals("game Game 6", home.focused());
        home.press(DOWN);
        assertEquals("game Game 12", home.focused());
        home.press(DOWN);
        assertEquals("game Game 18", home.focused());
        // The last row has two
        home.press(DOWN);
        assertEquals("game Game 20", home.focused());
        assertInSight(home.focus());
        home.press(RIGHT);
        home.press(DOWN);
        assertEquals("game Game 20", home.focused());

        home.press(UP);
        assertEquals("game Game 14", home.focused());
        home.press(UP);
        home.press(UP);
        assertEquals("game Game 2", home.focused());
        assertInSight(home.focus());
        home.press(UP);
        assertEquals("pc Studio PC", home.focused());
        assertInSight(home.focus());
        // The top of the page is back
        assertTrue(home.activity.findViewById(R.id.op_home_logo).getGlobalVisibleRect(new android.graphics.Rect()));
    }

    @Test
    public void heldArrow_neverLosesTheFocus() {
        String[] many = new String[200];
        for (int i = 0; i < many.length; i++) {
            many[i] = "Game " + (i + 1);
        }
        ComputerDetails pc = livingRoom(many);
        home.open();
        for (int i = 0; i < 40; i++) {
            home.down(DOWN, i);
            if (i == 20) {
                // One starts meanwhile, and so all before it move by one
                String focused = home.focused();
                pc.runningGameId = 150;
                home.report(pc);
                assertEquals(focused, home.focused());
                pc.runningGameId = 0;
                home.report(pc);
                assertEquals(focused, home.focused());
            }
            assertTrue(home.focused(), home.focused().startsWith("game "));
            assertInSight(home.focus());
        }
        assertEquals("game Game 199", home.focused());
        for (int i = 0; i < 40; i++) {
            home.down(UP, i);
            assertFalse("nothing".equals(home.focused()));
            assertInSight(home.focus());
        }
        assertEquals("button Settings", home.focused());
    }

    @Test
    public void manyPcs_theRowFollowsTheFocus() {
        for (int i = 0; i < 9; i++) {
            home.save(pc("pc" + i, "PC " + i)).rawAppList = games("Desktop");
        }
        lastUsed("pc0");
        home.open();
        for (int i = 1; i < 9; i++) {
            home.press(RIGHT);
            assertEquals("pc PC " + i, home.focused());
            assertInSight(home.focus());
        }
        home.press(DOWN);
        assertEquals("game Desktop", home.focused());
        // The selected PC is far to the left by now
        home.press(UP);
        assertEquals("pc PC 0", home.focused());
        assertInSight(home.focus());
    }

    @Test
    public void fireTvHidesHelp_andTheArrowsPassIt() {
        org.robolectric.Shadows.shadowOf(home.app.getPackageManager()).setSystemFeature("amazon.hardware.fire_tv", true);
        livingRoom("Desktop");
        home.open();
        assertEquals(View.GONE, home.activity.findViewById(R.id.helpButton).getVisibility());
        home.press(UP);
        home.press(UP);
        home.press(LEFT);
        assertEquals("button Profile: Default", home.focused());
    }

    /** With its outline, which is 6 dp outside. */
    private void assertInSight(View view) {
        int[] place = new int[2];
        view.getLocationInWindow(place);
        int room = 12;
        String where = home.focused() + " at " + place[0] + "," + place[1] + " size " + view.getWidth() + "x" + view.getHeight();
        assertTrue(where, place[0] >= room && place[1] >= room
                && place[0] + view.getWidth() <= 1920 - room && place[1] + view.getHeight() <= 1080 - room);
    }

    // Size

    @Test
    public void sixColumns_andThreeCards() {
        livingRoom(TWENTY);
        home.save(pc("b", "Studio PC"));
        home.save(pc("c", "Zeta"));
        home.save(pc("d", "Zeta 2"));
        lastUsed("a");
        home.open();
        assertEquals(6, home.page().columns());
        // As in the picture
        assertEquals(96, left(home.card(0)));
        // The three widths are whole pixels
        assertEquals(1824, left(home.card(2)) + home.card(2).getWidth(), 3);
        View first = home.cover(0).findViewById(R.id.op_game_cover), last = home.cover(5).findViewById(R.id.op_game_cover);
        assertEquals(96, left(first));
        assertEquals(1824, left(last) + last.getWidth(), 6);
        assertEquals(first.getWidth() * 4 / 3, first.getHeight(), 2);
        // Columns can differ by a pixel, but the names are on one line
        for (int i = 1; i < 6; i++) {
            assertEquals(first.getHeight(), home.cover(i).findViewById(R.id.op_game_cover).getHeight());
        }
    }

    @Test
    @Config(qualifiers = "it-w411dp-h891dp-port-xxhdpi")
    public void cardsAreAsHighWhateverTheySay() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC")).pairState = PairState.NOT_PAIRED;
        lastUsed("a");
        home.open();
        assertEquals(home.card(0).getHeight(), home.card(1).getHeight());
        assertEquals("Da associare: selezionala.", home.cardText(1));
    }

    private static int left(View view) {
        int[] place = new int[2];
        view.getLocationInWindow(place);
        return place[0];
    }

    @Test
    public void smallBoxArt_eightColumns_alsoWhenTheSettingChangesLater() {
        livingRoom(TWENTY);
        home.open();
        home.controller.pause().stop();
        setting("checkbox_small_icon_mode", true);
        home.controller.restart().start().resume();
        settle();
        assertEquals(8, home.page().columns());
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void phone_columnsThatFit_andWideCards() {
        livingRoom(TWENTY);
        setting("checkbox_small_icon_mode", false);
        home.open();
        assertEquals(2, home.page().columns());
        assertEquals(260 * 3, home.card(0).getWidth());

        home.controller.pause();
        setting("checkbox_small_icon_mode", true);
        home.controller.resume();
        settle();
        assertEquals(3, home.page().columns());
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    public void turningAPhone_keepsThePcAndGames() {
        livingRoom(TWENTY);
        home.open();
        int upright = home.page().columns();
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land");
        home.controller.configurationChange();
        // Robolectric's window doesn't take its new size by itself
        View window = home.activity.getWindow().getDecorView();
        window.measure(View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 2673, 1233);
        settle();
        assertTrue(home.page().columns() > upright);
        assertEquals(20, home.gameCount());
        assertEquals("On Living-room PC", home.text(R.id.op_home_games_title));
    }

    // Menus

    @Test
    public void holdAndMenuKey_openTheMenuOfAPc() {
        livingRoom("Desktop").runningGameId = 1;
        home.open();
        home.press(UP);
        assertEquals("pc Living-room PC", home.focused());
        home.press(KeyEvent.KEYCODE_MENU);
        assertEquals(Arrays.asList("Resume", "Quit game", "Open Apollo’s page", "Show all games", "Test the network", "Remove", "Details"),
                sheetItems());
        dialog().dismiss();
        settle();
        assertNull(dialog());

        assertTrue(home.focus().performLongClick());
        assertEquals("Resume", sheetItems().get(0));
    }

    @Test
    public void menuOfAPc_stopsUpdatesWhileItIsOpen() {
        livingRoom("Desktop");
        home.open();
        home.press(KeyEvent.KEYCODE_MENU);
        verify(home.binder).stopPolling();
        assertNull(home.listener);
        dialog().dismiss();
        settle();
        assertNotNull(home.listener);
        verify(home.poller, org.mockito.Mockito.times(2)).start();
    }

    /** Before the first menu's window gets the keys, a second press still comes here. */
    @Test
    public void menuKeyTwice_orTwoCardsHeld_openOneMenu() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC"));
        lastUsed("a");
        home.open();
        home.press(KeyEvent.KEYCODE_MENU);
        android.app.Dialog first = dialog();
        home.press(KeyEvent.KEYCODE_MENU);
        home.card(1).performLongClick();
        home.cover(0).performLongClick();
        settle();
        assertSame(first, dialog());
        assertNull("Updates started again behind the menu", home.listener);
        first.dismiss();
        settle();
        assertNotNull(home.listener);

        home.press(DOWN);
        home.press(KeyEvent.KEYCODE_MENU);
        first = dialog();
        home.press(KeyEvent.KEYCODE_MENU);
        home.card(0).performLongClick();
        settle();
        assertSame(first, dialog());
        assertNotNull("The menu of a PC stopped the updates", home.listener);
    }

    @Test
    public void menuOfAPc_isStillOpenWhenTheActivityEnds() {
        livingRoom("Desktop");
        home.open();
        home.press(KeyEvent.KEYCODE_MENU);
        home.controller.pause().stop().destroy();
        settle();
        assertNull(dialog());
        assertNull(home.listener);
    }

    @Test
    public void holdAndMenuKey_openTheMenuOfAGame() {
        livingRoom("Desktop", "Star Courier").runningGameId = 2;
        home.open();
        home.press(KeyEvent.KEYCODE_MENU);
        assertEquals(Arrays.asList("Resume", "Quit game", "Details", "Create a shortcut", "Export a launcher file"), sheetItems());
        dialog().dismiss();
        home.press(RIGHT);
        assertTrue(home.focus().performLongClick());
        assertEquals(Arrays.asList("Quit and start", "Quit and start on a virtual display", "Hide", "Details", "Create a shortcut",
                "Export a launcher file"), sheetItems());
    }

    @Test
    public void openingAMenu_doesNotMoveTheFocus() {
        livingRoom("Desktop", "Star Courier").runningGameId = 2;
        home.open();
        home.press(RIGHT);
        home.press(KeyEvent.KEYCODE_MENU);
        home.report(home.saved.get("a"));
        dialog().dismiss();
        settle();
        assertEquals("game Desktop", home.focused());
    }

    @Test
    public void removingAPc_asksFirst_andTheFocusGoesOn() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC"));
        lastUsed("a");
        home.open();
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Remove");
        answer(false);
        assertEquals(2, home.consoles().getAdapter().getItemCount());
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Remove");
        answer(true);
        verify(home.binder).removeComputer(any());
        assertEquals(1, home.consoles().getAdapter().getItemCount());
        assertEquals("pc Studio PC", home.focused());
        assertTrue(home.card(0).isSelected());
        assertNull(lastUsed());

        home.press(KeyEvent.KEYCODE_MENU);
        pick("Remove");
        answer(true);
        assertEquals("button Add a console", home.focused());
        assertEquals(View.VISIBLE, home.activity.findViewById(R.id.op_home_empty).getVisibility());
    }

    // Hidden games

    @Test
    public void hiddenGames_leaveWhenHomeIsOpenedAgain_andShowAllBringsThemBack() {
        livingRoom("Desktop", "Star Courier", "Moss Kingdom");
        home.open();
        home.press(DOWN);
        home.press(RIGHT);
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Hide");
        assertEquals(Collections.singleton("2"), home.app.getSharedPreferences("HiddenApps", 0).getStringSet("a", null));
        // Still there, dimmed, to undo it
        assertEquals("game Star Courier", home.focused());
        assertDimmedExceptItsOutline(home.focus());
        home.press(KeyEvent.KEYCODE_MENU);
        assertTrue(sheetItems().contains("Show again"));
        dialog().dismiss();

        home.controller.pause().stop().restart().start().resume();
        settle();
        assertEquals(Arrays.asList("Desktop", "Moss Kingdom"), home.gameNames());
        assertEquals("game Moss Kingdom", home.focused());

        home.press(UP);
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Show all games");
        home.report(home.saved.get("a"));
        assertEquals(3, home.gameCount());

        // OK on the PC is the plain list again
        home.press(OK);
        home.report(home.saved.get("a"));
        assertEquals(2, home.gameCount());
    }

    // Starting and leaving

    @Test
    public void okOnAGame_startsIt_andAfterwardsTheSameGameHasTheFocus() {
        ComputerDetails pc = livingRoom(TWENTY);
        home.open();
        home.press(DOWN);
        home.press(DOWN);
        home.press(OK);
        Intent stream = home.started();
        assertEquals(Game.class.getName(), stream.getComponent().getClassName());
        assertEquals(7, stream.getIntExtra(Game.EXTRA_APP_ID, 0));
        assertFalse(stream.getBooleanExtra(Game.EXTRA_VDISPLAY, true));

        home.controller.pause().stop();
        // Its state is old by now
        pc.runningGameId = 7;
        pc.state = ComputerDetails.State.UNKNOWN;
        pc.rawAppList = null;
        home.controller.restart().start().resume();
        settle();
        assertEquals("game Game 7", home.focused());
        assertTrue(home.card(0).isSelected());
        assertInSight(home.focus());
        pc.state = ComputerDetails.State.ONLINE;
        home.report(pc);
        assertEquals("game Game 7", home.focused());
        assertNull(home.started());
    }

    @Test
    public void okWhileAGameRuns_opensTheMenu_unlessQuickResumeIsOn() {
        livingRoom("Desktop", "Star Courier").runningGameId = 2;
        home.open();
        home.press(OK);
        assertEquals("Resume", sheetItems().get(0));
        pick("Resume");
        assertEquals(2, home.started().getIntExtra(Game.EXTRA_APP_ID, 0));

        home.controller.pause();
        setting("checkbox_resume_without_confirm", true);
        setting("checkbox_use_virtual_display", true);
        home.controller.resume();
        settle();
        home.press(OK);
        assertNull(dialog());
        assertTrue(home.started().getBooleanExtra(Game.EXTRA_VDISPLAY, false));
        home.press(RIGHT);
        home.press(OK);
        assertEquals("Quit and start", sheetItems().get(0));
    }

    @Test
    public void quitAndStart_asksWithTheNameOfTheRunningGame() {
        livingRoom("Desktop", "Star Courier").runningGameId = 2;
        home.open();
        home.press(RIGHT);
        home.press(OK);
        pick("Quit and start");
        assertEquals("Quit Star Courier?", ((TextView) dialog().findViewById(R.id.op_question_title)).getText().toString());
        assertNull(home.started());
        answer(true);
        assertEquals(1, home.started().getIntExtra(Game.EXTRA_APP_ID, 0));
    }

    @Test
    public void virtualDisplayThatThePcDoesNotHave_isAskedAbout() {
        ComputerDetails pc = livingRoom("Desktop");
        home.open();
        home.press(DOWN);
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Start on a virtual display");
        answer(false);
        assertNull(home.started());
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Start on a virtual display");
        answer(true);
        assertTrue(home.started().getBooleanExtra(Game.EXTRA_VDISPLAY, false));

        pc.vDisplaySupported = pc.vDisplayDriverReady = true;
        home.report(pc);
        home.press(KeyEvent.KEYCODE_MENU);
        pick("Start on a virtual display");
        assertNull(dialog());
        assertTrue(home.started().getBooleanExtra(Game.EXTRA_VDISPLAY, false));
    }

    @Test
    public void activityMadeAgain_keepsThePcAndTheGame() {
        livingRoom("Desktop", "Star Courier", "Moss Kingdom");
        home.save(pc("b", "Attic"));
        home.open();
        home.press(OK);
        if (!home.card(1).isSelected()) {
            home.press(RIGHT);
            home.press(OK);
        }
        home.report(home.saved.get("a"));
        home.press(DOWN);
        home.press(RIGHT);
        assertEquals("game Star Courier", home.focused());
        Bundle state = new Bundle();
        home.controller.pause().stop().saveInstanceState(state).destroy();
        lastUsed("b");

        home.listener = null;
        home.controller = Robolectric.buildActivity(PcView.class).setup(state);
        home.activity = home.controller.get();
        waitFor(() -> home.listener != null);
        settle();
        assertEquals("On Living-room PC", home.text(R.id.op_home_games_title));
        home.report(home.saved.get("a"));
        assertEquals("game Star Courier", home.focused());
    }

    // Intents

    private Intent shortcut(String uuid) {
        return new Intent(home.app, PcView.class).putExtra("UUID", uuid).putExtra("Name", "Studio PC");
    }

    @Test
    public void intentSelectsItsPc() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC")).rawAppList = games("Moss Kingdom", "Paper Dunes");
        home.saved.get("b").runningGameId = 2;
        lastUsed("a");
        home.open(shortcut("B"));
        assertTrue(home.card(1).isSelected());
        assertEquals("b", lastUsed());
        assertEquals("game Paper Dunes", home.focused());
        assertNull(home.started());
    }

    @Test
    public void newIntentSelectsItsPc() {
        livingRoom("Desktop");
        home.save(pc("b", "Studio PC")).rawAppList = games("Moss Kingdom");
        lastUsed("a");
        home.open();
        home.press(DOWN);
        home.controller.pause().newIntent(shortcut("b")).resume();
        settle();
        assertTrue(home.card(1).isSelected());
        assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
        assertEquals("pc Studio PC", home.focused());
    }

    @Test
    public void intentForAPcThatIsGone_fallsBack() {
        livingRoom("Desktop");
        lastUsed("a");
        home.open(shortcut("gone"));
        assertTrue(home.card(0).isSelected());
        assertEquals("On Living-room PC", home.text(R.id.op_home_games_title));
    }

    @Test
    public void linkWithPin_pairs() throws Exception {
        try (MockWebServer pc = new MockWebServer()) {
            pc.enqueue(new MockResponse().setBody("<root status_code=\"200\"><PairStatus>1</PairStatus></root>"));
            pc.start();
            livingRoom("Desktop");
            lastUsed("a");
            home.open(new Intent(home.app, PcView.class).putExtra("hostname", "127.0.0.1").putExtra("port", pc.getPort())
                    .putExtra("pin", "1234").putExtra("passphrase", "secret"));
            verify(home.binder, never()).waitForPollingStopped();

            ComputerDetails found = pc("b", "Studio PC");
            found.pairState = PairState.NOT_PAIRED;
            found.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", pc.getPort());
            home.press(UP);
            home.press(DOWN);
            assertEquals("pc Living-room PC", home.focused());
            home.report(found);
            waitFor(() -> "b".equals(lastUsed()));
            verify(home.binder).waitForPollingStopped();
            assertEquals("On Studio PC", home.text(R.id.op_home_games_title));
            settle();
            assertNotNull("Updates didn't start again", home.listener);
            assertEquals("pc Studio PC", home.focused());
            // It stays there when the PC answers
            found.pairState = PairState.PAIRED;
            found.rawAppList = games("Moss Kingdom");
            found.runningGameId = 1;
            home.report(found);
            assertEquals("pc Studio PC", home.focused());
        }
    }

    /** How strong a view is drawn, with what its parents take away. */
    private static float strength(View view) {
        float alpha = view.getAlpha();
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            alpha *= ((View) parent).getAlpha();
        }
        return alpha;
    }

    private void assertDimmedExceptItsOutline(View game) {
        for (int id : new int[]{R.id.op_game_art, R.id.op_game_cover_name, R.id.op_game_name, R.id.op_game_running}) {
            assertEquals(0.4f, strength(game.findViewById(id)), 0.01f);
        }
        View root = home.activity.getWindow().getDecorView(), cover = game.findViewById(R.id.op_game_cover);
        Bitmap picture = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(picture));
        int[] at = new int[2];
        cover.getLocationInWindow(at);
        assertEquals("beside the cover", ContextCompat.getColor(home.activity, R.color.op_accent),
                picture.getPixel(at[0] - 9, at[1] + cover.getHeight() / 2));
    }

    /** On a phone Android would add a box of its own around what has the focus. */
    @Test
    public void whatDrawsItsOwnOutline_hasNoHighlightFromAndroid() {
        livingRoom("Desktop", "Star Courier");
        home.open();
        for (View view : home.activity.getWindow().getDecorView().getFocusables(View.FOCUS_FORWARD)) {
            assertFalse(view.toString(), view.getDefaultFocusHighlightEnabled());
        }
        assertFalse(home.cover(0).getDefaultFocusHighlightEnabled());
        assertFalse(home.card(0).getDefaultFocusHighlightEnabled());
    }

    // Windows of other screens

    /** Home is stopped only when the stream is already in front, and that can have failed by then. */
    @Test
    public void homeStops_afterTheStreamFailed_theErrorStaysUntilItIsDismissed() {
        livingRoom("Desktop");
        home.open();
        Game game = Robolectric.buildActivity(Game.class).get();
        ReflectionHelpers.setField(game, "prefConfig", PreferenceConfiguration.readPreferences(game));
        ReflectionHelpers.setField(game, "streamContainer", mock(StreamContainer.class));
        home.controller.pause();
        game.stageFailed("Desktop", 0, 503);
        settle();
        android.app.Dialog error = dialog();
        assertNotNull(error);

        home.controller.stop();
        settle();
        assertTrue("The error is gone", error.isShowing());
        assertFalse(game.isFinishing());
        error.findViewById(R.id.op_message_ok).performClick();
        settle();
        assertFalse(error.isShowing());
        assertTrue(game.isFinishing());
    }

    @Test
    public void homeStops_itsOwnWindowCloses() {
        home.open();
        com.limelight.utils.Dialog.displayDialog(home.activity, "Details", "Living-room PC", false);
        settle();
        android.app.Dialog details = dialog();
        assertNotNull(details);
        home.controller.pause().stop();
        assertFalse(details.isShowing());
    }

    // The app's language

    private void openInItalian() {
        PreferenceManager.getDefaultSharedPreferences(home.app).edit().putString("list_languages", "it").commit();
        livingRoom("Desktop");
        home.open();
        assertEquals("Avvia", startLabel());
    }

    private String startLabel() {
        return home.activity.getString(R.string.home_start);
    }

    /** As in Settings or with another profile: neither makes home again. */
    private void languageChangesWhileAway(String language) {
        PcView before = home.activity;
        home.controller.pause().stop();
        PreferenceManager.getDefaultSharedPreferences(home.app).edit().putString("list_languages", language).commit();
        home.controller.restart().start().resume();
        waitFor(() -> home.listener != null);
        settle();
        home.activity = home.controller.get();
        assertNotSame("Home wasn't made again", before, home.activity);
        assertTrue(before.isDestroyed());
    }

    private void assertEverythingIsIn(String settings, String gamesOn) {
        // The first one is set by the layout, the second one with what is selected
        assertEquals(settings, home.text(R.id.settingsButton));
        assertEquals(gamesOn, home.text(R.id.op_home_games_title));
    }

    @Test
    public void languageChangesWhileAway_allOfHomeIsInTheNewOne_andStaysWhereItWas() {
        livingRoom("Desktop");
        ComputerDetails studio = home.save(pc("b", "Studio PC"));
        studio.rawAppList = games("Desktop", "Star Courier");
        home.open(shortcut("a"));
        home.press(RIGHT);
        home.press(OK);
        home.press(DOWN);
        home.press(RIGHT);
        assertEquals("game Star Courier", home.focused());
        assertEverythingIsIn("Settings", "On Studio PC");

        languageChangesWhileAway("it");
        assertEverythingIsIn("Impostazioni", "Su Studio PC");
        assertEquals("Avvia", startLabel());
        // Not back to what the shortcut asked for
        assertTrue(home.card(1).isSelected());
        assertEquals("game Star Courier", home.focused());
        assertEquals("The old one asked the PCs too", 2, home.pollingStarts);

        // Once is enough
        PcView italian = home.activity;
        home.controller.pause().stop().restart().start().resume();
        settle();
        assertSame(italian, home.controller.get());
        assertFalse(italian.isDestroyed());
    }

    @Test
    public void languageChangesWhileAway_theFocusReturnsToTheButton() {
        livingRoom("Desktop").runningGameId = 1;
        home.open();
        home.press(UP);
        home.press(UP);
        home.press(UP);
        assertEquals("button Settings", home.focused());
        languageChangesWhileAway("it");
        assertEquals("button Impostazioni", home.focused());
        // It isn't held there
        home.press(LEFT);
        home.report(home.saved.get("a"));
        assertEquals("button Aiuto", home.focused());
    }

    @Test
    public void languageChangesWhileAway_theFocusReturnsToAPcThatIsNotSelected() {
        livingRoom("Desktop").runningGameId = 1;
        home.save(pc("b", "Studio PC"));
        lastUsed("a");
        home.open();
        home.press(UP);
        home.press(RIGHT);
        assertEquals("pc Studio PC", home.focused());
        languageChangesWhileAway("it");
        assertEquals("pc Studio PC", home.focused());
        assertTrue(home.card(0).isSelected());
    }

    /** Before anything was drawn, another change, or the end of the process. */
    @Test
    public void homeIsMadeAgainTwice_theFocusStillReturns() {
        livingRoom("Desktop");
        home.open();
        home.press(UP);
        assertEquals("button Add a console", home.focused());
        Bundle first = new Bundle(), second = new Bundle();
        home.controller.pause().stop().saveInstanceState(first).destroy();
        Robolectric.buildActivity(PcView.class).create(first).start().stop().saveInstanceState(second).destroy();
        home.listener = null;
        home.controller = Robolectric.buildActivity(PcView.class).setup(second);
        home.activity = home.controller.get();
        waitFor(() -> home.listener != null);
        settle();
        assertEquals("button Add a console", home.focused());
    }

    @Test
    public void languageBackToTheDevices_allOfHomeIsInThat() {
        openInItalian();
        assertEquals("Impostazioni", home.text(R.id.settingsButton));
        languageChangesWhileAway("default");
        assertEverythingIsIn("Settings", "On Living-room PC");
        assertEquals("Start", startLabel());
    }

    /** Only the app's own code sees the older version: a whole one of Android more is too much for the tests' memory. */
    @Test
    public void languageBackToTheDevices_beforeAndroid13() {
        int sdk = Build.VERSION.SDK_INT;
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 30);
        try {
            languageBackToTheDevices_allOfHomeIsInThat();
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    // The selected PC is in sight, with a finger too

    private static final String PHONE = "w411dp-h891dp-port-420dpi-finger";

    private void sixPcs() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        for (int i = 0; i < 6; i++) {
            home.save(pc("pc" + i, "PC " + i)).rawAppList = games("Desktop");
        }
    }

    private void assertCardInSight(int position) {
        View card = home.card(position);
        assertNotNull("Card " + position + " isn't there", card);
        assertTrue("Card " + position + " at " + card.getLeft() + " to " + card.getRight(),
                card.getLeft() >= 0 && card.getRight() <= home.consoles().getWidth());
        assertTrue(card.isSelected());
    }

    @Test
    @Config(qualifiers = PHONE)
    public void openingHome_showsTheCardOfTheSelectedPc() {
        sixPcs();
        lastUsed("pc4");
        home.open();
        assertCardInSight(4);
        // One more that comes before it
        home.report(pc("new", "A new PC"));
        assertCardInSight(5);
    }

    @Test
    @Config(qualifiers = PHONE)
    public void addingAPc_showsItsCard() {
        sixPcs();
        lastUsed("pc0");
        home.open();
        screen().onUserInput();
        home.controller.newIntent(new Intent().putExtra(HomeContract.UUID_EXTRA, "pc5"));
        settle();
        assertCardInSight(5);
    }

    @Test
    @Config(qualifiers = PHONE)
    public void pairedPc_showsItsCard_unlessTheRowIsBeingScrolled() {
        sixPcs();
        lastUsed("pc0");
        home.open();
        screen().onPaired(home.saved.get("pc5"));
        settle();
        assertCardInSight(5);

        // A finger is on the row
        float y = left(home.consoles()) + 60;
        touch(android.view.MotionEvent.ACTION_DOWN, 300, y);
        touch(android.view.MotionEvent.ACTION_MOVE, 420, y);
        touch(android.view.MotionEvent.ACTION_MOVE, 500, y);
        assertEquals(RecyclerView.SCROLL_STATE_DRAGGING, home.consoles().getScrollState());
        int before = home.consoles().computeHorizontalScrollOffset();
        screen().onPaired(home.saved.get("pc0"));
        settle();
        assertEquals(before, home.consoles().computeHorizontalScrollOffset());
        touch(android.view.MotionEvent.ACTION_CANCEL, 500, y);
        home.report(home.saved.get("pc0"));
        assertEquals(before, home.consoles().computeHorizontalScrollOffset());
    }

    @Test
    @Config(qualifiers = PHONE)
    public void rowThatWasScrolled_staysThere() {
        sixPcs();
        lastUsed("pc0");
        home.open();
        home.consoles().smoothScrollBy(1500, 0);
        for (int i = 0; i < 60; i++) {
            settle();
        }
        int before = home.consoles().computeHorizontalScrollOffset();
        assertTrue(before > 0);
        home.report(pc("new", "Z new PC"));
        assertEquals(before, home.consoles().computeHorizontalScrollOffset());
        home.report(pc("new2", "A new PC"));
        assertFalse("It went back to the selected PC", home.card(1) != null && home.card(1).getLeft() >= 0);
    }

    private HomeScreen screen() {
        return ReflectionHelpers.getField(home.activity, "screen");
    }

    private void touch(int action, float x, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), action, x, y, 0);
        home.consoles().dispatchTouchEvent(event);
        event.recycle();
    }
}
