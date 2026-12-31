package com.limelight.home;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.limelight.R;
import com.limelight.computers.ComputerManagerService.ApplistPoller;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.grid.assets.CachedAppAssetLoader;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.grid.assets.MemoryAssetLoader;
import com.limelight.grid.assets.NetworkAssetLoader;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.Device;
import com.limelight.ui.kit.Question;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.DetailsText;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * The games of the selected PC: their list, their covers, and what is done with them. One object for each time a PC is
 * selected; {@link #close()} it when another one is. Main thread only, except {@link #parse}.
 */
public final class HomeGames {
    // The size of box art
    private static final int ART_WIDTH_PX = 300;

    /** The home screen. */
    interface Host extends HomeUpdates {
        PreferenceConfiguration prefs();

        /** The PC as it was last reported. */
        @Nullable
        ComputerDetails computer(String uuid);

        /** The width of a cover in pixels, or 0 if it isn't known yet. */
        int coverWidth();

        void onGamesChanged();
    }

    final String uuid;
    final boolean showHidden;

    private final Activity activity;
    private final Host host;
    private final ShortcutHelper shortcuts;
    private final RunningNames names;
    private final Executor background;
    private final StartGate gate;

    private GameList list = new GameList();
    private final Set<Integer> hiddenIds = new HashSet<>();
    /** Every game of the PC, hidden ones too, by ID and in the PC's order. Null until a list came. */
    @Nullable
    private Map<Integer, NvApp> apps;
    @Nullable
    private volatile String lastRawList;
    private int runningId;

    /** The service's own object, which it keeps up to date. What it polls and loads needs this one. */
    @Nullable
    private ComputerDetails live;
    @Nullable
    private ApplistPoller poller;
    @Nullable
    private CachedAppAssetLoader loader;
    private final Set<Integer> artQueued = new HashSet<>();
    private boolean polling, pollerRuns, closed;

    HomeGames(Activity activity, Host host, String uuid, boolean showHidden, ShortcutHelper shortcuts, RunningNames names,
              Executor background, StartGate gate) {
        this.activity = activity;
        this.host = host;
        this.uuid = uuid;
        this.showHidden = showHidden;
        this.shortcuts = shortcuts;
        this.names = names;
        this.background = background;
        this.gate = gate;

        for (String id : hiddenPrefs().getStringSet(uuid, new HashSet<>())) {
            hiddenIds.add(Integer.parseInt(id));
        }
        filterAgain();

        // The games of last time, until the PC sends today's
        background.execute(() -> {
            List<NvApp> saved = RunningNames.readSaved(activity, uuid);
            activity.runOnUiThread(() -> {
                if (saved != null && !saved.isEmpty() && apps == null && !closed) {
                    setApps(saved, null);
                    host.onGamesChanged();
                }
            });
        });
    }

    private SharedPreferences hiddenPrefs() {
        return activity.getSharedPreferences(HomeContract.HIDDEN_APPS_PREF_FILENAME, Context.MODE_PRIVATE);
    }

    /** Leaves out what was hidden from a menu since. Until then it stays in its place, dimmed. */
    void filterAgain() {
        list = new GameList();
        list.setHidden(hiddenIds);
        list.setShowHidden(showHidden);
        list.setRunning(runningId);
        if (apps != null) {
            list.setApps(new ArrayList<>(apps.values()));
        }
    }

    boolean isLoaded() {
        return apps != null;
    }

    /** Whether there are games, but all are hidden and left out. */
    boolean hasOnlyHidden() {
        return apps != null && !apps.isEmpty() && list.visible().isEmpty();
    }

    List<GameList.Entry> visible() {
        return list.visible();
    }

    @Nullable
    CachedAppAssetLoader loader() {
        return loader;
    }

    // Polling and loading

    void startPolling() {
        polling = true;
        connect();
        queueArt();
        // Each start() makes a thread, and stop() ends only the last one
        if (poller != null && !pollerRuns) {
            pollerRuns = true;
            poller.start();
        }
    }

    void stopPolling() {
        polling = false;
        pollerRuns = false;
        if (poller != null) {
            poller.stop();
        }
    }

    /** While the screen isn't seen: the stream needs the memory. The adapter has to ask again for covers after this. */
    void releaseMemory() {
        if (loader != null) {
            loader.cancelForegroundLoads();
            loader.cancelBackgroundLoads();
            loader.freeCacheMemory();
        }
        artQueued.clear();
    }

    void close() {
        closed = true;
        stopPolling();
        if (loader != null) {
            loader.close();
        }
    }

    /** The service may not know a PC yet that it has just reported. */
    private void connect() {
        ComputerManagerBinder binder = host.binder();
        if (binder == null || live != null) {
            return;
        }
        live = binder.getComputer(uuid);
        if (live == null) {
            return;
        }

        int width = host.coverWidth();
        // Never larger than the art is
        double divisor = width > 0 ? Math.max(1, (double) ART_WIDTH_PX / width) : 1;
        // Our covers show the name by themselves where there is no art
        Bitmap noArt = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        loader = new CachedAppAssetLoader(live, divisor, new NetworkAssetLoader(activity, binder.getUniqueId()),
                new MemoryAssetLoader(), new DiskAssetLoader(activity), noArt);
        poller = binder.createAppListPoller(live);
    }

    private void queueArt() {
        if (loader == null) {
            return;
        }
        for (GameList.Entry entry : list.visible()) {
            if (artQueued.add(entry.app.getAppId())) {
                loader.queueCacheLoad(entry.app);
            }
        }
    }

    /** The PC's list of games if it brought a new one, else null. Any thread. */
    @Nullable
    List<NvApp> parse(ComputerDetails details) {
        if (!uuid.equals(details.uuid) || details.rawAppList == null || details.rawAppList.equals(lastRawList)) {
            return null;
        }
        try {
            return NvHTTP.getAppListByReader(new StringReader(details.rawAppList));
        } catch (XmlPullParserException | IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    /** @param newApps what {@link #parse} made of it */
    void onComputer(ComputerDetails details, @Nullable List<NvApp> newApps) {
        if (polling && live == null) {
            startPolling();
        }
        if (runningId != details.runningGameId) {
            runningId = details.runningGameId;
            list.setRunning(runningId);
        }
        if (newApps != null) {
            setApps(newApps, details.rawAppList);
        }
    }

    private void setApps(List<NvApp> newApps, @Nullable String raw) {
        lastRawList = raw;
        Map<Integer, NvApp> before = apps;
        apps = new LinkedHashMap<>();
        for (NvApp app : newApps) {
            if (!apps.containsKey(app.getAppId())) {
                apps.put(app.getAppId(), app);
            }
        }
        list.setApps(new ArrayList<>(apps.values()));
        names.put(uuid, newApps);
        queueArt();
        updateShortcuts(before, apps);
    }

    /** A game's shortcut works as long as the PC has the game. */
    private void updateShortcuts(@Nullable Map<Integer, NvApp> before, Map<Integer, NvApp> now) {
        List<NvApp> added = new ArrayList<>(), removed = new ArrayList<>();
        for (NvApp app : now.values()) {
            if (before == null || !before.containsKey(app.getAppId())) {
                added.add(app);
            }
        }
        if (before != null) {
            for (NvApp app : before.values()) {
                if (!now.containsKey(app.getAppId())) {
                    removed.add(app);
                }
            }
        }
        ComputerDetails computer = computer();
        if (computer == null || added.isEmpty() && removed.isEmpty()) {
            return;
        }
        String reason = activity.getString(R.string.app_removed_from_pc);
        background.execute(() -> {
            for (NvApp app : added) {
                shortcuts.enableAppShortcut(computer, app);
            }
            for (NvApp app : removed) {
                shortcuts.disableAppShortcut(computer, app, reason);
            }
        });
    }

    @Nullable
    private ComputerDetails computer() {
        return live != null ? live : host.computer(uuid);
    }

    // What OK and the menu do

    void press(GameList.Entry game, @Nullable Bitmap art) {
        gate.whenKnown(uuid, game.app.getAppId(), () -> pressKnown(game, art));
    }

    private void pressKnown(GameList.Entry game, @Nullable Bitmap art) {
        PreferenceConfiguration prefs = host.prefs();
        switch (GameActions.onPress(game.app.getAppId(), runningId, prefs.resumeWithoutConfirm)) {
            case START:
                askAndStream(game.app, prefs.useVirtualDisplay);
                break;
            case RESUME:
                // The game runs already: no question about where
                start(game.app, prefs.useVirtualDisplay);
                break;
            case OPEN_MENU:
                openMenu(game, art);
                break;
        }
    }

    void openMenu(GameList.Entry game, @Nullable Bitmap art) {
        boolean virtualFirst = host.prefs().useVirtualDisplay;
        // A shortcut without a cover gets the app's icon, so it doesn't have to wait for one
        List<GameActions.Id> actions = GameActions.forGame(game.app.getAppId(), game.hidden, runningId, virtualFirst, Build.VERSION.SDK_INT);
        List<ActionItem> items = new ArrayList<>();
        for (GameActions.Id action : actions) {
            items.add(new ActionItem(action.ordinal(), activity.getString(label(action, virtualFirst)),
                    action == GameActions.Id.QUIT, null));
        }
        // The game may have waited for the PC, and started or ended meanwhile
        boolean running = game.app.getAppId() == runningId;
        ActionSheet.show(activity, game.app.getAppName(), running ? activity.getString(R.string.home_running) : null, items,
                id -> run(GameActions.Id.values()[id], game.app, art), null);
    }

    private static int label(GameActions.Id action, boolean virtualFirst) {
        switch (action) {
            case RESUME: return R.string.home_resume;
            case START_PC_SCREEN: return R.string.home_start_pc_screen;
            case START_VIRTUAL: return R.string.home_start_virtual;
            case QUIT: return R.string.home_quit;
            // The one that goes where OK would go doesn't have to say where
            case QUIT_START_PC_SCREEN: return virtualFirst ? R.string.home_quit_start_pc_screen : R.string.home_quit_start;
            case QUIT_START_VIRTUAL: return virtualFirst ? R.string.home_quit_start : R.string.home_quit_start_virtual;
            case HIDE: return R.string.home_hide;
            case UNHIDE: return R.string.home_unhide;
            case DETAILS: return R.string.home_details;
            case SHORTCUT: return R.string.home_shortcut;
            default: return R.string.home_export;
        }
    }

    private void run(GameActions.Id action, NvApp app, @Nullable Bitmap art) {
        ComputerDetails computer = computer();
        if (computer == null) {
            return;
        }
        switch (action) {
            // Whether a game has to be quit is seen when it starts: the menu may be old by then
            case RESUME:
            case START_PC_SCREEN:
            case QUIT_START_PC_SCREEN:
                askAndStream(app, false);
                break;
            case START_VIRTUAL:
            case QUIT_START_VIRTUAL:
                askAndStream(app, true);
                break;
            case QUIT:
                gate.quit(uuid, app.getAppId(), 0, this::quit);
                break;
            case HIDE:
            case UNHIDE:
                setHidden(app.getAppId(), action == GameActions.Id.HIDE);
                break;
            case DETAILS:
                com.limelight.utils.Dialog.displayDialog(activity, activity.getString(R.string.title_details), DetailsText.of(activity, app), false);
                break;
            case SHORTCUT:
                if (!shortcuts.createPinnedGameShortcut(computer, app, art)) {
                    ShortMessage.show(activity, R.string.unable_to_pin_shortcut, true);
                }
                break;
            case EXPORT:
                export(computer, app);
                break;
        }
    }

    /** Asks what has to be asked first: about a virtual display the PC can't show, then about the game that runs. */
    private void askAndStream(NvApp app, boolean virtual) {
        ComputerDetails computer = computer();
        if (!virtual || computer == null || computer.vDisplaySupported && computer.vDisplayDriverReady) {
            start(app, virtual);
            return;
        }
        CharSequence why = computer.vDisplaySupported ? activity.getString(R.string.home_virtual_not_ready)
                : Html.fromHtml(activity.getString(R.string.home_virtual_not_supported));
        Dialog question = Question.show(activity, activity.getString(R.string.home_virtual_title), why,
                activity.getString(R.string.home_start), false, () -> start(app, virtual), null);
        if (Device.hasTouch(activity)) {
            // The link opens by touch only: with a remote it would be a stop that looks like nothing
            TextView message = question.findViewById(R.id.op_question_message);
            message.setMovementMethod(LinkMovementMethod.getInstance());
            message.setFocusable(false);
        }
    }

    /** Asks about the game that runs, if it is another one. */
    private void start(NvApp app, boolean virtual) {
        gate.start(uuid, app.getAppId(), 0, agreed -> stream(app, virtual, agreed));
    }

    private void stream(NvApp app, boolean virtual, int agreedToQuit) {
        ComputerManagerBinder binder = host.binder();
        ComputerDetails computer = computer();
        if (binder == null || computer == null) {
            ShortMessage.show(activity, R.string.error_manager_not_running, true);
            return;
        }
        ServerHelper.doStart(activity, app, computer, binder, virtual, agreedToQuit);
    }

    /** @param name of the game that runs, or null if it isn't known */
    static void askQuit(Activity activity, @Nullable String name, int yes, Runnable onYes) {
        Question.show(activity,
                name == null ? activity.getString(R.string.home_quit_title_unnamed) : activity.getString(R.string.home_quit_title, name),
                activity.getString(R.string.home_quit_message), activity.getString(yes), true, onYes, null);
    }

    private void quit(int appId) {
        ComputerManagerBinder binder = host.binder();
        ComputerDetails computer = computer();
        if (binder == null || computer == null) {
            ShortMessage.show(activity, R.string.error_manager_not_running, true);
            return;
        }
        String name = names.get(uuid, appId);
        ApplistPoller current = poller;
        ServerHelper.doQuit(activity, computer, new NvApp(name != null ? name : "app", null, appId, false), binder, () -> {
            if (current != null) {
                current.pollNow();
            }
        });
    }

    private void setHidden(int appId, boolean hidden) {
        if (hidden) {
            hiddenIds.add(appId);
        } else {
            hiddenIds.remove(appId);
        }
        Set<String> ids = new HashSet<>();
        for (int id : hiddenIds) {
            ids.add(Integer.toString(id));
        }
        hiddenPrefs().edit().putStringSet(uuid, ids).apply();
        list.setHidden(hiddenIds);
        host.onGamesChanged();
    }

    private void export(ComputerDetails computer, NvApp app) {
        if (app.getAppUUID() != null && !app.getAppUUID().isEmpty()) {
            shortcuts.exportLauncherFile(computer, app);
            return;
        }
        Question.show(activity, activity.getString(R.string.home_export_title), activity.getString(R.string.home_export_message),
                activity.getString(R.string.home_export_yes), false, () -> shortcuts.exportLauncherFile(computer, app), null);
    }
}
