package com.limelight.binding.input.virtual_controller.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.FrameLayout;

import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.virtual_controller.VirtualController;
import com.limelight.nvstream.NvConnection;
import com.limelight.ui.kit.Fit;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

/** What the on-screen gamepad and keys ask and say while the user arranges them. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class OnScreenControlsTest {
    private static final int[] STEPS = {R.string.configuration_mode_disable_enable_buttons, R.string.configuration_mode_move_buttons,
            R.string.configuration_mode_resize_buttons, R.string.configuration_mode_exiting};

    private Activity activity;
    private KeyBoardController keys;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.StreamTheme);
        controller.setup();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        keys = new KeyBoardController(mock(NvConnection.class), root, activity);
        ShadowLooper.idleMainLooper();
    }

    private static Button button(Object controller, String name) {
        return ReflectionHelpers.getField(controller, name);
    }

    private Dialog press(String button) {
        button(keys, button).performClick();
        ShadowLooper.idleMainLooper();
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private int visible() {
        int count = 0;
        for (View key : keys.getElements()) {
            count += key.getVisibility() == View.VISIBLE ? 1 : 0;
        }
        return count;
    }

    @Test
    public void eachStep_isSaid_andTheKeysButtonsAreThereInTheFirst() {
        VirtualController gamepad = new VirtualController(mock(ControllerHandler.class), new FrameLayout(activity), activity);
        for (Object controller : new Object[]{keys, gamepad}) {
            for (int step : STEPS) {
                button(controller, "buttonConfigure").performClick();
                assertEquals(activity.getString(step), ShadowToast.getTextOfLatestToast());
                if (controller == keys) {
                    int expected = step == STEPS[0] ? View.VISIBLE : View.GONE;
                    assertEquals(expected, button(keys, "buttonClearAll").getVisibility());
                    assertEquals(expected, button(keys, "buttonAddKeys").getVisibility());
                }
            }
        }
    }

    @Test
    public void clearAll_asksFirst_andBackIsNo() {
        button(keys, "buttonConfigure").performClick();
        int all = visible();
        assertTrue(all > 0);
        Dialog question = press("buttonClearAll");
        assertSame(question.findViewById(R.id.op_question_no), question.getCurrentFocus());
        question.onBackPressed();
        assertFalse(question.isShowing());
        assertEquals(all, visible());

        press("buttonClearAll").findViewById(R.id.op_question_yes).performClick();
        assertEquals(0, visible());
    }

    @Test
    public void addKeys_bringsAKeyBack_andTellsOfOneThatIsThere() {
        button(keys, "buttonConfigure").performClick();
        press("buttonClearAll").findViewById(R.id.op_question_yes).performClick();
        for (int expected : new int[]{R.string.keyboard_keys_added, R.string.keyboard_duplicates_skipped}) {
            Dialog list = press("buttonAddKeys");
            CheckedTextView first = (CheckedTextView) rows(list).getChildAt(0), second = (CheckedTextView) rows(list).getChildAt(1);
            assertSame(first, list.getCurrentFocus());
            first.performClick();
            assertTrue(first.isChecked());
            // Ticked by mistake
            second.performClick();
            second.performClick();
            assertFalse(second.isChecked());
            list.findViewById(R.id.op_input_done).performClick();
            ShadowLooper.idleMainLooper();
            assertFalse(list.isShowing());
            assertEquals(1, visible());
            assertEquals(activity.getString(expected, 1), ShadowToast.getTextOfLatestToast());
        }
    }

    @Test
    public void windows_fit() {
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                Fit.screen(screen, "it", font);
                setUp();
                String what = screen + " x" + font;
                Dialog question = press("buttonClearAll");
                Fit.check("clear " + what, question);
                question.dismiss();

                Dialog list = press("buttonAddKeys");
                Fit.check("keys " + what, list);
                assertTrue(rows(list).getChildCount() > 50);
                list.findViewById(R.id.op_input_cancel).performClick();
                assertFalse(list.isShowing());
            }
        }
    }

    private static ViewGroup rows(Dialog list) {
        return list.findViewById(R.id.op_input_fields);
    }
}
