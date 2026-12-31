package com.limelight.home;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.utils.CacheHelper;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Names of the games on each PC, for the cards: a PC only says the ID of what it runs. They come from the last list of
 * games it sent, which the service keeps in a file. Main thread only.
 */
final class RunningNames {
    private final Context context;
    private final Executor background;
    private final Runnable onLoaded;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Map<Integer, String>> names = new HashMap<>();
    /** The ID last looked for in the file. It is read again only for another one. */
    private final Map<String, Integer> lookedFor = new HashMap<>();

    RunningNames(Context context, Executor background, Runnable onLoaded) {
        this.context = context.getApplicationContext();
        this.background = background;
        this.onLoaded = onLoaded;
    }

    void put(String uuid, List<NvApp> apps) {
        Map<Integer, String> ofPc = new HashMap<>();
        for (NvApp app : apps) {
            ofPc.put(app.getAppId(), app.getAppName());
        }
        names.put(uuid, ofPc);
    }

    /** The name, or null if it isn't known (yet): then it is looked for, and onLoaded says when to ask again. */
    @Nullable
    String get(String uuid, int appId) {
        Map<Integer, String> ofPc = names.get(uuid);
        String name = ofPc == null ? null : ofPc.get(appId);
        if (name == null && !Integer.valueOf(appId).equals(lookedFor.get(uuid))) {
            lookedFor.put(uuid, appId);
            background.execute(() -> {
                List<NvApp> apps = readSaved(context, uuid);
                if (apps != null) {
                    main.post(() -> {
                        put(uuid, apps);
                        onLoaded.run();
                    });
                }
            });
        }
        return name;
    }

    /** The games the PC had last time, or null. Reads a file. */
    @Nullable
    static List<NvApp> readSaved(Context context, String uuid) {
        try {
            String raw = CacheHelper.readInputStreamToString(
                    CacheHelper.openCacheFileForInput(context.getCacheDir(), "applist", uuid));
            return NvHTTP.getAppListByReader(new StringReader(raw));
        } catch (IOException | XmlPullParserException | RuntimeException e) {
            // Never saved, or damaged: the PC will send it
            return null;
        }
    }
}
