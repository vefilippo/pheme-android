package com.limelight.preferences;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.media.MediaCodecInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Range;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.preference.CheckBoxPreference;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.Gson;
import com.limelight.BuildConfig;
import com.limelight.DebugInfoActivity;
import com.limelight.GameMenu;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.binding.audio.MicrophoneCaptureManager;
import com.limelight.binding.audio.usb.UsbAudioManager;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardControllerConfigurationLoader;
import com.limelight.binding.video.MediaCodecHelper;
import com.limelight.phonekeyboard.PairedPhonesDialog;
import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.Question;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.Dialog;
import com.limelight.utils.FileUriUtils;
import com.limelight.utils.PerformanceDataTracker;
import com.limelight.utils.UiHelper;
import com.limelight.voicetyping.TranscriptionResult;
import com.limelight.voicetyping.VoiceTypingConfig;
import com.limelight.voicetyping.VoiceTypingHttp;
import com.limelight.voicetyping.WhisperClient;
import com.limelight.voicetyping.WhisperDiscovery;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import okhttp3.OkHttpClient;

/**
 * The settings: groups, their rows, and what each row does. All rows are in one flat screen, and only those of the group
 * that is shown are visible. {@link SettingsPage} arranges them and looks after the focus. The profile editor
 * extends this with a store of its own, so anything a row changes goes through {@link #getPrefs()}.
 *
 * <p>Android makes this again by itself after it closed the app, so it needs its empty constructor.
 */
public class SettingsFragment extends PreferenceFragmentCompat implements SettingsPage.Listener {
    private static final int READ_REQUEST_CODE = 1001;
    private static final int READ_REQUEST_SPECIAL_CODE = 1002;
    private static final int RECORD_AUDIO_PERMISSION_REQUEST_CODE = 1003;

    private static final String TEXT_REQUEST = "settings_text";
    private static final String STATE_GROUP = "settings_group";
    private static final String STATE_OPENED = "settings_opened";
    private static final String STATE_ROW = "settings_row";
    private static final String STATE_PENDING_MICROPHONE = "settings_pending_microphone";

    /** From this width groups and rows are side by side. */
    private static final int WIDE_DP = 600;

