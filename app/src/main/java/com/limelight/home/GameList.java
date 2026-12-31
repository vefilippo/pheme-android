package com.limelight.home;

import com.limelight.nvstream.http.NvApp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The games of one PC as they are shown. Set the hidden games before the apps. Whether a game is
 * left out is decided when it first arrives: one hidden later stays in the list, marked as hidden,
 * through every update. Use a new instance to filter again (another PC, or home opened again).
 */
public final class GameList {
    public static final class Entry {
        public final NvApp app;
        public final boolean running, hidden;

        Entry(NvApp app, boolean running, boolean hidden) {
            this.app = app;
            this.running = running;
            this.hidden = hidden;
        }
    }

    private final List<NvApp> apps = new ArrayList<>();
    private final Set<Integer> hiddenIds = new HashSet<>();
    private final Set<Integer> hiddenOnArrival = new HashSet<>();
    private boolean showHidden;
    private int runningAppId;

    public void setApps(List<NvApp> newApps) {
        Set<Integer> known = new HashSet<>();
        for (NvApp app : apps) {
            known.add(app.getAppId());
        }
        apps.clear();
        apps.addAll(newApps);

        Set<Integer> present = new HashSet<>();
        for (NvApp app : apps) {
            int id = app.getAppId();
            present.add(id);
            if (!known.contains(id) && hiddenIds.contains(id)) {
                hiddenOnArrival.add(id);
            }
        }
        hiddenOnArrival.retainAll(present);
    }

    public void setHidden(Set<Integer> ids) {
        hiddenIds.clear();
        hiddenIds.addAll(ids);
        // A game brought back is in the list from now on, even if it is hidden again
        hiddenOnArrival.retainAll(ids);
    }

    public void setShowHidden(boolean show) {
        showHidden = show;
    }

    public void setRunning(int appId) {
        runningAppId = appId;
    }

    public List<Entry> visible() {
        List<Entry> entries = new ArrayList<>();
        for (NvApp app : apps) {
            int id = app.getAppId();
            boolean hidden = hiddenIds.contains(id);
            if (showHidden || !hidden || !hiddenOnArrival.contains(id)) {
                entries.add(new Entry(app, runningAppId != 0 && id == runningAppId, hidden));
            }
        }

        Collections.sort(entries, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                if (a.running != b.running) {
                    return a.running ? -1 : 1;
                }
                if (a.app.getAppIndex() != b.app.getAppIndex()) {
                    return Integer.compare(a.app.getAppIndex(), b.app.getAppIndex());
                }
                return a.app.getAppName().compareToIgnoreCase(b.app.getAppName());
            }
        });
        return entries;
    }
}
