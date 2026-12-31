package com.limelight.brand;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import com.limelight.LimeLog;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.utils.ShortcutHelper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class TvChannelLogoTest {
    /** The TV keeps a copy of the logo, so a PC's row made by an earlier version shows the old one until it is sent again. */
    @Test
    public void rowMadeByAnEarlierVersion_getsTheNewLogo() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        ShadowContentResolver.registerProviderInternal(TvContract.AUTHORITY, new OneChannel());
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        shadowOf(activity.getContentResolver()).registerOutputStream(TvContract.buildChannelLogoUri(7), sent);
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";

        new ShortcutHelper(activity).reportGameLaunched(pc, new NvApp("Desktop", "b", 1, false));

        Bitmap logo = BitmapFactory.decodeByteArray(sent.toByteArray(), 0, sent.size());
        assertNotNull("no logo was sent", logo);
        assertEquals(0xFF3B1F3A, logo.getPixel(0, 0));
    }

    /** Some TVs answer with no stream at all. A game must still start. */
    @Test
    public void tvThatTakesNoLogo_isNoProblem() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        OneChannel tv = Robolectric.buildContentProvider(OneChannel.class).create(TvContract.AUTHORITY).get();
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";

        new ShortcutHelper(activity).reportGameLaunched(pc, new NvApp("Desktop", "b", 1, false));
        assertTrue("the logo was never offered", tv.asked);
    }

    /** Whatever the TV refuses, and however: the stream starts, and the log doesn't say whose PC it is. */
    @Test
    public void tvThatRefuses_isNoProblem() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        OneChannel tv = Robolectric.buildContentProvider(OneChannel.class).create(TvContract.AUTHORITY).get();
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";
        String log = logOf(() -> {
            for (String refused : new String[]{"query", "update", "openFile", "insert", "delete"}) {
                tv.refuses = refused;
                tv.refusals = 0;
                // Without a row of this PC it is made
                tv.known = !refused.equals("insert");
                // A game taken off the row by hand is deleted and sent again
                tv.program = refused.equals("delete") ? 0 : null;
                tv.insertions = 0;
                new ShortcutHelper(activity).reportGameLaunched(pc, new NvApp("Desktop", "b", 1, false));
                assertTrue(refused + " was never asked", tv.refusals > 0);
                if (refused.equals("delete")) assertEquals("the game wasn't sent again", 1, tv.insertions);
            }
        });
        assertTrue(log, log.contains("SecurityException"));
        assertFalse(log, log.contains("Living-room"));
    }

    /** It happens in the background, where an error would end the app, and the launcher's shortcuts come after it. */
    @Test
    public void tvThatRefusesADeletion_isNoProblem() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        OneChannel tv = Robolectric.buildContentProvider(OneChannel.class).create(TvContract.AUTHORITY).get();
        tv.program = 1;
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";
        NvApp game = new NvApp("Desktop", "b", 1, false);
        ShortcutManager shortcuts = activity.getSystemService(ShortcutManager.class);

        String log = logOf(() -> {
            for (String refused : new String[]{"query", "delete"}) {
                for (boolean wholePc : new boolean[]{false, true}) {
                    shortcuts.enableShortcuts(Arrays.asList("a", "a1"));
                    assertTrue(isOn(activity, "a"));
                    assertTrue(isOn(activity, "a1"));
                    tv.refuses = refused;
                    tv.refusals = 0;
                    if (wholePc) new ShortcutHelper(activity).disableComputerShortcut(pc, "Gone");
                    else new ShortcutHelper(activity).disableAppShortcut(pc, game, "Gone");
                    assertEquals(refused, 1, tv.refusals);
                    assertEquals(refused, !wholePc, isOn(activity, "a"));
                    assertFalse(refused, isOn(activity, "a1"));
                }
            }
        });
        assertTrue(log, log.contains("SecurityException"));
        assertFalse(log, log.contains("Living-room"));
    }

    /** Pins it. As on a device, one that was switched off can't be pinned. */
    private static boolean isOn(Activity activity, String id) {
        ShortcutInfo shortcut = new ShortcutInfo.Builder(activity, id).setShortLabel(id).setIntent(new Intent(Intent.ACTION_VIEW)).build();
        try {
            return activity.getSystemService(ShortcutManager.class).requestPinShortcut(shortcut, null);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String logOf(Runnable work) {
        StringBuilder log = new StringBuilder();
        Handler reader = new Handler() {
            @Override public void publish(LogRecord record) { log.append(record.getMessage()).append(record.getThrown()).append('\n'); }
            @Override public void flush() {}
            @Override public void close() {}
        };
        Logger logger = Logger.getLogger(LimeLog.class.getName());
        logger.addHandler(reader);
        try {
            work.run();
        } finally {
            logger.removeHandler(reader);
        }
        return log.toString();
    }

    public static class OneChannel extends ContentProvider {
        boolean asked, known = true;
        String refuses;
        int refusals, insertions;
        /** If the game is on the row: whether it is shown there. */
        Integer program;

        private void maybeRefuse(String call) {
            if (call.equals(refuses)) {
                refusals++;
                throw new SecurityException("Not for Living-room PC");
            }
        }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) {
            asked = true;
            maybeRefuse("openFile");
            return null;
        }
        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
            maybeRefuse("query");
            MatrixCursor cursor = new MatrixCursor(columns);
            if (known && uri.equals(TvContract.Channels.CONTENT_URI)) cursor.addRow(new Object[]{7L, "a"});
            if (program != null && !uri.equals(TvContract.Channels.CONTENT_URI)) cursor.addRow(new Object[]{9L, "1", program});
            return cursor;
        }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) { insertions++; maybeRefuse("insert"); return null; }
        @Override public int delete(Uri uri, String where, String[] args) { maybeRefuse("delete"); return 0; }
        @Override public int update(Uri uri, ContentValues values, String where, String[] args) { maybeRefuse("update"); return 1; }
    }
}