    // Android 9 has no Display.getCutout(): the activity puts it here once it has a window
    static DisplayCutout displayCutoutP;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<SettingsGroups, List<Preference>> rowsOf = new EnumMap<>(SettingsGroups.class);
    private SettingsGroups group;
    private SettingsPage page;
    private SettingsRows rows;
    private final OnBackPressedCallback backToGroups = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            page.closeRows();
        }
    };

    private int nativeResolutionStartIndex = Integer.MAX_VALUE;
    private boolean nativeFramerateShown = false;

    private MicrophoneCaptureManager microphoneCaptureManager;
    /** Main thread only; preview start/stop run on it in order. */
    private ExecutorService microphonePreviewExecutor;
    private final Handler microphonePreviewHandler = new Handler(Looper.getMainLooper());
    private CheckBoxPreference microphoneEnablePreference;
    private ListPreference microphoneDevicePreference;
    private MicrophonePreviewPreference microphonePreviewPreference;
    private boolean pendingMicrophoneEnableAfterPermission;

    public SettingsFragment() {}

    /** Where this screen's settings are kept. */
    protected SharedPreferences getPrefs() {
        return getPreferenceManager().getSharedPreferences();
    }

    protected CharSequence getPageTitle() {
        return getString(R.string.settings_title);
    }

    // The screen

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pendingMicrophoneEnableAfterPermission = state.getBoolean(STATE_PENDING_MICROPHONE);
        }
        requireActivity().getOnBackPressedDispatcher().addCallback(this, backToGroups);
        getParentFragmentManager().setFragmentResultListener(TEXT_REQUEST, this, (request, result) -> {
            EditTextPreference row = findPreference(result.getString(TextInputDialog.KEY, ""));
            if (row != null) {
                acceptText(row, result.getString(TextInputDialog.TEXT, ""));
            }
        });
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        View list = super.onCreateView(inflater, container, state);
        page = (SettingsPage) inflater.inflate(R.layout.op_settings, container, false);
        ((ViewGroup) page.findViewById(R.id.op_settings_rows)).addView(list,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return page;
    }

    @NonNull
    @Override
    public RecyclerView onCreateRecyclerView(@NonNull LayoutInflater inflater, @NonNull ViewGroup parent, @Nullable Bundle state) {
        RecyclerView list = super.onCreateRecyclerView(inflater, parent, state);
        int room = getResources().getDimensionPixelSize(R.dimen.op_focus_room);
        // What has the focus stays out of the edge that a TV may cut off
        list.setPadding(room, room, room, getResources().getDimensionPixelSize(R.dimen.op_margin_vertical));
        list.setClipToPadding(false);
        list.setClipChildren(false);
        list.setItemAnimator(null);
        list.setFocusable(false);
        // It would lie on the rows
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        return list;
    }

    @NonNull
    @Override
    public RecyclerView.LayoutManager onCreateLayoutManager() {
        return new SettingsRows.Layout(requireContext());
    }

    @NonNull
    @Override
    protected RecyclerView.Adapter<?> onCreateAdapter(@NonNull PreferenceScreen screen) {
        rows = new SettingsRows(screen);
        return rows;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        setDivider(null);
        setDividerHeight(0);

        List<SettingsGroups> shown = new ArrayList<>();
        for (SettingsGroups each : SettingsGroups.values()) {
            if (!rowsOf.get(each).isEmpty()) {
                shown.add(each);
            }
        }
        page.setUp(shown, group, getListView(), rows, this);
        page.setTitle(getPageTitle());
        page.setWide(isWide(getResources().getConfiguration()));
        if (state != null) {
            page.restore(state.getBoolean(STATE_OPENED), state.getString(STATE_ROW));
        }
    }

    private static boolean isWide(Configuration config) {
        return config.screenWidthDp >= WIDE_DP;
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (page != null) {
            page.setWide(isWide(newConfig));
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_GROUP, group.name());
        out.putBoolean(STATE_PENDING_MICROPHONE, pendingMicrophoneEnableAfterPermission);
        if (page != null) {
            out.putBoolean(STATE_OPENED, page.isOpened());
            out.putString(STATE_ROW, page.getLastRow());
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        page = null;
        rows = null;
    }

    @Override
    public void onGroupShown(SettingsGroups shown) {
        group = shown;
        for (SettingsGroups each : SettingsGroups.values()) {
            for (Preference row : rowsOf.get(each)) {
                row.setVisible(each == shown);
            }
        }
    }

    @Override
    public void onPlaceChanged() {
        backToGroups.setEnabled(page != null && page.canGoBack());
    }

    // The rows

    @Override
    public void onCreatePreferences(Bundle state, String rootKey) {
        setPreferencesFromResource(R.xml.preferences, null);

        Vibrator vibrator = (Vibrator) requireContext().getSystemService(Context.VIBRATOR_SERVICE);
        Set<String> hidden = SettingsConditions.hidden(Build.VERSION.SDK_INT,
                requireContext().getPackageManager()::hasSystemFeature,
                vibrator.hasVibrator(),
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator.hasAmplitudeControl(),
                showsHdr10(getDisplay()));
        hidden.addAll(hiddenRows());
        for (String key : hidden) {
            Preference row = findPreference(key);
            if (row != null) {
                getPreferenceScreen().removePreference(row);
            }
        }
        for (SettingsGroups each : SettingsGroups.values()) {
            List<Preference> present = new ArrayList<>();
            for (String key : each.keys) {
                Preference row = findPreference(key);
                if (row != null) {
                    SettingsRows.dress(row);
                    present.add(row);
                }
            }
            rowsOf.put(each, present);
        }

        initializeMicrophonePreferences(getPreferenceScreen());
        // It may have taken one away
        for (List<Preference> present : rowsOf.values()) {
            for (Iterator<Preference> i = present.iterator(); i.hasNext(); ) {
                if (i.next().getParent() == null) {
                    i.remove();
                }
            }
        }
        limitHdr();
        fillPictureLists();
        listen();

        SettingsGroups wanted = null;
        if (state != null) {
            for (SettingsGroups each : SettingsGroups.values()) {
                if (each.name().equals(state.getString(STATE_GROUP))) {
                    wanted = each;
                }
            }
        }
        for (SettingsGroups each : SettingsGroups.values()) {
            if (wanted == null || rowsOf.get(wanted).isEmpty()) {
                wanted = each;
            }
        }
        onGroupShown(wanted);
    }

    /** Rows that this screen leaves out, on top of what the device can't do. */
    protected List<String> hiddenRows() {
        return new ArrayList<>();
    }

    private Display getDisplay() {
        return requireActivity().getWindowManager().getDefaultDisplay();
    }

    private static boolean showsHdr10(Display display) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false;
        }
        // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
        Display.HdrCapabilities hdrCaps = display.getHdrCapabilities();
        if (hdrCaps != null) {
            for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                    return true;
                }
            }
        }
        return false;
    }

    private void limitHdr() {
        CheckBoxPreference hdr = findPreference("checkbox_enable_hdr");
        if (hdr != null && PreferenceConfiguration.isShieldAtvFirmwareWithBrokenHdr()) {
            LimeLog.info("Disabling HDR toggle on old broken SHIELD TV firmware");
            hdr.setEnabled(false);
            hdr.setChecked(false);
            hdr.setSummary(R.string.settings_hdr_old_shield);
        }
    }

    /** Runs once the change that is being reported has been stored. */
    private void afterChange(Runnable then) {
        main.post(() -> {
            if (isAdded()) {
                then.run();
            }
        });
    }

    private void setValue(String preferenceKey, String value) {
        ListPreference pref = (ListPreference) findPreference(preferenceKey);

        pref.setValue(value);
    }

    private void appendPreferenceEntry(ListPreference pref, String newEntryName, String newEntryValue) {
        CharSequence[] newEntries = Arrays.copyOf(pref.getEntries(), pref.getEntries().length + 1);
        CharSequence[] newValues = Arrays.copyOf(pref.getEntryValues(), pref.getEntryValues().length + 1);

        // Add the new option
        newEntries[newEntries.length - 1] = newEntryName;
        newValues[newValues.length - 1] = newEntryValue;

        pref.setEntries(newEntries);
        pref.setEntryValues(newValues);
    }

    private void addNativeResolutionEntry(int nativeWidth, int nativeHeight, boolean insetsRemoved, boolean portrait, boolean is_custom) {
        ListPreference pref = (ListPreference) findPreference(PreferenceConfiguration.RESOLUTION_PREF_STRING);

        String newName;

        if (insetsRemoved) {
            newName = getResources().getString(R.string.resolution_prefix_native_fullscreen);
        }
        else {
            newName = is_custom ? getResources().getString(R.string.resolution_prefix_custom) : getResources().getString(R.string.resolution_prefix_native);
        }

        if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
            if (portrait) {
                newName += " " + getResources().getString(R.string.resolution_prefix_native_portrait);
            }
            else {
                newName += " " + getResources().getString(R.string.resolution_prefix_native_landscape);
            }
        }

        newName += " ("+nativeWidth+"x"+nativeHeight+")";

        String newValue = nativeWidth+"x"+nativeHeight;

        // Check if the native resolution is already present
        for (CharSequence value : pref.getEntryValues()) {
            if (newValue.equals(value.toString())) {
                // It is present in the default list, so don't add it again
                return;
            }
        }

        if (pref.getEntryValues().length < nativeResolutionStartIndex) {
            nativeResolutionStartIndex = pref.getEntryValues().length;
        }
        appendPreferenceEntry(pref, newName, newValue);
    }

    private void addNativeResolutionEntries(int nativeWidth, int nativeHeight, boolean insetsRemoved, boolean is_custom) {
        if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
            addNativeResolutionEntry(nativeHeight, nativeWidth, insetsRemoved, true, is_custom);
        }
        addNativeResolutionEntry(nativeWidth, nativeHeight, insetsRemoved, false, is_custom);
    }

    private void addNativeFrameRateEntry(float framerate, boolean is_custom) {
        if (!is_custom) {
            framerate = Math.round(framerate);
            if (framerate == 0) {
                return;
            }
        }

        ListPreference pref = (ListPreference) findPreference(PreferenceConfiguration.FPS_PREF_STRING);
        String fpsValue = is_custom ? Float.toString(framerate) : Integer.toString(Math.round(framerate));
        String fpsName = (is_custom ? getResources().getString(R.string.resolution_prefix_custom) : getResources().getString(R.string.resolution_prefix_native)) +
                " (" + fpsValue + " " + getResources().getString(R.string.fps_suffix_fps) + ")";

        // Check if the native frame rate is already present
        for (CharSequence value : pref.getEntryValues()) {
            if (fpsValue.equals(value.toString())) {
                // It is present in the default list, so don't add it again
                nativeFramerateShown = false;
                return;
            }
        }

        appendPreferenceEntry(pref, fpsName, fpsValue);
        nativeFramerateShown = true;
    }

    private void removeValue(String preferenceKey, String value, Runnable onMatched) {
        int matchingCount = 0;

        ListPreference pref = (ListPreference) findPreference(preferenceKey);

        // Count the number of matching entries we'll be removing
        for (CharSequence seq : pref.getEntryValues()) {
            if (seq.toString().equalsIgnoreCase(value)) {
                matchingCount++;
            }
        }

        // Create the new arrays
        CharSequence[] entries = new CharSequence[pref.getEntries().length-matchingCount];
        CharSequence[] entryValues = new CharSequence[pref.getEntryValues().length-matchingCount];
        int outIndex = 0;
        for (int i = 0; i < pref.getEntryValues().length; i++) {
            if (pref.getEntryValues()[i].toString().equalsIgnoreCase(value)) {
                // Skip matching values
                continue;
            }

            entries[outIndex] = pref.getEntries()[i];
            entryValues[outIndex] = pref.getEntryValues()[i];
            outIndex++;
        }

        if (pref.getValue().equalsIgnoreCase(value)) {
            onMatched.run();
        }

        // Update the preference with the new list
        pref.setEntries(entries);
        pref.setEntryValues(entryValues);
    }

    private void resetBitrateToDefault(SharedPreferences prefs, String res, String fps) {
        if (res == null) {
            res = prefs.getString(PreferenceConfiguration.RESOLUTION_PREF_STRING, PreferenceConfiguration.DEFAULT_RESOLUTION);
        }
        if (fps == null) {
            fps = prefs.getString(PreferenceConfiguration.FPS_PREF_STRING, PreferenceConfiguration.DEFAULT_FPS);
        }

        prefs.edit()
                .putInt(PreferenceConfiguration.BITRATE_PREF_STRING,
                        PreferenceConfiguration.getDefaultBitrate(res, fps))
                .apply();
        showNewBitrate();
    }

    /**
     * Fills the lists of resolutions and frame rates with what this device can show and what was added by hand. Does it
     * again when that changes, without making the rows again, so the focus stays where it is.
     */
    void fillPictureLists() {
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(requireContext(), getPrefs());
        ListPreference resolutions = findPreference(PreferenceConfiguration.RESOLUTION_PREF_STRING);
        resolutions.setEntries(R.array.resolution_names);
        resolutions.setEntryValues(R.array.resolution_values);
        ListPreference frameRates = findPreference(PreferenceConfiguration.FPS_PREF_STRING);
        frameRates.setEntries(R.array.fps_names);
        frameRates.setEntryValues(R.array.fps_values);
        nativeResolutionStartIndex = Integer.MAX_VALUE;
        nativeFramerateShown = false;

        // Check custom resolution
        String customResStr = config.customResolution;
        if(customResStr != null && !customResStr.isEmpty()){
            String[] resolutionSegments = customResStr.split("x");
            if(resolutionSegments.length == 2){
                try {
                    addNativeResolutionEntries(Integer.parseInt(resolutionSegments[0]), Integer.parseInt(resolutionSegments[1]), false, true);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        // Check custom refresh rate
        String customRefreshRateStr = config.customRefreshRate;
        if (customRefreshRateStr != null && !customRefreshRateStr.isEmpty()) {
            try {
                float customRefreshRateValue = Float.parseFloat(customRefreshRateStr);
                if (customRefreshRateValue > 0) {
                    addNativeFrameRateEntry(customRefreshRateValue, true);
                }
            } catch (NumberFormatException e) {
                getPrefs().edit().remove(PreferenceConfiguration.CUSTOM_REFRESH_RATE_PREF_STRING).apply();
            }
        }

        Display display = getDisplay();
        float maxSupportedFps = display.getRefreshRate();

        // Hide non-supported resolution/FPS combinations
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int maxSupportedResW = 0;

            // Add a native resolution with any insets included for users that don't want content
            // behind the notch of their display
            boolean hasInsets = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                DisplayCutout cutout;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Use the much nicer Display.getCutout() API on Android 10+
                    cutout = display.getCutout();
                }
                else {
                    // Android 9 only
                    cutout = displayCutoutP;
                }

                if (cutout != null) {
                    int widthInsets = cutout.getSafeInsetLeft() + cutout.getSafeInsetRight();
                    int heightInsets = cutout.getSafeInsetBottom() + cutout.getSafeInsetTop();

                    if (widthInsets != 0 || heightInsets != 0) {
                        DisplayMetrics metrics = new DisplayMetrics();
                        display.getRealMetrics(metrics);

                        int width = Math.max(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);
                        int height = Math.min(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);

                        addNativeResolutionEntries(width, height, false, false);
                        hasInsets = true;
                    }
                }
            }

            // Always allow resolutions that are smaller or equal to the active
            // display resolution because decoders can report total non-sense to us.
            // For example, a p201 device reports:
            // AVC Decoder: OMX.amlogic.avc.decoder.awesome
            // HEVC Decoder: OMX.amlogic.hevc.decoder.awesome
            // AVC supported width range: 64 - 384
            // HEVC supported width range: 64 - 544
            for (Display.Mode candidate : display.getSupportedModes()) {
                // Some devices report their dimensions in the portrait orientation
                // where height > width. Normalize these to the conventional width > height
                // arrangement before we process them.

                int width = Math.max(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());
                int height = Math.min(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());

                // Some TVs report strange values here, so let's avoid native resolutions on a TV
                // unless they report greater than 4K resolutions.
                if (!requireActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
                        (width > 3840 || height > 2160)) {
                    addNativeResolutionEntries(width, height, hasInsets, false);
                }

                if ((width >= 3840 || height >= 2160) && maxSupportedResW < 3840) {
                    maxSupportedResW = 3840;
                }
                else if ((width >= 2560 || height >= 1440) && maxSupportedResW < 2560) {
                    maxSupportedResW = 2560;
                }
                else if ((width >= 1920 || height >= 1080) && maxSupportedResW < 1920) {
                    maxSupportedResW = 1920;
                }

                if (candidate.getRefreshRate() > maxSupportedFps) {
                    maxSupportedFps = candidate.getRefreshRate();
                }
            }

            // This must be called to do runtime initialization before calling functions that evaluate
            // decoder lists.
            MediaCodecHelper.initialize(getContext(), GlPreferences.readPreferences(requireContext()).glRenderer);

            MediaCodecInfo avcDecoder = MediaCodecHelper.findProbableSafeDecoder("video/avc", -1);
            MediaCodecInfo hevcDecoder = MediaCodecHelper.findProbableSafeDecoder("video/hevc", -1);

            if (avcDecoder != null) {
                Range<Integer> avcWidthRange = avcDecoder.getCapabilitiesForType("video/avc").getVideoCapabilities().getSupportedWidths();

                LimeLog.info("AVC supported width range: "+avcWidthRange.getLower()+" - "+avcWidthRange.getUpper());

                // If 720p is not reported as supported, ignore all results from this API
                if (avcWidthRange.contains(1280)) {
                    if (avcWidthRange.contains(3840) && maxSupportedResW < 3840) {
                        maxSupportedResW = 3840;
                    }
                    else if (avcWidthRange.contains(1920) && maxSupportedResW < 1920) {
                        maxSupportedResW = 1920;
                    }
                    else if (maxSupportedResW < 1280) {
                        maxSupportedResW = 1280;
                    }
                }
            }

            if (hevcDecoder != null) {
                Range<Integer> hevcWidthRange = hevcDecoder.getCapabilitiesForType("video/hevc").getVideoCapabilities().getSupportedWidths();

                LimeLog.info("HEVC supported width range: "+hevcWidthRange.getLower()+" - "+hevcWidthRange.getUpper());

                // If 720p is not reported as supported, ignore all results from this API
                if (hevcWidthRange.contains(1280)) {
                    if (hevcWidthRange.contains(3840) && maxSupportedResW < 3840) {
                        maxSupportedResW = 3840;
                    }
                    else if (hevcWidthRange.contains(1920) && maxSupportedResW < 1920) {
                        maxSupportedResW = 1920;
                    }
                    else if (maxSupportedResW < 1280) {
                        maxSupportedResW = 1280;
                    }
                }
            }

            LimeLog.info("Maximum resolution slot: "+maxSupportedResW);

            if (maxSupportedResW != 0) {
                if (maxSupportedResW < 3840) {
                    // 4K is unsupported
                    removeEntryFromListAndSetValue(PreferenceConfiguration.RESOLUTION_PREF_STRING, PreferenceConfiguration.RES_4K, PreferenceConfiguration.RES_1440P);
                }
                if (maxSupportedResW < 2560) {
                    // 1440p is unsupported
                    removeEntryFromListAndSetValue(PreferenceConfiguration.RESOLUTION_PREF_STRING, PreferenceConfiguration.RES_1440P, PreferenceConfiguration.RES_1080P);
                }
                if (maxSupportedResW < 1920) {
                    // 1080p is unsupported
                    removeEntryFromListAndSetValue(PreferenceConfiguration.RESOLUTION_PREF_STRING, PreferenceConfiguration.RES_1080P, PreferenceConfiguration.RES_720P);
                }
                // Never remove 720p
            }
        }
        else {
            // We can get the true metrics via the getRealMetrics() function (unlike the lies
            // that getWidth() and getHeight() tell to us).
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            int width = Math.max(metrics.widthPixels, metrics.heightPixels);
            int height = Math.min(metrics.widthPixels, metrics.heightPixels);
            addNativeResolutionEntries(width, height, false, false);
        }

        if (!unlocksFrameRates(config)) {
            // We give some extra room in case the FPS is rounded down
            if (maxSupportedFps < 118) {
                removeEntryFromListAndSetValue(PreferenceConfiguration.FPS_PREF_STRING, "120", "90");
            }
            if (maxSupportedFps < 88) {
                // 1080p is unsupported
                removeEntryFromListAndSetValue(PreferenceConfiguration.FPS_PREF_STRING, "90", "60");
            }
            // Never remove 30 FPS or 60 FPS
        }
        addNativeFrameRateEntry(maxSupportedFps, false);

        if (rows != null) {
            rows.onPreferenceChange(resolutions);
            rows.onPreferenceChange(frameRates);
        }
    }

    /**
     * Whether frame rates above the screen's are allowed. Here an active profile can allow them too, or opening this
     * screen would take such a frame rate out of the global settings.
     */
    protected boolean unlocksFrameRates(PreferenceConfiguration own) {
        return own.unlockFps || PreferenceConfiguration.readPreferences(requireContext()).unlockFps;
    }

    private void onClick(String key, Runnable action) {
        Preference row = findPreference(key);
        if (row != null) {
            row.setOnPreferenceClickListener(preference -> {
                action.run();
                return true;
            });
        }
    }

    private void onChange(String key, Preference.OnPreferenceChangeListener listener) {
        Preference row = findPreference(key);
        if (row != null) {
            row.setOnPreferenceChangeListener(listener);
        }
    }

    private void toast(int text) {
        ShortMessage.show(requireContext(), text, false);
    }

    private void listen() {
        // Android L introduces the drop duplicate behavior of releaseOutputBuffer()
        // that the unlock FPS option relies on to not massively increase latency.
        onChange(PreferenceConfiguration.UNLOCK_FPS_STRING, (preference, newValue) -> {
            afterChange(this::fillPictureLists);
            return true;
        });

        // Resolution and frame rate set the bitrate that suits them
        onChange(PreferenceConfiguration.RESOLUTION_PREF_STRING, (preference, newValue) -> {
            String valueStr = (String) newValue;

            // Detect if this value is the native resolution option
            CharSequence[] values = ((ListPreference) preference).getEntryValues();
            boolean isNativeRes = true;
            for (int i = 0; i < values.length; i++) {
                // Look for a match prior to the start of the native resolution entries
                if (valueStr.equals(values[i].toString()) && i < nativeResolutionStartIndex) {
                    isNativeRes = false;
                    break;
                }
            }

            // If this is native resolution, show the warning dialog
            if (isNativeRes) {
                Dialog.displayDialog(getActivity(), getString(R.string.title_native_res_dialog),
                        getString(R.string.text_native_res_dialog), false);
            }
            resetBitrateToDefault(getPrefs(), valueStr, null);
            return true;
        });
        onChange(PreferenceConfiguration.FPS_PREF_STRING, (preference, newValue) -> {
            // If this is native frame rate, show the warning dialog
            CharSequence[] values = ((ListPreference) preference).getEntryValues();
            if (nativeFramerateShown && values[values.length - 1].toString().equals(newValue.toString())) {
                Dialog.displayDialog(getActivity(), getString(R.string.title_native_fps_dialog),
                        getString(R.string.text_native_res_dialog), false);
            }
            resetBitrateToDefault(getPrefs(), null, (String) newValue);
            return true;
        });

        onChange("checkbox_enable_perf_logging", (preference, newValue) -> {
            if (!(Boolean) newValue) {
                new PerformanceDataTracker().clearLogs(preference.getContext());
            }
            return true;
        });
        onChange("list_languages", (preference, newValue) -> {
            afterChange(() -> ((SettingsScreen) requireActivity()).onLanguagePicked());
            return true;
        });

        onChange(PreferenceConfiguration.CUSTOM_BITRATE_PREF_STRING, (preference, newValue) -> {
            String value = (String) newValue;
            if (TextUtils.isEmpty(value)) {
                toast(R.string.pref_enter_value_0_9999);
                return false;
            }
            try {
                int bitrate = (int) (Float.parseFloat(value) * 1000);
                getPrefs().edit().putInt(PreferenceConfiguration.BITRATE_PREF_STRING, bitrate).apply();
            } catch (NumberFormatException e) {
                toast(R.string.pref_enter_value_0_9999);
                return false;
            }
            showNewBitrate();
            toast(R.string.pref_set_success);
            return true;
        });
        onChange(PreferenceConfiguration.CUSTOM_RESOLUTION_PREF_STRING, (preference, newValue) -> {
            String value = (String) newValue;
            if (TextUtils.isEmpty(value)) {
                toast(R.string.pref_resolution_format);
                return false;
            }
            // Verify format: [width]x[height]
            String[] segments = value.split("x");
            try {
                if (segments.length != 2 || Integer.parseInt(segments[0]) <= 0 || Integer.parseInt(segments[1]) <= 0) {
                    toast(R.string.pref_resolution_format);
                    return false;
                }
            } catch (NumberFormatException e) {
                toast(R.string.pref_resolution_format);
                return false;
            }
            afterChange(this::fillPictureLists);
            return true;
        });
        onChange(PreferenceConfiguration.CUSTOM_REFRESH_RATE_PREF_STRING, (preference, newValue) -> {
            String value = (String) newValue;
            if (TextUtils.isEmpty(value)) {
                toast(R.string.pref_enter_value_0_9999);
                return false;
            }
            try {
                if (Float.parseFloat(value) <= 0) {
                    toast(R.string.pref_enter_value_0_9999);
                    return false;
                }
            } catch (NumberFormatException e) {
                toast(R.string.pref_enter_value_0_9999);
                return false;
            }
            afterChange(this::fillPictureLists);
            return true;
        });

        onClick("import_keyboard_file", () -> pickJson(READ_REQUEST_CODE));
        onClick("import_special_button_file", () -> pickJson(READ_REQUEST_SPECIAL_CODE));
        onClick("export_keyboard_file", this::exportKeyboard);
        onClick("phone_keyboard_paired_phones", () -> PairedPhonesDialog.show(getActivity()));
        onClick(VoiceTypingConfig.KEY_TEST, () -> testVoiceTypingServer(requireContext()));
        onClick("share_performance_logs", () -> shareLogs(requireContext()));
        onClick("pref_debug_info", () -> startActivity(new Intent(requireContext(), DebugInfoActivity.class)));

        Preference release = findPreference("option_software_release");
        if (release != null) {
            release.setSummary(getString(R.string.summary_software_update, BuildConfig.VERSION_NAME));
        }
    }

    private void showNewBitrate() {
        SeekBarPreference bitrate = findPreference(PreferenceConfiguration.BITRATE_PREF_STRING);
        if (bitrate != null) {
            bitrate.onStoredElsewhere();
        }
    }

    private void pickJson(int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            // Many TVs have nothing to pick a file with
            toast(R.string.settings_no_file_app);
        }
    }

    // What opens over the page

    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference preference) {
        if (preference instanceof ListPreference) {
            choose((ListPreference) preference);
        } else if (preference instanceof EditTextPreference) {
            askText((EditTextPreference) preference);
        } else if (preference instanceof ResetPreference) {
            ResetPreference reset = (ResetPreference) preference;
            Question.show(requireContext(), reset.getDialogTitle(), reset.getDialogMessage(),
                    getString(R.string.settings_reset), true, reset::reset, null);
        } else {
            super.onDisplayPreferenceDialog(preference);
        }
    }

    private void choose(ListPreference row) {
        CharSequence[] names = row.getEntries(), values = row.getEntryValues();
        if (names == null || values == null) {
            return;
        }
        int current = row.findIndexOfValue(row.getValue());
        List<ActionItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            items.add(new ActionItem(i, names[i], false, i == current ? true : null));
        }
        android.app.Dialog sheet = ActionSheet.show(requireContext(), row.getDialogTitle(), null, items, picked -> {
            String value = values[picked].toString();
            if (isAdded() && row.callChangeListener(value)) {
                row.setValue(value);
            }
        }, null);
        if (sheet.isShowing() && current >= 0) {
            ((ViewGroup) sheet.findViewById(R.id.op_sheet_items)).getChildAt(current).requestFocus();
        }
    }

    private static boolean isDecimal(String key) {
        return PreferenceConfiguration.CUSTOM_BITRATE_PREF_STRING.equals(key)
                || PreferenceConfiguration.CUSTOM_REFRESH_RATE_PREF_STRING.equals(key);
    }

    private void askText(EditTextPreference row) {
        String key = row.getKey();
        int type = InputType.TYPE_CLASS_TEXT;
        int maxLength = 0;
        if (isDecimal(key)) {
            type = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
            maxLength = PreferenceConfiguration.CUSTOM_BITRATE_PREF_STRING.equals(key) ? 5 : 7;
        } else if (PreferenceConfiguration.CUSTOM_RESOLUTION_PREF_STRING.equals(key)) {
            // 99999 x 99999
            maxLength = 13;
        } else if (VoiceTypingConfig.KEY_SERVER_URL.equals(key)) {
            type |= InputType.TYPE_TEXT_VARIATION_URI;
        } else if (VoiceTypingConfig.KEY_SERVER_TOKEN.equals(key)) {
            // The token is a secret: hidden while typed, and its row never shows it
            type |= InputType.TYPE_TEXT_VARIATION_PASSWORD;
        }
        TextInputDialog.show(getParentFragmentManager(), TEXT_REQUEST, key, row.getDialogTitle(), row.getDialogMessage(),
                row.getText(), type, maxLength);
    }

    private void acceptText(EditTextPreference row, String text) {
        if (isDecimal(row.getKey())) {
            // Some keyboards write numbers the way the language does
            text = text.trim().replace(',', '.');
        } else if (PreferenceConfiguration.CUSTOM_RESOLUTION_PREF_STRING.equals(row.getKey())) {
            text = text.trim().replaceAll("\\s*x\\s*", "x");
        }
        if (row.callChangeListener(text)) {
            row.setText(text);
        }
    }

    // Microphone

    private void initializeMicrophonePreferences(PreferenceScreen screen) {
        microphoneEnablePreference = findPreference(PreferenceConfiguration.ENABLE_MICROPHONE_PREF_STRING);
        microphoneDevicePreference = findPreference(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING);
        microphonePreviewPreference = findPreference("microphone_preview");

        if (microphoneEnablePreference != null) {
            microphoneEnablePreference.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enableMicrophone = (Boolean) newValue;

                if (enableMicrophone &&
                        !MicrophoneCaptureManager.hasRecordAudioPermission(requireContext())) {
                    pendingMicrophoneEnableAfterPermission = true;
                    requestPermissions(
                            new String[] { Manifest.permission.RECORD_AUDIO },
                            RECORD_AUDIO_PERMISSION_REQUEST_CODE);
                    return false;
                }

                pendingMicrophoneEnableAfterPermission = false;
                getPrefs().edit()
                        .putBoolean(PreferenceConfiguration.ENABLE_MICROPHONE_PREF_STRING, enableMicrophone)
                        .apply();
                microphoneEnablePreference.setChecked(enableMicrophone);

                if (isResumed()) {
                    refreshMicrophonePreview();
                }
                return false;
            });
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            getPrefs().edit()
                    .putString(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING, "0")
                    .apply();
            screen.removePreferenceRecursively(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING);
            microphoneDevicePreference = null;
        }
        else {
            populateMicrophoneDevicePreference();

            if (microphoneDevicePreference != null) {
                microphoneDevicePreference.setOnPreferenceChangeListener((preference, newValue) -> {
                    String selectedDeviceId = (String) newValue;
                    getPrefs().edit()
                            .putString(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING, selectedDeviceId)
                            .apply();
                    microphoneDevicePreference.setValue(selectedDeviceId);

                    if (isResumed()) {
                        refreshMicrophonePreview();
                    }
                    return false;
                });
            }
        }

        if (microphonePreviewPreference != null) {
            int statusResId = MicrophoneCaptureManager.hasRecordAudioPermission(requireContext()) ?
                    R.string.microphone_preview_inactive :
                    R.string.microphone_preview_permission_required;
            microphonePreviewPreference.updatePreviewState(getString(statusResId), 0.0, false);
        }
    }

    private void populateMicrophoneDevicePreference() {
        if (microphoneDevicePreference == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }

        java.util.List<MicrophoneCaptureManager.InputDeviceEntry> deviceEntries =
                MicrophoneCaptureManager.getAvailableInputDevices(requireContext());
        // Artemis-driven USB headset (not visible to Android as an input device).
        UsbAudioManager usbAudio = UsbAudioManager.getInstance(requireContext());
        String usbHeadsetLabel = null;
        if (usbAudio.findCandidate() != null) {
            usbHeadsetLabel = usbAudio.headsetLabel();
            if (usbHeadsetLabel == null) {
                usbHeadsetLabel = getString(R.string.usb_headset);
            }
        }
        int fixedEntries = usbHeadsetLabel != null ? 2 : 1;

        CharSequence[] labels = new CharSequence[deviceEntries.size() + fixedEntries];
        CharSequence[] values = new CharSequence[deviceEntries.size() + fixedEntries];

        labels[0] = getString(R.string.microphone_device_default);
        values[0] = "0";
        if (usbHeadsetLabel != null) {
            labels[1] = getString(R.string.microphone_device_usb_headset, usbHeadsetLabel);
            values[1] = Integer.toString(MicrophoneCaptureManager.USB_HEADSET_DEVICE_ID);
        }

        String selectedValue = getPrefs().getString(
                PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING, "0");
        boolean hasSelectedDevice = "0".equals(selectedValue) ||
                (usbHeadsetLabel != null && values[1].equals(selectedValue));

        for (int i = 0; i < deviceEntries.size(); i++) {
            MicrophoneCaptureManager.InputDeviceEntry deviceEntry = deviceEntries.get(i);
            labels[i + fixedEntries] = deviceEntry.label;
            values[i + fixedEntries] = Integer.toString(deviceEntry.id);
            if (values[i + fixedEntries].equals(selectedValue)) {
                hasSelectedDevice = true;
            }
        }

        if (!hasSelectedDevice) {
            selectedValue = "0";
            getPrefs().edit()
                    .putString(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING, selectedValue)
                    .apply();
            if (microphonePreviewPreference != null) {
                microphonePreviewPreference.updatePreviewState(
                        getString(R.string.microphone_preview_selected_missing), 0.0, false);
            }
        }

        microphoneDevicePreference.setEntries(labels);
        microphoneDevicePreference.setEntryValues(values);
        microphoneDevicePreference.setValue(selectedValue);
    }

    private int getSelectedMicrophoneDeviceId() {
        String selectedValue = getPrefs().getString(
                PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING, "0");
        try {
            return Integer.parseInt(selectedValue);
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Runs preview start/stop work in order off the main thread: opening the USB headset does
     * control transfers that can block for seconds. The manager is only used on this thread.
     */
    private void runOnMicrophonePreviewThread(Runnable task) {
        if (microphonePreviewExecutor == null) {
            microphonePreviewExecutor = Executors.newSingleThreadExecutor(
                    r -> new Thread(r, "MicPreviewControl"));
        }
        try {
            microphonePreviewExecutor.execute(task);
        }
        catch (RejectedExecutionException ignored) {
        }
    }

    private MicrophoneCaptureManager getMicrophoneCaptureManager() {
        if (microphoneCaptureManager == null) {
            microphoneCaptureManager = new MicrophoneCaptureManager(requireContext());
        }
        return microphoneCaptureManager;
    }

    private void refreshMicrophonePreview() {
        if (!isAdded() || microphonePreviewPreference == null) {
            return;
        }

        stopMicrophonePreview();

        if (!MicrophoneCaptureManager.hasRecordAudioPermission(requireContext())) {
            microphonePreviewPreference.updatePreviewState(
                    getString(R.string.microphone_preview_permission_required), 0.0, false);
            return;
        }

        final MicrophoneCaptureManager manager = getMicrophoneCaptureManager();
        final int deviceId = getSelectedMicrophoneDeviceId();
        final MicrophoneCaptureManager.LevelListener listener = (level, signalDetected, status) -> {
            if (microphonePreviewPreference != null) {
                microphonePreviewPreference.updatePreviewState(
                        status, level, signalDetected);
            }
        };
        final String openFailed = getString(R.string.microphone_preview_open_failed);
        runOnMicrophonePreviewThread(() -> {
            if (!manager.startPreview(deviceId, listener)) {
                microphonePreviewHandler.post(() -> {
                    if (microphonePreviewPreference != null) {
                        microphonePreviewPreference.updatePreviewState(openFailed, 0.0, false);
                    }
                });
            }
        });
    }

    private void stopMicrophonePreview() {
        final MicrophoneCaptureManager manager = microphoneCaptureManager;
        if (manager != null) {
            runOnMicrophonePreviewThread(manager::stop);
        }
    }

    private void removeEntryFromListAndSetValue(String resolutionPrefString, String entryToRemove, String nextDefault) {
        removeValue(resolutionPrefString, entryToRemove, new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getPrefs();
                setValue(resolutionPrefString, nextDefault);
                resetBitrateToDefault(prefs, null, null);
            }
        });
    }

    // Life

    @Override
    public void onResume() {
        super.onResume();
        refreshMicrophonePreview();
    }

    @Override
    public void onPause() {
        stopMicrophonePreview();
        super.onPause();
    }

    @Override
    public void onDestroy() {
        stopMicrophonePreview();
        microphoneCaptureManager = null;
        if (microphonePreviewExecutor != null) {
            // The queued stop still runs; nothing new is accepted.
            microphonePreviewExecutor.shutdown();
            microphonePreviewExecutor = null;
        }
        super.onDestroy();
    }

    // Voice typing

    /** 0.3 s of silence at 16 kHz, sent to check the server returns confidence values. */
    private static final int VOICE_TYPING_TEST_SILENCE_SAMPLES = 4800;

    /**
     * Asks the Whisper server for its model and transcribes a tiny silent clip, off the main
     * thread, then shows the outcome in a toast. The server is the address under Advanced
     * when set; otherwise it is found on the PC of the last stream. Never logs or shows the token.
     */
    private void testVoiceTypingServer(Context context) {
        // The answer can come when this screen is gone
        Context app = UiHelper.inAppLanguage(context.getApplicationContext());
        VoiceTypingConfig config = VoiceTypingConfig.from(getPrefs());
        if (config.hasOverride() && !config.isConfigured()) {
            ShortMessage.show(app, R.string.voice_typing_test_not_configured, true);
            return;
        }
        SharedPreferences voicePrefs = WhisperDiscovery.prefs(app);
        String host = config.hasOverride() ? null : WhisperDiscovery.lastStreamHost(voicePrefs);
        if (!config.hasOverride() && host == null) {
            ShortMessage.show(app, R.string.voice_typing_test_no_stream_yet, true);
            return;
        }
        ShortMessage.show(app, R.string.voice_typing_test_running, false);
        Handler main = new Handler(Looper.getMainLooper());
        OkHttpClient http = VoiceTypingHttp.CLIENT;
        new Thread(() -> {
            String message;
            try {
                String baseUrl = config.serverUrl;
                if (host != null) {
                    try {
                        baseUrl = new WhisperDiscovery(http, voicePrefs).find(host);
                    } catch (IOException e) {
                        String toast = app.getString(R.string.voice_typing_test_not_found, host);
                        main.post(() -> ShortMessage.show(app, toast, true));
                        return;
                    }
                }
                WhisperClient client = new WhisperClient(http, baseUrl, config.token);
                String model = client.health();
                TranscriptionResult result = client.transcribe(
                        new short[VOICE_TYPING_TEST_SILENCE_SAMPLES], "it", WhisperClient.PROMPT_IT);
                message = host != null
                        ? app.getString(R.string.voice_typing_test_found,
                                baseUrl.substring("http://".length()), model)
                        : app.getString(R.string.voice_typing_test_connected, model);
                if (!result.hasConfidence()) {
                    message += " " + app.getString(R.string.voice_typing_test_too_old);
                }
            } catch (IOException | RuntimeException e) {
                String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                message = app.getString(R.string.voice_typing_test_failed, reason);
            }
            String toast = message;
            main.post(() -> ShortMessage.show(app, toast, true));
        }, "VoiceTypingTest").start();
    }

    // Files

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == READ_REQUEST_CODE && resultCode == Activity.RESULT_OK && data.getData() != null) {
            try {
                Uri uri = data.getData();
                String json = FileUriUtils.openUriForRead(getActivity(), uri);
                if (TextUtils.isEmpty(json)) {
                    ShortMessage.show(getActivity(), R.string.pref_empty_file, false);
                    return;
                }
                String name = getPrefs().getString(KeyBoardControllerConfigurationLoader.OSC_PREFERENCE, KeyBoardControllerConfigurationLoader.OSC_PREFERENCE_VALUE);
                SharedPreferences.Editor prefEditor = requireActivity().getSharedPreferences(name, Activity.MODE_PRIVATE).edit();
                JSONObject object = new JSONObject(json);
                Iterator it = object.keys();
                prefEditor.clear();
                while (it.hasNext()) {
                    String key = (String) it.next();// 获得key
                    String value = object.getString(key);// 获得value
                    prefEditor.putString(key, value);
                }
                prefEditor.apply();
                ShortMessage.show(getActivity(), R.string.pref_import_success, false);
            } catch (Exception e) {
                e.printStackTrace();
                ShortMessage.show(getActivity(), getString(R.string.pref_error_occurred) + e.getMessage(), false);
            }
            return;
        }

        if (requestCode == READ_REQUEST_SPECIAL_CODE && resultCode == Activity.RESULT_OK && data.getData() != null) {
            try {
                Uri uri = data.getData();
                String json = FileUriUtils.openUriForRead(getActivity(), uri);
                if (TextUtils.isEmpty(json)) {
                    ShortMessage.show(getActivity(), R.string.pref_empty_file, false);
                    return;
                }
                SharedPreferences.Editor prefEditor = getActivity().getSharedPreferences(GameMenu.PREF_NAME, Activity.MODE_PRIVATE).edit();
                prefEditor.putString(GameMenu.KEY_NAME, json);
                prefEditor.apply();
                ShortMessage.show(getActivity(), R.string.pref_import_success, false);
            } catch (Exception e) {
                e.printStackTrace();
                ShortMessage.show(getActivity(), getString(R.string.pref_error_occurred) + e.getMessage(), false);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode != RECORD_AUDIO_PERMISSION_REQUEST_CODE) {
            return;
        }

        boolean granted = grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED;

        if (granted) {
            if (pendingMicrophoneEnableAfterPermission && microphoneEnablePreference != null) {
                getPrefs().edit()
                        .putBoolean(PreferenceConfiguration.ENABLE_MICROPHONE_PREF_STRING, true)
                        .apply();
                microphoneEnablePreference.setChecked(true);
            }
            pendingMicrophoneEnableAfterPermission = false;
            if (isResumed()) {
                refreshMicrophonePreview();
            }
            return;
        }

        pendingMicrophoneEnableAfterPermission = false;
        if (microphoneEnablePreference != null) {
            microphoneEnablePreference.setChecked(false);
        }
        getPrefs().edit()
                .putBoolean(PreferenceConfiguration.ENABLE_MICROPHONE_PREF_STRING, false)
                .apply();
        ShortMessage.show(requireContext(), R.string.microphone_permission_denied, false);
        if (microphonePreviewPreference != null) {
            microphonePreviewPreference.updatePreviewState(
                    getString(R.string.microphone_preview_permission_required), 0.0, false);
        }
    }

    private void shareLogs(Context context) {
        PerformanceDataTracker tracker = new PerformanceDataTracker();
        String logs = tracker.getLog(context);

        if (logs == null || logs.trim().isEmpty()) {
            ShortMessage.show(context, R.string.toast_no_logs, false);
            return;
        }

        String prefixMessage = context.getString(R.string.email_prefix_message);
        String emailRecipient = context.getString(R.string.email_recipient);
        String emailSubject = context.getString(R.string.email_subject);
        String chooserTitle = context.getString(R.string.email_chooser_title);
        String noEmailClientsMsg = context.getString(R.string.toast_no_email_clients);

        try {
            File cacheDir = context.getCacheDir();
            File logFile = new File(cacheDir, "artemistics_logs.txt");
            try (FileOutputStream fos = new FileOutputStream(logFile)) {
                fos.write(logs.getBytes(StandardCharsets.UTF_8));
            }

            Uri logFileUri = FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider",
                    logFile);

            Intent emailIntent = new Intent(Intent.ACTION_SEND);
            emailIntent.setType("text/plain");
            emailIntent.putExtra(Intent.EXTRA_EMAIL, new String[]{emailRecipient});
            emailIntent.putExtra(Intent.EXTRA_SUBJECT, emailSubject);
            emailIntent.putExtra(Intent.EXTRA_TEXT, prefixMessage);
            emailIntent.putExtra(Intent.EXTRA_STREAM, logFileUri);

            emailIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            context.startActivity(Intent.createChooser(emailIntent, chooserTitle));
        } catch (IOException e) {
            Log.d("PerformanceDataTracker", "Error creating log file");
        } catch (ActivityNotFoundException ex) {
            ShortMessage.show(context, noEmailClientsMsg, false);
        }
    }

    private void exportKeyboard() {
        File file = new File(requireActivity().getExternalCacheDir(),"export_settings");
        if(!file.exists()){
            file.mkdir();
        }
        File file1= getJsonContent(requireActivity(),file);
        if(file1==null){
            ShortMessage.show(requireActivity(), R.string.pref_error_occurred, false);
            return;
        }
        Uri uri;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        String authority= BuildConfig.APPLICATION_ID+".fileprovider";
        uri = FileProvider.getUriForFile(requireActivity(),authority,file1);
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.setType("application/json");
        startActivity(Intent.createChooser(intent,getString(R.string.pref_save_keyboard_profile)));
    }

    private File getJsonContent(Context context,File file){
        String name = getPrefs().getString(KeyBoardControllerConfigurationLoader.OSC_PREFERENCE, KeyBoardControllerConfigurationLoader.OSC_PREFERENCE_VALUE);
        SharedPreferences pref = context.getSharedPreferences(name, Activity.MODE_PRIVATE);
        Map<String,?> map = pref.getAll();
        File file1= new File(file,name+".json");
        String jsonStr=new Gson().toJson(map);
        if(!FileUriUtils.writerFileString(file1,jsonStr)){
            return null;
        }
        return file1;
    }
}
