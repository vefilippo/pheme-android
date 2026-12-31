package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.computers.ComputerManagerService;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.phonekeyboard.PairedPhonesDialog;
import com.limelight.phonekeyboard.PhoneKeyboardService;
import com.limelight.preferences.AddComputerManually;
import com.limelight.ui.kit.Fit;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;

/** Adding a console, help, debug info and the paired phones. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class SmallScreensTest {
    private final Application app = ApplicationProvider.getApplicationContext();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
    }

    private static void waitFor(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 2000 && !done.getAsBoolean(); i++) {
            Thread.sleep(5);
            ShadowLooper.idleMainLooper();
        }
        assertTrue("It didn't happen", done.getAsBoolean());
    }

    private static View content(Activity activity) {
        ShadowLooper.idleMainLooper();
        return activity.findViewById(android.R.id.content);
    }

    private static boolean onScreen(int id) {
        Dialog dialog = ShadowDialog.getLatestDialog();
        return dialog != null && dialog.isShowing() && dialog.findViewById(id) != null;
    }

    // Adding a console

    private final BlockingQueue<ComputerDetails> asked = new LinkedBlockingQueue<>();
    private final CountDownLatch answer = new CountDownLatch(1);
    private volatile boolean found;

    private AddComputerManually add(Intent intent) throws Exception {
        ComputerManagerBinder binder = mock(ComputerManagerBinder.class);
        when(binder.addComputerBlocking(any())).thenAnswer(call -> {
            asked.add(call.getArgument(0));
            answer.await();
            return found;
        });
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, ComputerManagerService.class), binder);
        AddComputerManually activity = Robolectric.buildActivity(AddComputerManually.class, intent).setup().get();
        ShadowLooper.idleMainLooper();
        return activity;
    }

    @Test
    public void addConsole_withoutAnAddress_saysSoOnTheScreen() throws Exception {
        AddComputerManually activity = add(new Intent());
        assertSame(activity.findViewById(R.id.hostTextView), activity.getWindow().getDecorView().findFocus());
        activity.findViewById(R.id.addPcButton).performClick();
        TextView error = activity.findViewById(R.id.op_add_error);
        assertEquals(View.VISIBLE, error.getVisibility());
        assertEquals("Type the PC’s address first.", error.getText().toString());
        assertTrue(asked.isEmpty());
    }

    @Test
    public void addConsole_showsThatItIsBusy_thenEnds() throws Exception {
        AddComputerManually activity = add(new Intent());
        ((EditText) activity.findViewById(R.id.hostTextView)).setText("192.0.2.7");
        activity.findViewById(R.id.addPcButton).performClick();
        waitFor(() -> onScreen(R.id.op_progress_text));
        waitFor(() -> !asked.isEmpty());
        assertEquals("192.0.2.7", asked.peek().manualAddress.address);
        found = true;
        answer.countDown();
        waitFor(activity::isFinishing);
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test
    public void addConsole_thatFails_saysWhy_andTheScreenStays() throws Exception {
        AddComputerManually activity = add(new Intent());
        ((EditText) activity.findViewById(R.id.hostTextView)).setText("192.0.2.7");
        activity.findViewById(R.id.addPcButton).performClick();
        answer.countDown();
        waitFor(() -> onScreen(R.id.op_message_text));
        ShadowDialog.getLatestDialog().onBackPressed();
        assertFalse(activity.isFinishing());
    }

    private static Intent link() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("art://192.0.2.7:47989?pin=1234&passphrase=secret&name=Living-room"));
    }

    /** Any app can open such a link. */
    @Test
    public void pairingLink_asksFirst_startingOnNo() throws Exception {
        AddComputerManually activity = add(link());
        Dialog question = ShadowDialog.getLatestDialog();
        assertEquals("Pair with Living-room (192.0.2.7:47989)?", ((TextView) question.findViewById(R.id.op_question_title)).getText().toString());
        assertSame(question.findViewById(R.id.op_question_no), question.getCurrentFocus());
        question.onBackPressed();
        ShadowLooper.idleMainLooper();
        assertTrue(asked.isEmpty());
        assertFalse(activity.isFinishing());
    }

    /** The screen used to end first, and that stopped the thread which was to add the PC. */
    @Test
    public void pairingLink_confirmed_addsThePc_andHomePairs() throws Exception {
        found = true;
        AddComputerManually activity = add(link());
        ShadowDialog.getLatestDialog().findViewById(R.id.op_question_yes).performClick();
        waitFor(() -> onScreen(R.id.op_progress_text));
        assertFalse(activity.isFinishing());
        answer.countDown();
        waitFor(activity::isFinishing);
        ShadowLooper.idleMainLooper();
        Intent home = shadowOf(activity).getNextStartedActivity();
        assertEquals(PcView.class.getName(), home.getComponent().getClassName());
        assertEquals("1234", home.getStringExtra("pin"));
        assertEquals("secret", home.getStringExtra("passphrase"));
    }

    // Help

    private static HelpActivity help() {
        HelpActivity activity = Robolectric.buildActivity(HelpActivity.class, new Intent().setData(Uri.parse("https://example.org/help"))).setup().get();
        ShadowLooper.idleMainLooper();
        return activity;
    }

    @Test
    public void help_showsThatItLoads_besideThePage() {
        HelpActivity activity = help();
        WebView page = activity.findViewById(R.id.op_help_page);
        WebViewClient client = shadowOf(page).getWebViewClient();
        View busy = activity.findViewById(R.id.op_help_busy);
        client.onPageStarted(page, "https://example.org/help", null);
        assertEquals(View.VISIBLE, busy.getVisibility());
        assertNull("A window blocks the page", ShadowDialog.getLatestDialog());
        client.onPageFinished(page, "https://example.org/help");
        assertEquals(View.INVISIBLE, busy.getVisibility());
        assertEquals(View.VISIBLE, page.getVisibility());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void help_thatCantBeLoaded_saysSo_andTriesAgain() {
        HelpActivity activity = help();
        WebView page = activity.findViewById(R.id.op_help_page);
        WebViewClient client = shadowOf(page).getWebViewClient();
        client.onPageStarted(page, "https://example.org/other", null);
        client.onReceivedError(page, WebViewClient.ERROR_HOST_LOOKUP, "net::ERR_NAME_NOT_RESOLVED", "https://example.org/other");
        client.onPageFinished(page, "https://example.org/other");
        assertEquals("The browser's own error page is on screen", View.GONE, page.getVisibility());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.op_help_failed).getVisibility());
        View again = activity.findViewById(R.id.op_help_again);
        assertSame(again, activity.getWindow().getDecorView().findFocus());

        again.performClick();
        assertEquals("https://example.org/other", shadowOf(page).getLastLoadedUrl());
        client.onPageStarted(page, "https://example.org/other", null);
        client.onPageFinished(page, "https://example.org/other");
        assertEquals(View.VISIBLE, page.getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.op_help_failed).getVisibility());
    }

    @Test
    public void help_withoutAnAddress_justEnds() {
        assertTrue(Robolectric.buildActivity(HelpActivity.class, new Intent()).create().get().isFinishing());
    }

    // Debug info

    @Test
    public void debugInfo_listsAndVibrates() {
        DebugInfoActivity activity = Robolectric.buildActivity(DebugInfoActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        ((SeekBar) activity.findViewById(R.id.op_debug_strength_bar)).setProgress(100);
        assertEquals("Vibration strength: 100 of 255", ((TextView) activity.findViewById(R.id.op_debug_strength)).getText().toString());
        activity.findViewById(R.id.bt_vibrator_gamepad).performClick();
        assertEquals(activity.getString(R.string.debug_info_no_gamepad_detected), ShadowToast.getTextOfLatestToast());

        android.os.Vibrator vibrator = (android.os.Vibrator) activity.getSystemService(Activity.VIBRATOR_SERVICE);
        activity.findViewById(R.id.bt_vibrator).performClick();
        ShadowLooper.idleMainLooper();
        ((ViewGroup) ShadowDialog.getLatestDialog().findViewById(R.id.op_sheet_items)).getChildAt(1).performClick();
        assertTrue(shadowOf(vibrator).isVibrating());
        activity.findViewById(R.id.bt_vibrator_cancle).performClick();
        assertTrue(shadowOf(vibrator).isCancelled());
    }

    // Phones that are keyboards

    @Test
    public void pairedPhones_canBeRemoved_onlyAfterAQuestion() {
        Activity activity = plain();
        PhoneKeyboardService service = PhoneKeyboardService.get(activity);
        service.store().addPhone("Phone of Ada");
        PairedPhonesDialog.show(activity);
        ShadowLooper.idleMainLooper();
        ViewGroup rows = ShadowDialog.getLatestDialog().findViewById(R.id.op_sheet_items);
        assertEquals(2, rows.getChildCount());
        assertEquals("Phone of Ada · not used yet", ((TextView) rows.getChildAt(0)).getText().toString());

        rows.getChildAt(0).performClick();
        ShadowLooper.idleMainLooper();
        Dialog question = ShadowDialog.getLatestDialog();
        assertSame(question.findViewById(R.id.op_question_no), question.getCurrentFocus());
        question.onBackPressed();
        ShadowLooper.idleMainLooper();
        assertEquals(1, service.store().list().size());

        // It is back at the list
        rows = ShadowDialog.getLatestDialog().findViewById(R.id.op_sheet_items);
        rows.getChildAt(0).performClick();
        ShadowDialog.getLatestDialog().findViewById(R.id.op_question_yes).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(service.store().list().isEmpty());
        assertTrue(onScreen(R.id.op_sheet_items));
        assertEquals("No phones paired yet.", ((TextView) ShadowDialog.getLatestDialog().findViewById(R.id.op_sheet_subtitle)).getText().toString());
    }

    private static Activity plain() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.StreamTheme);
        return activity;
    }

    // Everything fits

    @Test
    public void everyScreen_fits() throws Exception {
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                String what = screen + " x" + font;
                Fit.screen(screen, "it", font);

                AddComputerManually add = add(new Intent());
                add.findViewById(R.id.addPcButton).performClick();
                Fit.check("Add " + what, content(add));
                add.finish();

                HelpActivity help = help();
                Fit.check("Help " + what, content(help));
                WebView page = help.findViewById(R.id.op_help_page);
                shadowOf(page).getWebViewClient().onReceivedError(page, 0, "", "");
                Fit.check("No help " + what, content(help));
                // In a test a WebView has no size. This has the place of the page.
                int room = help.findViewById(R.id.op_help_failed).getHeight();
                assertTrue("The page has " + room + " " + what, room > content(help).getHeight() / 2);

                Fit.check("Debug " + what, content(Robolectric.buildActivity(DebugInfoActivity.class).setup().get()));
            }
        }
    }

    private static int seen(View view) {
        android.graphics.Rect seen = new android.graphics.Rect();
        return view.isShown() && view.getGlobalVisibleRect(seen) ? seen.height() : 0;
    }

    private static final int OWN_VIEW = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN;

    /** The keyboard opens with the screen. */
    @Test
    public void addConsole_withTheKeyboard_theFieldAndAddCanBeReached() throws Exception {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        for (int i = 1; i < 3; i++) {
            for (float font : new float[]{1, 1.3f, 2}) {
                Fit.screen(Fit.SCREENS[i], "it", font);
                AddComputerManually add = add(new Intent());
                String what = Fit.SCREENS[i] + " x" + font;
                View field = add.findViewById(R.id.hostTextView), button = add.findViewById(R.id.addPcButton);
                assertEquals(what, android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                        add.getWindow().getAttributes().softInputMode & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
                assertEquals(what, OWN_VIEW, ((EditText) field).getImeOptions() & OWN_VIEW);

                int keyboard = i == 1 ? 300 : 200;
                ((ViewGroup) content(add)).getChildAt(0).dispatchApplyWindowInsets(com.limelight.ui.kit.WindowsTest.keyboardOf(keyboard));
                ShadowLooper.idleMainLooper();
                int end = content(add).getHeight() - keyboard * 2;
                int[] place = new int[2];
                button.getLocationInWindow(place);
                assertTrue(what + ": Add ends at " + (place[1] + button.getHeight()) + " of " + end, place[1] + button.getHeight() <= end);
                assertEquals(what, button.getHeight(), seen(button));
                assertTrue(what + ": of the field " + seen(field), seen(field) >= 2 * (i == 1 ? 48 : 36));
                // Otherwise the text is drawn over the title while it scrolls
                assertTrue(((ViewGroup) add.findViewById(R.id.op_add_card)).getClipChildren());
                add.finish();
            }
        }
    }

    @Test
    public void addConsole_onATv_theKeyboardChangesNothing() throws Exception {
        Fit.screen(Fit.SCREENS[0], "it", 1);
        org.robolectric.Shadows.shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true);
        AddComputerManually add = add(new Intent());
        assertEquals(0, add.getWindow().getAttributes().softInputMode & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
        assertEquals(0, ((EditText) add.findViewById(R.id.hostTextView)).getImeOptions() & OWN_VIEW);
        View outer = ((ViewGroup) content(add)).getChildAt(0);
        outer.dispatchApplyWindowInsets(com.limelight.ui.kit.WindowsTest.keyboardOf(250));
        assertEquals(96, outer.getPaddingLeft());
        assertEquals(54, outer.getPaddingTop());
        assertEquals(54, outer.getPaddingBottom());
    }
}
