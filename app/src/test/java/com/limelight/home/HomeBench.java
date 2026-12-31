package com.limelight.home;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.app.Dialog;
import android.app.UiModeManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;

import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The home screen with a service that says what the test tells it to, and no network. */
final class HomeBench {
    interface Condition {
        boolean holds();
    }

    final Application app = ApplicationProvider.getApplicationContext();
    final ComputerManagerService.ComputerManagerBinder binder = mock(ComputerManagerService.ComputerManagerBinder.class);
    final ComputerManagerService.ApplistPoller poller = mock(ComputerManagerService.ApplistPoller.class);
    /** What the service has saved. */
    final Map<String, ComputerDetails> saved = new LinkedHashMap<>();
    ComputerManagerListener listener;
    int pollingStarts;
    /** Whether the PCs answer the first poll while polling starts. If not, only what was known before is reported. */
    boolean answerAtOnce = true;

    ActivityController<PcView> controller;
    PcView activity;

    HomeBench() {
        // The GL renderer is known, so the screen comes up at once
        app.getSharedPreferences("GlPreferences", 0).edit()
                .putString("Renderer", "TestRenderer").putString("Fingerprint", Build.FINGERPRINT).commit();

        // Robolectric sets the resources from the qualifiers, but not this
        int mode = app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        Shadows.shadowOf((UiModeManager) app.getSystemService(Context.UI_MODE_SERVICE)).setCurrentModeType(mode);

        when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        when(binder.getComputer(anyString())).thenAnswer(call -> saved.get((String) call.getArgument(0)));
        when(binder.createAppListPoller(any())).thenReturn(poller);
        doAnswer(call -> {
            listener = call.getArgument(0);
            pollingStarts++;
            for (ComputerDetails computer : new ArrayList<>(saved.values())) {
                if (answerAtOnce) {
                    computer.polledAtMs = SystemClock.elapsedRealtime();
                }
                listener.notifyComputerUpdated(computer);
            }
            return null;
        }).when(binder).startPolling(any());
        doAnswer(call -> listener = null).when(binder).stopPolling();
        doAnswer(call -> saved.remove(((ComputerDetails) call.getArgument(0)).uuid)).when(binder).removeComputer(any());
        Shadows.shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, ComputerManagerService.class), binder);
    }

    static ComputerDetails pc(String uuid, String name) {
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = uuid;
        pc.name = name;
        pc.state = ComputerDetails.State.ONLINE;
        pc.pairState = PairState.PAIRED;
        // Nothing listens there
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", 1);
        pc.httpsPort = 1;
        pc.macAddress = "02:00:00:00:00:01";
        return pc;
    }

    /** What a PC sends: names in order, with the IDs 1, 2, 3… */
    static String games(String... names) {
        StringBuilder xml = new StringBuilder("<root status_code=\"200\">");
        for (int i = 0; i < names.length; i++) {
            xml.append("<App><AppTitle>").append(names[i]).append("</AppTitle><ID>").append(i + 1).append("</ID><IDX>")
                    .append(i).append("</IDX></App>");
        }
        return xml.append("</root>").toString();
    }

    ComputerDetails save(ComputerDetails pc) {
        saved.put(pc.uuid, pc);
        return pc;
    }

    void open() {
        open(new Intent(app, PcView.class));
    }

    void open(Intent intent) {
        controller = Robolectric.buildActivity(PcView.class, intent).setup();
        activity = controller.get();
        waitFor(() -> listener != null);
        settle();
    }

    static void waitFor(Condition condition) {
        long end = System.currentTimeMillis() + 60_000;
        while (!condition.holds()) {
            if (System.currentTimeMillis() > end) {
                fail("It didn't happen in a minute");
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            ShadowLooper.idleMainLooper();
        }
    }

    static void settle() {
        ShadowLooper.idleMainLooper();
        ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** The service reports a PC, as after a poll. */
    void report(ComputerDetails pc) {
        saved.put(pc.uuid, pc);
        assertNotNull("Nobody listens", listener);
        pc.polledAtMs = SystemClock.elapsedRealtime();
        listener.notifyComputerUpdated(pc);
        settle();
    }

    HomePage page() {
        return activity.findViewById(R.id.op_home_page);
    }

    RecyclerView consoles() {
        return activity.findViewById(R.id.op_home_consoles);
    }

    View card(int position) {
        return consoles().getLayoutManager().findViewByPosition(position);
    }

    View cover(int index) {
        return page().getLayoutManager().findViewByPosition(index + HomePage.FIRST_GAME);
    }

    int gameCount() {
        return page().getAdapter().getItemCount() - HomePage.FIRST_GAME;
    }

    static String text(View view, int id) {
        View text = view.findViewById(id);
        return text == null || text.getVisibility() != View.VISIBLE ? null : ((TextView) text).getText().toString();
    }

    String text(int id) {
        return text(activity.getWindow().getDecorView(), id);
    }

    String cardText(int position) {
        return text(card(position), R.id.op_console_status);
    }

    String gameName(int index) {
        return text(cover(index), R.id.op_game_name);
    }

    List<String> gameNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < gameCount(); i++) {
            names.add(gameName(i));
        }
        return names;
    }

    View focus() {
        // Robolectric's Activity.getCurrentFocus() only knows what a test told it
        return activity.getWindow().getDecorView().findFocus();
    }

    /** What has the focus, in words that make a failed test readable. */
    String focused() {
        View focus = focus();
        if (focus == null) {
            return "nothing";
        }
        String name = text(focus, R.id.op_console_name);
        if (name != null) {
            return "pc " + name;
        }
        name = text(focus, R.id.op_game_name);
        return name != null ? "game " + name : focus instanceof TextView ? "button " + ((TextView) focus).getText() : focus.toString();
    }

    void press(int key) {
        down(key, 0);
        up(key);
    }

    void down(int key, int repeat) {
        boolean handled = activity.getWindow().getDecorView().dispatchKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, repeat));
        // What the window does with an arrow that no view took
        int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT
                : key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
        if (!handled && direction != 0 && focus() != null) {
            View next = focus().focusSearch(direction);
            if (next != null && next != focus()) {
                next.requestFocus(direction);
            }
        }
        settle();
    }

    void up(int key) {
        activity.getWindow().getDecorView().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        settle();
    }

    static Dialog dialog() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        return dialog != null && dialog.isShowing() ? dialog : null;
    }

    static List<String> sheetItems() {
        assertNotNull("No menu is open", dialog());
        ViewGroup items = dialog().findViewById(R.id.op_sheet_items);
        assertNotNull("What is open is not a menu", items);
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < items.getChildCount(); i++) {
            labels.add(((TextView) items.getChildAt(i)).getText().toString());
        }
        return labels;
    }

    static void pick(String label) {
        int index = sheetItems().indexOf(label);
        assertTrue(label + " is not in " + sheetItems(), index >= 0);
        ((ViewGroup) dialog().findViewById(R.id.op_sheet_items)).getChildAt(index).performClick();
        settle();
    }

    static void answer(boolean yes) {
        assertNotNull("No question is open", dialog());
        dialog().findViewById(yes ? R.id.op_question_yes : R.id.op_question_no).performClick();
        settle();
    }

    Intent started() {
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }
}
