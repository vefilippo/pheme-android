package com.limelight;

import android.app.Activity;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.computers.ComputerManagerService;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.home.HomeScreen;
import com.limelight.home.HomeUpdates;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.kit.Device;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.Dialog;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.UiHelper;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * The home screen, and the first one of the app: the PCs, and the games of the selected one. This class is its life and
 * its tie to the service that watches the PCs; what is on it is in {@link HomeScreen}.
 */
public class PcView extends AppCompatActivity implements HomeUpdates {
    private static final String STATE_HOME = "home";

    // Null until the GL renderer is known
    private HomeScreen screen;
    /** What the screen saved. Null if there is nothing yet, and then the intent still has to be read. */
    private Bundle savedHome;
    private ComputerManagerBinder managerBinder;
    private boolean bound, polling, inForeground, stoppedBefore;
    /** Inside the service's startPolling(), which reports the PCs it has before it returns. */
    private boolean startingPolling;
    private float fontScale;
    /** The setting that this activity was made with. */
    private String language;
    /** This one is on its way out, and another one takes over what it was asked for. */
    private boolean replaced;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName className, IBinder binder) {
            if (binder == null) {
                return;
            }
            ComputerManagerBinder localBinder = (ComputerManagerBinder) binder;

            // Wait in a separate thread to avoid stalling the UI
            new Thread(() -> {
                localBinder.waitForReady();
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        managerBinder = localBinder;
                        startUpdates();
                    }
                });

                // Force a keypair to be generated early to avoid discovery delays
                new AndroidCryptoProvider(PcView.this).getClientCertificate();
            }).start();
        }

        @Override
        public void onServiceDisconnected(ComponentName className) {
            managerBinder = null;
            if (polling) {
                polling = false;
                screen.onUpdatesStopped();
            }
        }
    };

    /** The language belongs to the activity itself, so that no change of the device takes it away. */
    @Override
    protected void attachBaseContext(Context newBase) {
        language = PreferenceConfiguration.readPreferences(newBase).language;
        Configuration override = UiHelper.languageOverride(newBase);
        Device.addTvLook(newBase, override);
        applyOverrideConfiguration(override);
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        savedHome = savedInstanceState == null ? null : savedInstanceState.getBundle(STATE_HOME);
        fontScale = getResources().getConfiguration().fontScale;

        // Assume we're in the foreground when created to avoid a race
        // between binding to CMS and onResume()
        inForeground = true;

        // Create a GLSurfaceView to fetch GLRenderer unless we have
        // a cached result already.
        GlPreferences glPrefs = GlPreferences.readPreferences(this);
        if (!glPrefs.savedFingerprint.equals(Build.FINGERPRINT) || glPrefs.glRenderer.isEmpty()) {
            GLSurfaceView surfaceView = new GLSurfaceView(this);
            surfaceView.setRenderer(new GLSurfaceView.Renderer() {
                @Override
                public void onSurfaceCreated(GL10 gl10, EGLConfig eglConfig) {
                    // Save the GLRenderer string so we don't need to do this next time
                    glPrefs.glRenderer = gl10.glGetString(GL10.GL_RENDERER);
                    glPrefs.savedFingerprint = Build.FINGERPRINT;
                    glPrefs.writePreferences();

                    LimeLog.info("Fetched GL Renderer: " + glPrefs.glRenderer);

                    runOnUiThread(() -> completeOnCreate());
                }

                @Override
                public void onSurfaceChanged(GL10 gl10, int i, int i1) {
                }

                @Override
                public void onDrawFrame(GL10 gl10) {
                }
            });
            setContentView(surfaceView);
        } else {
            LimeLog.info("Cached GL Renderer: " + glPrefs.glRenderer);
            completeOnCreate();
        }

        com.limelight.phonekeyboard.PhoneKeyboardService.get(this).refresh();
    }

    private void completeOnCreate() {
        // The surface can be made again before it is gone
        if (screen != null || isDestroyed()) {
            return;
        }
        // Set default preferences if we've never been run
        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);

        screen = new HomeScreen(this, this);

        UiHelper.notifyNewRootView(this);
        if (Device.isTv(this)) {
            // The page has the whole of a TV's margins by itself
            findViewById(android.R.id.content).setPadding(0, 0, 0, 0);
        }

        // Allow floating expanded PiP overlays while browsing PCs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setShouldDockBigOverlays(false);
        }

        if (savedHome != null) {
            // What the intent asked for was done before, or is saved too
            screen.restore(savedHome);
        } else {
            screen.onIntent(getIntent());
        }

        // Bind to the computer manager service
        bound = bindService(new Intent(this, ComputerManagerService.class), serviceConnection, Service.BIND_AUTO_CREATE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // Without a screen, completeOnCreate() reads it
        savedHome = null;
        if (screen != null) {
            screen.onIntent(intent);
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // The page fits itself to a new size. Only text of another size has to be made again.
        if (newConfig.fontScale != fontScale) {
            fontScale = newConfig.fontScale;
            recreate();
        }
    }

    // Updates

    @Nullable
    @Override
    public ComputerManagerBinder binder() {
        return managerBinder;
    }

    @Override
    public void startUpdates() {
        // Only allow polling to start if we're bound to CMS, polling is not already running,
        // and our activity is in the foreground and stays.
        if (managerBinder == null || polling || !inForeground || replaced) {
            return;
        }
        polling = true;
        screen.onUpdatesStarting();
        if (startingPolling) {
            // Stopped and started again by a report: it goes on as it was
            return;
        }
        startingPolling = true;
        managerBinder.startPolling(screen::onComputerReported);
        startingPolling = false;
        if (polling) {
            screen.onUpdatesStarted();
        } else {
            managerBinder.stopPolling();
        }
    }

    @Override
    public void stopUpdates() {
        if (managerBinder == null || !polling) {
            return;
        }
        polling = false;
        screen.onUpdatesStopped();
        // The service goes on starting a thread for each PC after a report. If polling stopped meanwhile, those threads
        // would end but stay in its list, and it would never poll again. So startUpdates() stops it at the end.
        if (!startingPolling) {
            managerBinder.stopPolling();
        }
    }

    // Life

    @Override
    protected void onStart() {
        super.onStart();
        if (stoppedBefore && screen != null && !PreferenceConfiguration.readPreferences(this).language.equals(language)) {
            // Changed in the settings, or by another profile. An activity gets its language when it is made.
            // Android does it after this start is over. Until then nothing may begin here, such as a pairing.
            replaced = true;
            recreate();
        }
        if (screen != null) {
            screen.onStart(stoppedBefore);
        }
        stoppedBefore = false;
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Display a decoder crash notification if we've returned after a crash
        UiHelper.showDecoderCrashDialog(this);

        inForeground = true;
        if (screen != null) {
            screen.onResume();
        }
        startUpdates();
    }

    @Override
    protected void onPause() {
        super.onPause();

        inForeground = false;
        stopUpdates();
        if (screen != null) {
            screen.onPause();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();

        stoppedBefore = true;
        Dialog.closeDialogs(this);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        Bundle home = savedHome;
        if (screen != null) {
            home = new Bundle();
            screen.onSaveInstanceState(home);
        }
        if (home != null) {
            outState.putBundle(STATE_HOME, home);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        if (screen != null) {
            screen.onDestroy();
        }
        if (bound) {
            bound = false;
            unbindService(serviceConnection);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (screen != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            screen.onUserInput();
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (screen != null) {
            screen.onUserInput();
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == ShortcutHelper.REQUEST_CODE_EXPORT_ART_FILE) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                ShortcutHelper.writeArtFileToUri(this, uri);
            } else {
                // Clear the content if the user cancelled or if there was an error before this point
                ShortcutHelper.artFileContentToExport = null;
                // Show "File export cancelled." toast only if the user explicitly cancelled.
                if (resultCode == Activity.RESULT_CANCELED) {
                    ShortMessage.show(this, R.string.file_export_cancelled, false);
                }
            }
        }
    }
}
