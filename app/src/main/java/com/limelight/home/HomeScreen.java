package com.limelight.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.ProfilesActivity;
import com.limelight.R;
import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.profiles.ProfilesManager;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.ShortcutHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * What the home screen shows: the PCs in a row, and under them the games of the selected one. It keeps the focus where
 * it is through every update, and moves it only when what had it goes away. Main thread only, except
 * {@link #onComputerReported}.
 */
public final class HomeScreen implements HomeGames.Host, ConsolePairing.Host, ConsoleMenu.Host, StartGate.Host,
        ConsoleAdapter.Listener, GameAdapter.Listener, HomePage.FocusGuide {
    private static final String STATE_CONSOLE = "home_console", STATE_ALL_GAMES = "home_all_games", STATE_GAME = "home_game",
            STATE_FOCUSED_CONSOLE = "home_focused_console", STATE_FOCUSED_BUTTON = "home_focused_button",
            STATE_LINK_HOST = "link_host", STATE_LINK_PORT = "link_port", STATE_LINK_PIN = "link_pin",
            STATE_LINK_PASSPHRASE = "link_passphrase", STATE_LINK_OPENED = "link_opened";
    /** A link waits this long for its PC. Later the user has forgotten it, and it must not pair out of the blue. */
    private static final long LINK_LIFE_MS = 5 * 60_000;

    /** Finds a view once the page has its new shape. */
    private interface Target {
        @Nullable
        View find();
    }

    private final Activity activity;
    private final HomeUpdates updates;
    private final ShortcutHelper shortcuts;
    /** Files and the launcher: one thing after another, so the last word on a shortcut is the newest. */
    private final ThreadPoolExecutor background = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), new ThreadPoolExecutor.DiscardPolicy());
    private final RunningNames names;
    private final ConsolePairing pairing;
    private final ConsoleMenu menu;
    private final StartGate gate;
    private PreferenceConfiguration prefs;

    /** While a start waits for the PC, Back takes it back. */
    private final OnBackPressedCallback backDropsStart = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            gate.cancel();
        }
    };

    private final HomePage page;
    private final ConsoleAdapter cards;
    private final GameAdapter covers;
    private final TextView profileButton, gamesTitle, message, messageMore;
    private final ConsoleRow consoleRow;
    private final View empty;

    private final Map<String, ComputerDetails> computers = new HashMap<>();
    /** Whether the service has reported every PC it had saved. */
    private boolean savedReported;
    private volatile boolean updating;
    /** The service is still reporting what it has: nothing may stop it now. */
    private boolean updatesStarting;

    @Nullable
    private String selected;
    // Read by the threads that poll
    @Nullable
    private volatile HomeGames games;
    /** Whether the selected PC was already found to be no longer paired. */
    private boolean unpairedHandled;

    /** A PC to select as soon as it is there: from a shortcut, or from before the activity was made again. */
    @Nullable
    private Wish wish;

    private static final class Wish {
        String uuid, name;
        boolean allGames, newlyPaired;
        /** Asked for by the user just now, so it counts as the PC used last. */
        boolean byUser;
        /** The game to focus, or 0. */
        int game;
    }

    /** The PC that a link wants paired, until pairing starts. */
    @Nullable
    private ComputerDetails.AddressTuple linkAddress;
    private String linkPin, linkPassphrase;
    /** On the clock that runs since the device was started: it goes on without the app, and nobody can set it. */
    private long linkOpenedMs;

    /** Until the first PC and its games are there, or the user does something, the focus is still on its way. */
    private boolean starting = true;
    private int gameToFocus;
    /** Where the focus was before the activity was made again, if not on a game: a PC's card, or a button by its name. */
    @Nullable
    private String consoleToFocus, buttonToFocus;
    @Nullable
    private Target nextFocus;
    private boolean focusScheduled;
    /**
     * The PC that was selected without a finger on its card: its card is kept in sight until the user does something. And
     * where that card was put in sight last.
     */
    @Nullable
    private String cardToShow;
    private int shownPosition;
    private boolean showingCard;

    /** Sets the activity's content. */
    public HomeScreen(ComponentActivity activity, HomeUpdates updates) {
        this.activity = activity;
        this.updates = updates;
        shortcuts = new ShortcutHelper(activity);
        names = new RunningNames(activity, background, this::refresh);
        pairing = new ConsolePairing(activity, this);
        gate = new StartGate(activity, this, names);
        menu = new ConsoleMenu(activity, this, pairing, names, gate);
        activity.getOnBackPressedDispatcher().addCallback(backDropsStart);
        prefs = PreferenceConfiguration.readPreferences(activity);

        activity.setContentView(R.layout.op_home);
        page = activity.findViewById(R.id.op_home_page);
        View header = LayoutInflater.from(activity).inflate(R.layout.op_home_header, page, false);
        consoleRow = header.findViewById(R.id.op_home_consoles);
        gamesTitle = header.findViewById(R.id.op_home_games_title);
        message = header.findViewById(R.id.op_home_message);
        messageMore = header.findViewById(R.id.op_home_message_more);
        empty = header.findViewById(R.id.op_home_empty);

        profileButton = button(header, R.id.profilesButton, () -> open(ProfilesActivity.class));
        View help = button(header, R.id.helpButton, () -> HelpLauncher.launchSetupGuide(activity));
        button(header, R.id.settingsButton, () -> open(StreamSettings.class));
        button(header, R.id.manuallyAddPc, () -> open(AddComputerManually.class));
        // Amazon's review didn't like the help button, because the wiki can't be used entirely with the Fire TV's remote
        if (activity.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")) {
            help.setVisibility(View.GONE);
        }

        cards = new ConsoleAdapter(activity, this);
        consoleRow.setAdapter(cards);
        consoleRow.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView row, int dx, int dy) {
                // Without a finger too: a wheel, or a screen reader
                if (dx != 0 && !showingCard) {
                    cardToShow = null;
                }
            }
        });
        covers = new GameAdapter(header, this);
        page.setUp(header, this);
        page.setSmallCovers(prefs.smallIconMode);
        page.setAdapter(covers);

        refreshProfile();
        refresh();
    }

    private static TextView button(View header, int id, Runnable onClick) {
        TextView button = header.findViewById(id);
        FocusOutline.apply(button, R.drawable.op_focus_pill);
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    private void open(Class<? extends Activity> screen) {
        activity.startActivity(new Intent(activity, screen));
    }

    private void refreshProfile() {
        String name = ProfilesManager.getInstance().getActiveName();
        setText(profileButton, activity.getString(R.string.home_profile,
                name.isEmpty() ? activity.getString(R.string.home_profile_default) : name));
    }

    // The activity's life

    /** @param again the screen was already there, and is seen again */
    public void onStart(boolean again) {
        if (again && games != null) {
            games.filterAgain();
            refresh();
        }
    }

    public void onResume() {
        // Settings and the profile may have changed
        prefs = PreferenceConfiguration.readPreferences(activity);
        page.setSmallCovers(prefs.smallIconMode);
        refreshProfile();
        covers.loadMissingArt();
    }

    public void onPause() {
        gate.cancel();
        if (games != null) {
            games.releaseMemory();
        }
    }

    public void onDestroy() {
        if (games != null) {
            games.close();
        }
        background.shutdown();
    }

    public void onSaveInstanceState(@NonNull Bundle state) {
        if (selected != null) {
            state.putString(STATE_CONSOLE, selected);
            state.putBoolean(STATE_ALL_GAMES, games != null && games.showHidden);
        } else if (wish != null) {
            state.putString(STATE_CONSOLE, wish.uuid);
            state.putBoolean(STATE_ALL_GAMES, wish.allGames);
        }
        saveFocus(state);
        forgetOldLink();
        if (linkAddress != null) {
            state.putString(STATE_LINK_HOST, linkAddress.address);
            state.putInt(STATE_LINK_PORT, linkAddress.port);
            state.putString(STATE_LINK_PIN, linkPin);
            state.putString(STATE_LINK_PASSPHRASE, linkPassphrase);
            state.putLong(STATE_LINK_OPENED, linkOpenedMs);
        }
    }

    private void saveFocus(Bundle state) {
        View focused = page.findFocus();
        if (focused == null || starting) {
            // Still on its way to where it was, unless the user never had one
            state.putInt(STATE_GAME, wish != null ? wish.game : gameToFocus);
            state.putString(STATE_FOCUSED_CONSOLE, consoleToFocus);
            state.putString(STATE_FOCUSED_BUTTON, buttonToFocus);
            return;
        }
        GameList.Entry game = focusedGame();
        RecyclerView.ViewHolder card = focusedItem(consoleRow);
        if (game != null) {
            state.putInt(STATE_GAME, game.app.getAppId());
        } else if (card != null) {
            state.putString(STATE_FOCUSED_CONSOLE, cards.uuidAt(card.getBindingAdapterPosition()));
        } else if (focused.getId() != View.NO_ID) {
            state.putString(STATE_FOCUSED_BUTTON, activity.getResources().getResourceEntryName(focused.getId()));
        }
    }

    public void restore(@NonNull Bundle state) {
        consoleToFocus = state.getString(STATE_FOCUSED_CONSOLE);
        buttonToFocus = state.getString(STATE_FOCUSED_BUTTON);
        String uuid = state.getString(STATE_CONSOLE);
        if (uuid != null) {
            wish = new Wish();
            wish.uuid = uuid;
            wish.allGames = state.getBoolean(STATE_ALL_GAMES);
            wish.game = state.getInt(STATE_GAME);
        }
        refresh();
        String host = state.getString(STATE_LINK_HOST);
        if (host != null) {
            linkAddress = new ComputerDetails.AddressTuple(host, state.getInt(STATE_LINK_PORT));
            linkPin = state.getString(STATE_LINK_PIN);
            linkPassphrase = state.getString(STATE_LINK_PASSPHRASE);
            linkOpenedMs = state.getLong(STATE_LINK_OPENED, Long.MAX_VALUE);
            forgetOldLink();
        }
    }

    /** A shortcut can name a PC, and a link can bring what is needed to pair with one. */
    public void onIntent(@NonNull Intent intent) {
        String uuid = intent.getStringExtra(HomeContract.UUID_EXTRA);
        if (uuid != null) {
            wish = new Wish();
            wish.uuid = uuid;
            wish.name = intent.getStringExtra(HomeContract.NAME_EXTRA);
            wish.allGames = intent.getBooleanExtra(HomeContract.SHOW_HIDDEN_APPS_EXTRA, false);
            wish.newlyPaired = intent.getBooleanExtra(HomeContract.NEW_PAIR_EXTRA, false);
            wish.byUser = true;
            focusIsTheUsers();
            starting = true;
            refresh();
        }

        takeLink(intent);
    }

    /** Reads a pairing link, and takes it out of the intent: the activity keeps that, and may be made again with it. */
    private void takeLink(Intent intent) {
        String host = intent.getStringExtra("hostname");
        String pin = intent.getStringExtra("pin");
        String passphrase = intent.getStringExtra("passphrase");
        int port = intent.getIntExtra("port", NvHTTP.DEFAULT_HTTP_PORT);
        for (String extra : new String[]{"hostname", "port", "pin", "passphrase"}) {
            intent.removeExtra(extra);
        }
        // The system keeps the intent that a task began with, and gives it again when the user comes back days later
        boolean old = (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (!old && host != null && pin != null && passphrase != null && port > 0) {
            linkAddress = new ComputerDetails.AddressTuple(host, port);
            linkPin = pin;
            linkPassphrase = passphrase;
            linkOpenedMs = SystemClock.elapsedRealtime();
        }
    }

    /** The first key or touch: from now on the focus is the user's. */
    public void onUserInput() {
        focusIsTheUsers();
        cardToShow = null;
    }

    private void focusIsTheUsers() {
        starting = false;
        gameToFocus = 0;
        consoleToFocus = buttonToFocus = null;
    }

    // What the service says

    public void onUpdatesStarting() {
        updating = true;
        updatesStarting = true;
        gate.onUpdatesStarting();
    }

    /** Every saved PC was reported before this. */
    public void onUpdatesStarted() {
        updatesStarting = false;
        savedReported = true;
        if (games != null) {
            games.startPolling();
        }
        refresh();
        for (ComputerDetails computer : sorted()) {
            if (pairFromLink(computer)) {
                break;
            }
        }
    }

    public void onUpdatesStopped() {
        updating = false;
        updatesStarting = false;
        if (games != null) {
            games.stopPolling();
        }
        gate.onUpdatesStopped();
    }

    /** Any thread. The service goes on changing its object, so this keeps a copy. */
    public void onComputerReported(@NonNull ComputerDetails reported) {
        if (!updating) {
            return;
        }
        ComputerDetails details = new ComputerDetails(reported);
        HomeGames current = games;
        List<NvApp> newGames = current == null ? null : current.parse(details);

        if (details.pairState == PairState.PAIRED) {
            background.execute(() -> shortcuts.createPcShortcutForOnlineHost(details));
        }
        activity.runOnUiThread(() -> {
            // It may have been waiting while updates were stopped
            if (updating) {
                onComputer(details, current, newGames);
            }
        });
    }

    private void onComputer(ComputerDetails details, @Nullable HomeGames parsedFor, @Nullable List<NvApp> newGames) {
        computers.put(details.uuid, details);
        if (games != null && details.uuid.equals(selected)) {
            games.onComputer(details, games == parsedFor ? newGames : null);
            boolean unpaired = details.state == ComputerDetails.State.ONLINE
                    && ConsoleStatus.of(details) == ConsoleStatus.NOT_PAIRED;
            if (unpaired && !unpairedHandled) {
                String reason = activity.getString(R.string.scut_not_paired);
                background.execute(() -> shortcuts.disableComputerShortcut(details, reason));
            }
            if (details.state == ComputerDetails.State.ONLINE) {
                unpairedHandled = unpaired;
            }
        }
        refresh();
        if (!updatesStarting) {
            pairFromLink(details);
        }
        gate.onComputer(details);
    }

    private void forgetLink() {
        linkAddress = null;
        linkPin = linkPassphrase = null;
    }

    private void forgetOldLink() {
        long now = SystemClock.elapsedRealtime();
        // Opened later than now: the device was started again since
        if (linkAddress != null && (linkOpenedMs > now || now - linkOpenedMs >= LINK_LIFE_MS)) {
            forgetLink();
        }
    }

    /** Pairs if this is the PC that a link is waiting for. Pairing stops the updates. */
    private boolean pairFromLink(ComputerDetails computer) {
        forgetOldLink();
        if (linkAddress == null || computer.state != ComputerDetails.State.ONLINE || !linkAddress.equals(computer.activeAddress)) {
            return false;
        }
        String pin = linkPin, passphrase = linkPassphrase;
        forgetLink();
        pairing.pair(computer, pin, passphrase);
        return true;
    }

    // Which PC

    private List<ComputerDetails> sorted() {
        List<ComputerDetails> list = new ArrayList<>(computers.values());
        Collections.sort(list, (a, b) -> {
            int byName = String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
            return byName != 0 ? byName : a.uuid.compareTo(b.uuid);
        });
        return list;
    }

    private SharedPreferences homePrefs() {
        return activity.getSharedPreferences(HomeContract.HOME_PREF_FILENAME, Context.MODE_PRIVATE);
    }

    private void choose(List<ComputerDetails> list) {
        if (wish != null) {
            for (ComputerDetails computer : list) {
                // Shortcuts may write it in capitals
                if (computer.uuid.equalsIgnoreCase(wish.uuid)) {
                    Wish granted = wish;
                    gameToFocus = granted.game;
                    select(computer.uuid, granted.byUser, granted.newlyPaired, granted.allGames);
                    showCardOf(computer.uuid);
                    return;
                }
            }
            if (savedReported) {
                // A shortcut to a PC that was removed
                wish = null;
            }
        }
        if (selected == null && wish == null && savedReported) {
            String uuid = HomeSelection.initial(list, homePrefs().getString(HomeContract.LAST_CONSOLE_PREF, null));
            if (uuid != null) {
                select(uuid, false, false, false);
                showCardOf(uuid);
            }
        }
    }

    private void select(String uuid, boolean byUser, boolean newlyPaired, boolean allGames) {
        wish = null;
        if (games != null) {
            games.close();
        }
        selected = uuid;
        unpairedHandled = false;
        games = new HomeGames(activity, this, uuid, allGames, shortcuts, names, background, gate);
        // Not before: it draws the page
        gate.cancel();
        ComputerDetails computer = computers.get(uuid);
        if (computer != null) {
            games.onComputer(computer, games.parse(computer));
        }
        if (updating) {
            games.startPolling();
        }
        if (byUser) {
            remember(uuid, newlyPaired);
        }
    }

    private void remember(String uuid, boolean newlyPaired) {
        homePrefs().edit().putString(HomeContract.LAST_CONSOLE_PREF, uuid).apply();
        ComputerDetails computer = computers.get(uuid);
        if (computer != null) {
            background.execute(() -> {
                // The user chose it, so it gets a launcher shortcut even if there are many
                shortcuts.createPcShortcut(computer, true, newlyPaired);
                shortcuts.reportComputerShortcutUsed(computer);
            });
        }
    }

    @Override
    public void onConsolePressed(String uuid) {
        gate.cancel();
        ComputerDetails computer = computers.get(uuid);
        if (computer == null) {
            return;
        }
        switch (ConsoleStatus.of(computer)) {
            case CHECKING:
            case OFFLINE:
                onConsoleMenu(uuid);
                break;
            case NOT_PAIRED:
                pairing.pair(computer, null, null);
                break;
            default:
                if (uuid.equals(selected) && games != null && !games.showHidden) {
                    wish = null;
                    remember(uuid, false);
                } else {
                    select(uuid, true, false, false);
                    refresh();
                }
        }
    }

    @Override
    public void onConsoleMenu(String uuid) {
        gate.cancel();
        ComputerDetails computer = computers.get(uuid);
        if (computer != null) {
            menu.open(computer, statusText(computer));
        }
    }

    @Override
    public void showAllGames(String uuid) {
        select(uuid, true, false, true);
        refresh();
    }

    @Override
    public void onPaired(ComputerDetails computer) {
        if (computers.containsKey(computer.uuid)) {
            select(computer.uuid, true, true, false);
            focusIsTheUsers();
            showCardOf(computer.uuid);
            refresh();
            // A link pairs a PC wherever the focus is
            focusOn(() -> page.card(cards.positionOf(computer.uuid)));
        }
    }

    @Override
    public void remove(ComputerDetails computer) {
        ComputerManagerBinder binder = updates.binder();
        if (binder == null) {
            return;
        }
        binder.removeComputer(computer);

        activity.getSharedPreferences(HomeContract.HIDDEN_APPS_PREF_FILENAME, Context.MODE_PRIVATE)
                .edit().remove(computer.uuid).apply();
        if (computer.uuid.equals(homePrefs().getString(HomeContract.LAST_CONSOLE_PREF, null))) {
            homePrefs().edit().remove(HomeContract.LAST_CONSOLE_PREF).apply();
        }
        String reason = activity.getString(R.string.scut_deleted_pc);
        background.execute(() -> {
            new DiskAssetLoader(activity).deleteAssetsForComputer(computer.uuid);
            shortcuts.disableComputerShortcut(computer, reason);
        });

        computers.remove(computer.uuid);
        if (computer.uuid.equals(selected)) {
            if (games != null) {
                games.close();
            }
            games = null;
            selected = null;
        }
        refresh();
    }

    // Games

    @Override
    public void onGamePressed(GameList.Entry game, @Nullable Bitmap art) {
        if (games != null) {
            games.press(game, art);
        }
    }

    @Override
    public void onGameMenu(GameList.Entry game, @Nullable Bitmap art) {
        gate.cancel();
        if (games != null) {
            games.openMenu(game, art);
        }
    }

    @Override
    public void onGamesChanged() {
        refresh();
    }

    @Override
    public PreferenceConfiguration prefs() {
        return prefs;
    }

    @Nullable
    @Override
    public ComputerDetails computer(String uuid) {
        return computers.get(uuid);
    }

    @Override
    public int coverWidth() {
        return page.coverWidth();
    }

    @Nullable
    @Override
    public ComputerManagerBinder binder() {
        return updates.binder();
    }

    @Override
    public void startUpdates() {
        updates.startUpdates();
    }

    @Override
    public void stopUpdates() {
        updates.stopUpdates();
    }

    @Override
    public void onWaitChanged() {
        backDropsStart.setEnabled(gate.isWaiting());
        refresh();
    }

    // What is seen

    private String statusText(ComputerDetails computer) {
        if (gate.isShownFor(computer.uuid)) {
            return activity.getString(R.string.home_state_checking);
        }
        switch (ConsoleStatus.of(computer)) {
            case CHECKING:
                return activity.getString(R.string.home_state_checking);
            case OFFLINE:
                return activity.getString(R.string.home_state_off);
            case NOT_PAIRED:
                return activity.getString(R.string.home_state_not_paired);
            case RUNNING:
                String game = names.get(computer.uuid, computer.runningGameId);
                return game != null ? activity.getString(R.string.home_state_running, game)
                        : activity.getString(R.string.home_state_running_unnamed);
            default:
                return activity.getString(R.string.home_state_online);
        }
    }

    /** Draws what changed. It runs at every poll, and most of them change nothing. */
    private void refresh() {
        List<ComputerDetails> list = sorted();
        choose(list);

        // Before the lists change: what has the focus, and where it is
        RecyclerView.ViewHolder focusedItem = focusedItem(page);
        int gamePosition = focusedItem == null ? RecyclerView.NO_POSITION : focusedItem.getBindingAdapterPosition();
        GameList.Entry focusedGame = covers.gameAt(gamePosition);
        RecyclerView.ViewHolder focusedCard = focusedItem(consoleRow);
        int cardPosition = focusedCard == null ? RecyclerView.NO_POSITION : focusedCard.getBindingAdapterPosition();
        String focusedConsole = cards.uuidAt(cardPosition);

        List<ConsoleAdapter.Card> newCards = new ArrayList<>();
        for (ComputerDetails computer : list) {
            newCards.add(new ConsoleAdapter.Card(computer.uuid, computer.name, statusText(computer),
                    ConsoleStatus.of(computer) == ConsoleStatus.RUNNING, computer.uuid.equals(selected)));
        }
        cards.setCards(newCards);
        showCard();

        List<GameList.Entry> newGames = showMessageOrGames(list);
        covers.setGames(newGames, games == null ? null : games.loader());
        covers.setCheckedGame(selected != null && gate.isShownFor(selected) ? gate.shownGame() : 0);

        if (starting) {
            starting = !isStartSettled();
            focusOn(this::whenLost);
        } else if (focusedGame != null && focusedGame.running && !isRunning(newGames, focusedGame)) {
            // It ended, and goes back to its place among the others. The focus doesn't follow it down there.
            focusOn(newGames.isEmpty() ? this::selectedCard : () -> page.item(HomePage.FIRST_GAME));
        } else if (focusedGame != null && covers.positionOf(focusedGame.app.getAppId()) == RecyclerView.NO_POSITION) {
            // Its PC went away, or only the game did: then the one that took its place
            GameList.Entry neighbour = newGames.isEmpty() ? null
                    : newGames.get(Math.min(gamePosition - HomePage.FIRST_GAME, newGames.size() - 1));
            focusOn(neighbour == null ? this::selectedCard : () -> page.item(covers.positionOf(neighbour.app.getAppId())));
        } else if (focusedConsole != null && cards.positionOf(focusedConsole) == RecyclerView.NO_POSITION) {
            focusOn(() -> {
                View card = page.card(Math.min(cardPosition, cards.getItemCount() - 1));
                return card != null ? card : page.addButton();
            });
        }
    }

    private static boolean isRunning(List<GameList.Entry> games, GameList.Entry game) {
        for (GameList.Entry entry : games) {
            if (entry.app.getAppId() == game.app.getAppId()) {
                return entry.running;
            }
        }
        return false;
    }

    /** Fills what is between the PCs and the games, and returns the games to show. */
    private List<GameList.Entry> showMessageOrGames(List<ComputerDetails> list) {
        boolean noConsoles = list.isEmpty() && savedReported;
        show(empty, noConsoles);
        show(consoleRow, !list.isEmpty());

        ComputerDetails computer = selected == null ? null : computers.get(selected);
        String name = computer != null ? computer.name : wish != null ? wish.name : null;
        show(gamesTitle, name != null);
        if (name != null) {
            setText(gamesTitle, activity.getString(R.string.home_games_on, name));
        }

        List<GameList.Entry> visible = Collections.emptyList();
        int text = 0, more = 0;
        if (computer == null) {
            text = noConsoles ? 0 : wish != null || !savedReported ? R.string.home_state_checking : R.string.home_choose;
        } else {
            switch (ConsoleStatus.of(computer)) {
                case OFFLINE:
                    text = R.string.home_state_off;
                    more = R.string.home_off_next;
                    break;
                case NOT_PAIRED:
                    text = R.string.home_state_not_paired;
                    break;
                default:
                    // Also while checking: after a stream the games are still there
                    visible = games.visible();
                    if (!games.isLoaded()) {
                        text = ConsoleStatus.of(computer) == ConsoleStatus.CHECKING ? R.string.home_state_checking : R.string.home_loading;
                    } else if (visible.isEmpty()) {
                        text = games.hasOnlyHidden() ? R.string.home_only_hidden : R.string.home_no_games;
                    }
            }
        }
        show(message, text != 0);
        if (text != 0) {
            setText(message, activity.getString(text));
        }
        show(messageMore, more != 0);
        if (more != 0) {
            setText(messageMore, activity.getString(more));
        }
        return visible;
    }

    private static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    /** Setting the same text would measure the page again. */
    private static void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }

    /** From now on, until the user does something. Not while the row moves under a finger. */
    private void showCardOf(String uuid) {
        cardToShow = consoleRow.getScrollState() == RecyclerView.SCROLL_STATE_IDLE ? uuid : null;
        shownPosition = RecyclerView.NO_POSITION;
    }

    /** After the cards have their new places and before they are drawn, and only if the card has moved. */
    private void showCard() {
        int position = cards.positionOf(cardToShow);
        if (position == RecyclerView.NO_POSITION || position == shownPosition) {
            return;
        }
        shownPosition = position;
        OneShotPreDrawListener.add(page, () -> {
            // What has the focus stays in sight before anything else
            if (cardToShow != null && !consoleRow.hasFocus() && consoleRow.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                showingCard = true;
                consoleRow.show(cards.positionOf(cardToShow));
                showingCard = false;
            }
        });
        page.invalidate();
    }

    // Focus

    @Nullable
    private static RecyclerView.ViewHolder focusedItem(RecyclerView list) {
        View focused = list.findFocus();
        return focused == null || focused == list ? null : list.findContainingViewHolder(focused);
    }

    @Nullable
    private GameList.Entry focusedGame() {
        RecyclerView.ViewHolder item = focusedItem(page);
        return item == null ? null : covers.gameAt(item.getBindingAdapterPosition());
    }

    @Override
    public int consoleToEnter() {
        return Math.max(0, cards.positionOf(selected));
    }

    private View selectedCard() {
        View card = page.card(consoleToEnter());
        return card != null ? card : page.addButton();
    }

    /** Where the focus starts: where it was before, else on the running game, else on the PC. */
    @Override
    public View whenLost() {
        View before = buttonToFocus != null ? page.button(buttonToFocus)
                : consoleToFocus != null ? page.card(cards.positionOf(consoleToFocus)) : null;
        if (before != null) {
            return before;
        }
        ComputerDetails computer = selected == null ? null : computers.get(selected);
        int game = gameToFocus != 0 ? gameToFocus : computer == null ? 0 : computer.runningGameId;
        View cover = game == 0 ? null : page.item(covers.positionOf(game));
        return cover != null ? cover : selectedCard();
    }

    private boolean isStartSettled() {
        if (consoleToFocus != null && !savedReported) {
            return false;
        }
        ComputerDetails computer = selected == null ? null : computers.get(selected);
        if (computer == null) {
            return false;
        }
        switch (ConsoleStatus.of(computer)) {
            case CHECKING:
                return false;
            case RUNNING:
                return games.isLoaded();
            case ONLINE:
                return gameToFocus == 0 || games.isLoaded();
            default:
                return true;
        }
    }

    /**
     * Moves the focus when the page has its new shape and before it is drawn, so it is never seen elsewhere. With a
     * finger there is no focus.
     */
    private void focusOn(Target target) {
        nextFocus = target;
        if (focusScheduled) {
            return;
        }
        focusScheduled = true;
        OneShotPreDrawListener.add(page, () -> {
            focusScheduled = false;
            Target now = nextFocus;
            nextFocus = null;
            View view = now == null || page.isInTouchMode() ? null : now.find();
            if (view != null && !view.isFocused()) {
                view.requestFocus();
            }
        });
        page.invalidate();
    }
}
