package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class GameShortcutIconTest {
    @Test
    public void gameWithoutACover_getsTheAppsIcon() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        ShortcutManager launcher = activity.getSystemService(ShortcutManager.class);
        shadowOf(launcher).setIsRequestPinShortcutSupported(true);
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";

        assertTrue(new ShortcutHelper(activity).createPinnedGameShortcut(pc, new NvApp("Desktop", null, 1, false), null));
        ShortcutInfo shortcut = launcher.getPinnedShortcuts().get(0);
        Icon icon = ReflectionHelpers.callInstanceMethod(shortcut, "getIcon");
        assertEquals(R.mipmap.ic_launcher, icon.getResId());
    }
}
