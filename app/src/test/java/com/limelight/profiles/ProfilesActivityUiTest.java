package com.limelight.profiles;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.ProfilesActivity;
import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.ui.kit.Fit;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.UUID;

import static org.junit.Assert.*;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
public class ProfilesActivityUiTest {
    private Context context;
    private ProfilesManager pm;

    @BeforeClass
    public static void suppressLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        ProfilesManager.instance = null;
        pm = ProfilesManager.getInstance();
        pm.load(context);
    }

    private ProfilesActivity open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        ProfilesActivity activity = Robolectric.buildActivity(ProfilesActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        return activity;
    }

    private SettingsProfile add(String name) {
        SettingsProfile profile = new SettingsProfile(UUID.randomUUID(), name, System.currentTimeMillis(), System.currentTimeMillis(), null);
        pm.add(profile);
        return profile;
    }

    private static View row(ProfilesActivity activity, int position) {
        ShadowLooper.idleMainLooper();
        return ((RecyclerView) activity.findViewById(R.id.profilesRecyclerView)).findViewHolderForAdapterPosition(position).itemView;
    }

    private static String text(View row, int id) {
        return ((TextView) row.findViewById(id)).getText().toString();
    }

    /** OK on the profile, then on the action. */
    private static void pick(ProfilesActivity activity, int position, int action) {
        row(activity, position).performClick();
        ShadowLooper.idleMainLooper();
        ((ViewGroup) ShadowDialog.getLatestDialog().findViewById(R.id.op_sheet_items)).getChildAt(action).performClick();
        ShadowLooper.idleMainLooper();
    }

    private static final int USE = 0, EDIT = 1, DELETE = 2;

    @Test
    public void newProfile_opensTheEditor() {
        ProfilesActivity activity = open();
        activity.findViewById(R.id.op_profiles_new).performClick();
        Intent next = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals("com.limelight.EditProfileActivity", next.getComponent().getClassName());
        assertNull(next.getStringExtra("profileUuid"));
    }

    @Test
    public void edit_opensTheEditorWithThatProfile() {
        add("One");
        SettingsProfile two = add("Two");
        ProfilesActivity activity = open();
        pick(activity, 1, EDIT);
        Intent next = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals("com.limelight.EditProfileActivity", next.getComponent().getClassName());
        assertEquals(two.getUuid().toString(), next.getStringExtra("profileUuid"));
    }

    @Test
    public void use_changesTheProfile_andEndsIt_theFocusStays() {
        pm.setActive(add("One").getUuid());
        SettingsProfile two = add("Two");
        ProfilesActivity activity = open();
        assertTrue(text(row(activity, 0), R.id.profileTimestamp).startsWith("In use"));
        assertTrue(text(row(activity, 1), R.id.profileTimestamp).startsWith("Changed"));

        row(activity, 1).requestFocus();
        pick(activity, 1, USE);
        assertEquals(two.getUuid(), pm.getActive().getUuid());
        assertEquals("Two is in use", ShadowToast.getTextOfLatestToast());
        assertTrue(text(row(activity, 1), R.id.profileTimestamp).startsWith("In use"));
        assertTrue(text(row(activity, 0), R.id.profileTimestamp).startsWith("Changed"));
        assertTrue("The focus has moved", row(activity, 1).isFocused());

        pick(activity, 1, USE);
        assertNull(pm.getActive());
        assertEquals("The general settings are in use", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void delete_asksFirst_startingOnNo() {
        add("ToDelete");
        ProfilesActivity activity = open();
        row(activity, 0).requestFocus();
        pick(activity, 0, DELETE);
        Dialog question = ShadowDialog.getLatestDialog();
        assertEquals("Delete ToDelete?", ((TextView) question.findViewById(R.id.op_question_title)).getText().toString());
        assertSame(question.findViewById(R.id.op_question_no), question.getCurrentFocus());
        question.onBackPressed();
        assertEquals(1, pm.getProfiles().size());

        pick(activity, 0, DELETE);
        ShadowDialog.getLatestDialog().findViewById(R.id.op_question_yes).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(pm.getProfiles().isEmpty());
        assertEquals(View.GONE, activity.findViewById(R.id.profilesRecyclerView).getVisibility());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.emptyState).getVisibility());
        assertTrue("The arrow keys have nowhere to start", activity.findViewById(R.id.op_profiles_new).isFocused());
    }

    @Test
    public void fitsEveryScreen() {
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                String what = "Profiles " + screen + " x" + font;
                Fit.screen(screen, "it", font);
                ProfilesManager.instance = null;
                pm = ProfilesManager.getInstance();
                Fit.check(what, open().findViewById(android.R.id.content));
                pm.setActive(add(Fit.LONG_NAME).getUuid());
                add("Salotto");
                ProfilesActivity activity = open();
                Fit.check(what, activity.findViewById(android.R.id.content), R.id.profileName);
                assertTrue(activity.findViewById(R.id.profilesRecyclerView).getHeight() >= 90 * activity.getResources().getDisplayMetrics().density);
            }
        }
    }
}
