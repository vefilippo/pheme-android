package com.limelight.streammenu;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;

import com.limelight.R;
import com.limelight.streammenu.StreamMenuModel.Effect;
import com.limelight.streammenu.StreamMenuModel.Id;
import com.limelight.streammenu.StreamMenuModel.Level;
import com.limelight.streammenu.StreamMenuModel.Section;
import com.limelight.streammenu.StreamMenuModel.SectionId;
import com.limelight.ui.kit.Device;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.ScreenMargins;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The menu over the running game: a row of tiles at the bottom, which grows upwards. Its views carry what they stand
 * for as their tag: an {@link Id}, or the position of a row in a list.
 *
 * <p>It closes by itself when its screen is no longer visible, or one of its activities is destroyed.
 */
public final class StreamMenuDialog extends AppCompatDialog {
    /** Plugging a headset in, or the app taking hold of it, isn't announced for everything shown here. */
    private static final long REFRESH_MS = 1000;

    private final AppCompatActivity host;
    private final List<Activity> owners;
    private final StreamMenuActions actions;
    private final Runnable onClosed;
    private final StreamMenuModel model;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final TextView title, pc, back;
    private final View dot, scroll, divider;
    private final ViewGroup panel, tiles;

    private List<String> rows = new ArrayList<>();
    /** The row of what is in use, or -1. */
    private int markedRow = -1;
    private List<Id> shownTiles = new ArrayList<>();
    /** Describes what the panel shows, to leave it alone when nothing changed. */
    private String shownPanel = "";
    private int shownLevel;

    private final Set<Long> pressed = new HashSet<>();
    private final StartGesture startGesture = new StartGesture();

    /**
     * @param onClosed   runs once when an opened menu closes, whatever closed it, and before the picked action
     * @param alsoTiedTo activities besides the host whose end closes the menu
     */
    public StreamMenuDialog(AppCompatActivity host, StreamMenuActions actions, Runnable onClosed, Activity... alsoTiedTo) {
        super(Device.withTvLook(host), R.style.Theme_Opossum_Dialog);
        this.host = host;
        this.actions = actions;
        this.onClosed = onClosed;
        owners = new ArrayList<>(Arrays.asList(alsoTiedTo));
        owners.add(host);
        model = new StreamMenuModel(actions.state());

        setContentView(R.layout.op_stream_menu);
        title = findViewById(R.id.op_menu_title);
        dot = findViewById(R.id.op_menu_dot);
        pc = findViewById(R.id.op_menu_pc);
        back = findViewById(R.id.op_menu_back);
        scroll = findViewById(R.id.op_menu_scroll);
        panel = findViewById(R.id.op_menu_panel);
        divider = findViewById(R.id.op_menu_divider);
        tiles = findViewById(R.id.op_menu_tiles);

        FocusOutline.apply(back, R.drawable.op_focus_pill);
        back.setOnClickListener(v -> goBack());
        View outside = findViewById(R.id.op_menu_outside);
        ScreenMargins.keep(outside);
        outside.setOnClickListener(v -> dismiss());
        // A click listener makes a view focusable
        outside.setFocusable(false);

        Window window = getWindow();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        window.setGravity(Gravity.BOTTOM);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setCanceledOnTouchOutside(true);
    }

    /**
     * False, and nothing more happens, if its screen isn't visible or one of its activities is on its way out. The menu
     * blocks the game's input, so it must never be open unseen.
     */
    public boolean open() {
        if (!host.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) return false;
        for (Activity owner : owners) {
            if (owner.isFinishing() || owner.isDestroyed()) return false;
        }
        // The window with the focus decides about the system bars, so over the stream they would come back
        getWindow().getDecorView().setSystemUiVisibility(host.getWindow().getDecorView().getSystemUiVisibility());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) copyHiddenBars(host.getWindow(), getWindow());
        host.getApplication().registerActivityLifecycleCallbacks(whenGone);
        render();
        show();
        focusFirst();
        handler.postDelayed(refresh, REFRESH_MS);
        return true;
    }

    /** The flags above don't tell of bars hidden through the newer controller, as on the external display's screen. */
    @RequiresApi(Build.VERSION_CODES.R)
    static void copyHiddenBars(Window from, Window to) {
        WindowInsets shown = from.getDecorView().getRootWindowInsets();
        WindowInsetsController source = from.getInsetsController(), target = to.getInsetsController();
        if (shown == null || source == null || target == null) return;
        target.setSystemBarsBehavior(source.getSystemBarsBehavior());
        for (int bar : new int[]{WindowInsets.Type.statusBars(), WindowInsets.Type.navigationBars()}) {
            if (!shown.isVisible(bar)) target.hide(bar);
        }
    }

    @Override
    public void dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(this::dismiss);
            return;
        }
        if (!isShowing()) return;
        handler.removeCallbacksAndMessages(null);
        super.dismiss();
        host.getApplication().unregisterActivityLifecycleCallbacks(whenGone);
        onClosed.run();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            StreamMenuState now = actions.state();
            // Behind is the video: with nothing new, leave the views and the screen alone
            if (!now.equals(model.state()) || actions.headsetLevel() != shownLevel) render(now);
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    // Keys

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        int key = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_MULTIPLE || isForAndroid(key)) return super.dispatchKeyEvent(event);
        if (!beganHere(event) || isMenuKey(event)) return true;
        if (key == KeyEvent.KEYCODE_BUTTON_A) {
            if (getCurrentFocus() == null) {
                // After a touch or a mouse click nothing has the focus. Arrows bring it back by themselves, A doesn't.
                if (event.getAction() == KeyEvent.ACTION_UP) focusFirst(true);
                return true;
            }
            return super.dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                    KeyEvent.KEYCODE_DPAD_CENTER, event.getRepeatCount(), event.getMetaState(), event.getDeviceId(),
                    event.getScanCode(), event.getFlags(), event.getSource()));
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.hasNoModifiers()) {
            if ((key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)
                    && moveAlongColumn(key == KeyEvent.KEYCODE_DPAD_DOWN)) return true;
            if ((key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)
                    && moveAlongTiles(key == KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
        }
        // Android would turn an unused button into OK or Back
        return KeyEvent.isGamepadButton(key) || super.dispatchKeyEvent(event);
    }

    /**
     * A key that went to the game's window: on another display, or just before this window got the focus. It can only
     * go back or close, because the arrows don't work from there. False if the key is for Android.
     */
    public boolean keyFromGame(KeyEvent event) {
        if (isForAndroid(event.getKeyCode())) return false;
        if (event.getAction() != KeyEvent.ACTION_MULTIPLE && beganHere(event)) isMenuKey(event);
        return true;
    }

    /** False for the rest of a press that began before the menu opened. */
    private boolean beganHere(KeyEvent event) {
        long press = ((long) event.getDeviceId() << 32) | event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_UP) return pressed.remove(press);
        if (event.getRepeatCount() == 0) pressed.add(press);
        return pressed.contains(press);
    }

    /** Keys with a meaning of their own here. They act when they come up, so nothing of the press is left for the game. */
    private boolean isMenuKey(KeyEvent event) {
        boolean up = event.getAction() == KeyEvent.ACTION_UP;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                if (up && !event.isCanceled()) goBack();
                return true;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_MENU:
                if (startGesture.onKey(event)) dismiss();
                return true;
            default:
                return false;
        }
    }

    private static boolean isForAndroid(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_STOP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                return true;
            default:
                return false;
        }
    }

    /** Back from a gesture or the navigation bar. */
    @Override
    public void onBackPressed() {
        goBack();
    }

    // Picks

    private void goBack() {
        if (!isShowing()) return;
        Id leaving = model.subject();
        int row = model.position();
        if (!model.back()) {
            dismiss();
            return;
        }
        render();
        focus(row >= 0 ? (Object) row : leaving);
    }

    private void pick(Id id) {
        // A second tap can still arrive after the first one closed the menu
        if (!isShowing()) return;
        Effect effect = model.pick(id);
        if (effect == Effect.CLOSE) {
            dismiss();
            actions.run(id);
        } else if (effect == Effect.STAY) {
            actions.toggle(id);
            render();
        } else {
            showLevel();
        }
    }

    private void pickRow(int position) {
        if (!isShowing()) return;
        Id list = model.subject();
        if (model.pickRow(position) == Effect.SHOW) {
            showLevel();
            return;
        }
        dismiss();
        if (list == Id.SEND_KEYS) actions.sendKeys(position);
        else actions.setMouseMode(position);
    }

    private void yes() {
        if (!isShowing()) return;
        Id subject = model.subject();
        int position = model.position();
        dismiss();
        if (subject == Id.QUIT) actions.quit();
        else actions.runCommand(position);
    }

    private void showLevel() {
        if (model.level() == Level.LIST) {
            // Read once: a position has to mean what is on screen
            markedRow = model.subject() == Id.MOUSE_MODE ? actions.mouseModePosition() : -1;
            if (model.subject() == Id.SEND_KEYS) rows = actions.keyNames();
            else if (model.subject() == Id.MOUSE_MODE) rows = actions.mouseModeNames();
            else rows = model.state().pcCommands;
        }
        render();
        scroll.scrollTo(0, 0);
        switch (model.level()) {
            case LIST: focus(rows.isEmpty() ? back : findTag(Math.max(markedRow, 0))); break;
            case VOLUME: focus(findViewById(R.id.op_menu_volume)); break;
            case QUESTION: focus(findViewById(R.id.op_question_no)); break;
            default: focus(Id.MORE); break;
        }
    }

    // Focus

    @Nullable
    private View findTag(Object tag) {
        View view = panel.findViewWithTag(tag);
        return view != null ? view : tiles.findViewWithTag(tag);
    }

    private void focus(Object tag) {
        focus(findTag(tag));
    }

    private void focus(@Nullable View view) {
        if (view == null || !view.requestFocus()) return;
        view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
    }

    private void focusFirst() {
        StreamMenuState state = model.state();
        focusFirst(state.tv || state.openedByController);
    }

    /** @param withKeys keys are in use, even if the last thing used was a mouse or a finger: the focus has to show */
    private void focusFirst(boolean withKeys) {
        View first = tiles.getVisibility() == View.VISIBLE ? tiles.getChildAt(0) : panel;
        if (withKeys) {
            first.requestFocusFromTouch();
        } else {
            first.requestFocus();
        }
    }

    /**
     * Up and Down under More: along the column, then on to the tiles, and from the tiles into the column above. Android
     * would go to whatever is nearest, which is in another column where columns have different lengths, and from the
     * tiles to entries that are scrolled out of sight behind them. Here and not in focusSearch(), because a page that
     * scrolls looks for the next view by itself.
     *
     * @return false if Android should find the way
     */
    private boolean moveAlongColumn(boolean down) {
        View from = getCurrentFocus();
        if (model.level() != Level.EXPANDED || from == null) return false;
        ViewGroup columns = (ViewGroup) panel.getChildAt(0);
        View to;
        if (from.getParent() == tiles) {
            to = nearest(from, tilesInNextRow(from, down));
            // Nothing is below the last tiles
            if (to == null && down) return true;
            if (to == null) {
                List<View> entries = entriesBelowEachOther(columns, nearest(from, children(columns)).getLeft());
                to = entries.get(entries.size() - 1);
            }
        } else {
            List<View> entries = entriesBelowEachOther(columns, ((View) from.getParent()).getLeft());
            int at = entries.indexOf(from);
            if (at < 0) return false;
            if (at == 0 && !down) {
                // Only the heading is above
                scroll.scrollTo(0, 0);
                return true;
            }
            at += down ? 1 : -1;
            to = at < entries.size() ? entries.get(at) : nearest(from, tilesInRow(tiles.getChildAt(0).getTop()));
        }
        moveTo(to, down ? View.FOCUS_DOWN : View.FOCUS_UP);
        return true;
    }

    /** Left and Right on the tiles under More, for the same reason: they stay in their row. */
    private boolean moveAlongTiles(boolean right) {
        View from = getCurrentFocus();
        if (model.level() != Level.EXPANDED || from == null || from.getParent() != tiles) return false;
        View to = null;
        for (View tile : tilesInRow(from.getTop())) {
            boolean ahead = right ? tile.getLeft() > from.getLeft() : tile.getLeft() < from.getLeft();
            if (ahead && (to == null || Math.abs(tile.getLeft() - from.getLeft()) < Math.abs(to.getLeft() - from.getLeft()))) to = tile;
        }
        if (to != null) moveTo(to, right ? View.FOCUS_RIGHT : View.FOCUS_LEFT);
        return true;
    }

    private void moveTo(View to, int direction) {
        to.playSoundEffect(SoundEffectConstants.getContantForFocusDirection(direction));
        focus(to);
    }

    private List<View> tilesInRow(int top) {
        List<View> row = new ArrayList<>();
        for (View tile : children(tiles)) {
            if (tile.getTop() == top) row.add(tile);
        }
        return row;
    }

    /** Empty if there is no row below, or above. */
    private List<View> tilesInNextRow(View from, boolean down) {
        View next = null;
        for (View tile : children(tiles)) {
            boolean ahead = down ? tile.getTop() > from.getTop() : tile.getTop() < from.getTop();
            if (ahead && (next == null || Math.abs(tile.getTop() - from.getTop()) < Math.abs(next.getTop() - from.getTop()))) next = tile;
        }
        return next == null ? new ArrayList<>() : tilesInRow(next.getTop());
    }

    private static List<View> children(ViewGroup group) {
        List<View> children = new ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) children.add(group.getChildAt(i));
        return children;
    }

    /** The entries of all columns at this place, from top to bottom: on a narrow screen there are columns below columns. */
    private static List<View> entriesBelowEachOther(ViewGroup columns, int left) {
        List<View> entries = new ArrayList<>();
        for (int i = 0; i < columns.getChildCount(); i++) {
            ViewGroup column = (ViewGroup) columns.getChildAt(i);
            if (column.getLeft() != left) continue;
            for (int j = 0; j < column.getChildCount(); j++) {
                // The headings have no tag
                if (column.getChildAt(j).getTag() != null) entries.add(column.getChildAt(j));
            }
        }
        return entries;
    }

    /** The one whose middle is the least to the left or right of the view's, or null if there are none. */
    @Nullable
    private static View nearest(View view, List<View> others) {
        View nearest = null;
        for (View other : others) {
            if (nearest == null || Math.abs(middle(other) - middle(view)) < Math.abs(middle(nearest) - middle(view))) nearest = other;
        }
        return nearest;
    }

    private static int middle(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[0] + view.getWidth() / 2;
    }

    // Drawing

    private void render() {
        render(actions.state());
    }

    private void render(StreamMenuState state) {
        model.update(state);
        shownLevel = actions.headsetLevel();
        Level level = model.level();
        boolean main = level == Level.ROW || level == Level.EXPANDED;
        boolean hadFocus = getCurrentFocus() != null;
        View focused = getCurrentFocus();
        Object focusedTag = focused == null ? null : focused.getTag();

        boolean pcKnown = state.pcName != null && !state.pcName.isEmpty();
        boolean gameKnown = state.gameName != null && !state.gameName.isEmpty();
        title.setText(main ? (gameKnown ? state.gameName : state.pcName) : getContext().getString(headingOf(model.subject())));
        // A question has a title of its own
        ((View) title.getParent()).setVisibility(level == Level.QUESTION ? View.GONE : View.VISIBLE);
        pc.setText(state.pcName);
        // Keeps its room, because it pushes Back to the far side
        pc.setVisibility(main && pcKnown && gameKnown ? View.VISIBLE : View.INVISIBLE);
        dot.setVisibility(pc.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
        back.setVisibility(level == Level.VOLUME && state.touch || level == Level.LIST && (state.touch || rows.isEmpty())
                ? View.VISIBLE : View.GONE);

        renderTiles(state, level);
        tiles.setVisibility(main ? View.VISIBLE : View.GONE);
        divider.setVisibility(level == Level.EXPANDED ? View.VISIBLE : View.GONE);
        scroll.setVisibility(level == Level.ROW ? View.GONE : View.VISIBLE);
        renderPanel(state, level);

        if (!hadFocus) return;
        View now = getCurrentFocus();
        if (now == null || (focusedTag != null && !focusedTag.equals(now.getTag()))) {
            View same = focusedTag == null ? null : findTag(focusedTag);
            if (same != null && same.isShown()) focus(same);
            else if (now == null || main) focusFirst();
        }
    }

    private void renderTiles(StreamMenuState state, Level level) {
        List<Id> ids = StreamMenuModel.tiles(state);
        if (!ids.equals(shownTiles)) {
            shownTiles = ids;
            tiles.removeAllViews();
            for (Id id : ids) {
                View tile = getLayoutInflater().inflate(R.layout.op_stream_menu_tile, tiles, false);
                if (id == Id.LEAVE) tile.setBackgroundResource(R.drawable.op_tile_primary);
                FocusOutline.apply(tile, R.drawable.op_focus_control);
                tile.setTag(id);
                tile.setOnClickListener(v -> pick(id));
                tiles.addView(tile);
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            ViewGroup tile = (ViewGroup) tiles.getChildAt(i);
            TextView name = (TextView) tile.getChildAt(0), hint = (TextView) tile.getChildAt(1);
            switch (ids.get(i)) {
                case SOUND:
                    setTile(name, hint, R.string.stream_menu_sound, state.soundOnTv ? R.string.stream_menu_sound_tv : R.string.stream_menu_sound_headset);
                    break;
                case FIX_PICTURE:
                    setTile(name, hint, R.string.stream_menu_fix_picture, R.string.stream_menu_fix_picture_hint);
                    break;
                case STATS:
                    setTile(name, hint, R.string.stream_menu_stats, onOff(state.statsOn));
                    break;
                case PHONE:
                    setTile(name, hint, R.string.stream_menu_phone, R.string.stream_menu_phone_hint);
                    break;
                case MORE:
                    boolean less = level == Level.EXPANDED;
                    setTile(name, hint, less ? R.string.stream_menu_less : R.string.stream_menu_more,
                            less ? R.string.stream_menu_less_hint : R.string.stream_menu_more_hint);
                    setArrow(name, less ? R.drawable.op_arrow_down : R.drawable.op_arrow_up);
                    break;
                case LEAVE:
                    setTile(name, hint, R.string.stream_menu_leave, R.string.stream_menu_leave_hint);
                    int onAccent = ContextCompat.getColor(getContext(), R.color.op_on_accent);
                    name.setTextColor(onAccent);
                    hint.setTextColor(onAccent);
                    break;
                default:
                    throw new IllegalStateException(ids.get(i).name());
            }
        }
    }

    private static void setTile(TextView name, TextView hint, @StringRes int nameText, @StringRes int hintText) {
        name.setText(nameText);
        hint.setText(hintText);
    }

    private void setArrow(TextView name, @DrawableRes int arrow) {
        name.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, AppCompatResources.getDrawable(getContext(), arrow), null);
    }

    private void renderPanel(StreamMenuState state, Level level) {
        List<Section> sections = level == Level.EXPANDED ? StreamMenuModel.sections(state) : new ArrayList<>();
        StringBuilder content = new StringBuilder(level + " " + model.subject() + " " + model.position());
        for (Section section : sections) {
            content.append('\n').append(section.id);
            for (Id id : section.items) content.append(' ').append(id).append('=').append(valueOf(id, state));
        }
        boolean changed = !content.toString().equals(shownPanel);
        shownPanel = content.toString();
        if (changed) {
            panel.removeAllViews();
            switch (level) {
                case EXPANDED: addSections(sections, state); break;
                case LIST: addRows(); break;
                case VOLUME: addVolume(); break;
                case QUESTION: addQuestion(state); break;
                default: break;
            }
        } else if (level == Level.VOLUME) {
            // The headset's own wheel moves it too
            SeekBar bar = findViewById(R.id.op_menu_volume);
            if (!bar.isPressed()) bar.setProgress(shownLevel);
            showPercent(state);
        }
    }

    /** Short sections share a column, as in the design: on a TV everything is in sight at once. */
    private static int columnOf(SectionId section) {
        switch (section) {
            case CLIPBOARD:
            case SOUND_AND_VOICE:
                return 0;
            case PICTURE:
            case TOUCH:
                return 1;
            case KEYBOARD_AND_MOUSE:
                return 2;
            default:
                return 3;
        }
    }

    private void addSections(List<Section> sections, StreamMenuState state) {
        LayoutInflater inflater = getLayoutInflater();
        LinearLayout[] columns = new LinearLayout[4];
        for (Section section : sections) {
            int at = columnOf(section.id);
            if (columns[at] == null) {
                columns[at] = new LinearLayout(getContext());
                columns[at].setOrientation(LinearLayout.VERTICAL);
                columns[at].setClipChildren(false);
            }
            TextView heading = (TextView) inflater.inflate(R.layout.op_stream_menu_heading, columns[at], false);
            heading.setText(headingOf(section));
            columns[at].addView(heading);
            for (Id id : section.items) {
                TextView row = addRow(columns[at], id, v -> pick(id));
                String name = getContext().getString(nameOf(id)), value = valueOf(id, state);
                SpannableStringBuilder text = new SpannableStringBuilder(name);
                if (value != null) {
                    text.append(' ').append(value);
                    text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(getContext(), R.color.op_text_muted)),
                            name.length(), text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                row.setText(text);
                if (id == Id.QUIT) row.setTextColor(ContextCompat.getColor(getContext(), R.color.op_danger));
            }
        }
        ViewGroup all = addColumns();
        for (LinearLayout column : columns) {
            if (column != null) all.addView(column);
        }
    }

    private ViewGroup addColumns() {
        ColumnsLayout columns = new ColumnsLayout(getContext(),
                getContext().getResources().getDimensionPixelSize(R.dimen.stream_menu_column_min_width), 0);
        panel.addView(columns, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return columns;
    }

    private TextView addRow(ViewGroup parent, Object tag, View.OnClickListener onClick) {
        TextView row = (TextView) getLayoutInflater().inflate(R.layout.op_stream_menu_row, parent, false);
        FocusOutline.apply(row, R.drawable.op_focus_control);
        row.setTag(tag);
        row.setOnClickListener(onClick);
        parent.addView(row);
        return row;
    }

    private void addRows() {
        if (rows.isEmpty()) {
            TextView empty = (TextView) getLayoutInflater().inflate(R.layout.op_stream_menu_empty, panel, false);
            empty.setText(model.subject() == Id.PC_COMMANDS ? R.string.stream_menu_no_commands : R.string.stream_menu_no_keys);
            panel.addView(empty);
            return;
        }
        ViewGroup columns = addColumns();
        for (int i = 0; i < rows.size(); i++) {
            int position = i;
            TextView row = addRow(columns, position, v -> pickRow(position));
            row.setText(rows.get(i));
            if (i == markedRow) mark(row);
        }
    }

    private void mark(TextView row) {
        // For screen readers
        row.setSelected(true);
        row.setBackgroundResource(R.drawable.op_tile);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, AppCompatResources.getDrawable(getContext(), R.drawable.op_tick), null);
        row.setCompoundDrawablePadding(getContext().getResources().getDimensionPixelSize(R.dimen.stream_menu_row_padding));
    }

    private void addVolume() {
        getLayoutInflater().inflate(R.layout.op_stream_menu_volume, panel);
        SeekBar bar = findViewById(R.id.op_menu_volume);
        FocusOutline.apply(bar, R.drawable.op_focus_control);
        bar.setMax(actions.maxHeadsetLevel());
        bar.setKeyProgressIncrement(1);
        bar.setProgress(actions.headsetLevel());
        bar.setContentDescription(getContext().getString(R.string.stream_menu_headset_volume));
        showPercent(model.state());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int level, boolean fromUser) {
                if (fromUser) {
                    actions.setHeadsetLevel(level);
                    showPercent(actions.state());
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void showPercent(StreamMenuState state) {
        TextView label = findViewById(R.id.op_menu_volume_label);
        label.setText(getContext().getString(R.string.stream_menu_percent, state.headsetPercent));
    }

    private void addQuestion(StreamMenuState state) {
        getLayoutInflater().inflate(R.layout.op_stream_menu_question, panel);
        TextView question = findViewById(R.id.op_question_title), message = findViewById(R.id.op_question_message);
        TextView no = findViewById(R.id.op_question_no), yes = findViewById(R.id.op_question_yes);
        if (model.subject() == Id.QUIT) {
            boolean named = state.gameName != null && !state.gameName.isEmpty();
            question.setText(named ? getContext().getString(R.string.stream_menu_quit_title, state.gameName)
                    : getContext().getString(R.string.stream_menu_quit_title_no_name));
            message.setText(R.string.stream_menu_quit_message);
            yes.setText(R.string.stream_menu_quit_yes);
            yes.setBackgroundResource(R.drawable.op_pill_danger);
            yes.setTextColor(ContextCompat.getColor(getContext(), R.color.op_danger));
        } else {
            question.setText(getContext().getString(R.string.stream_menu_command_title, rows.get(model.position())));
            message.setText(R.string.stream_menu_command_message);
            yes.setText(R.string.stream_menu_command_yes);
        }
        FocusOutline.apply(no, R.drawable.op_focus_pill);
        FocusOutline.apply(yes, R.drawable.op_focus_pill);
        no.setOnClickListener(v -> goBack());
        yes.setOnClickListener(v -> yes());
    }

    // Words

    @StringRes
    private static int headingOf(Section section) {
        switch (section.id) {
            case CLIPBOARD: return R.string.stream_menu_section_clipboard;
            case SOUND_AND_VOICE:
                if (section.items.size() > 1) return R.string.stream_menu_section_sound_voice;
                return section.items.get(0) == Id.HEADSET_VOLUME ? R.string.stream_menu_section_sound : R.string.stream_menu_section_voice;
            case PICTURE: return R.string.stream_menu_section_picture;
            case KEYBOARD_AND_MOUSE: return R.string.stream_menu_section_keyboard;
            case TOUCH: return R.string.stream_menu_section_touch;
            default: return R.string.stream_menu_section_pc;
        }
    }

    /** The heading of a list, the volume or a question. */
    @StringRes
    private static int headingOf(Id subject) {
        switch (subject) {
            case SEND_KEYS: return R.string.stream_menu_send_keys_title;
            case MOUSE_MODE: return R.string.stream_menu_mouse_mode_title;
            case PC_COMMANDS: return R.string.stream_menu_pc_commands_title;
            default: return nameOf(subject);
        }
    }

    @StringRes
    private static int nameOf(Id id) {
        switch (id) {
            case CLIPBOARD_GET: return R.string.stream_menu_clipboard_get;
            case CLIPBOARD_SEND: return R.string.stream_menu_clipboard_send;
            case HEADSET_VOLUME: return R.string.stream_menu_headset_volume;
            case VOICE_BADGE: return R.string.stream_menu_voice_badge;
            case ZOOM: return R.string.stream_menu_zoom;
            case ROTATE: return R.string.stream_menu_rotate;
            case SEND_KEYS: return R.string.stream_menu_send_keys;
            case MOUSE_MODE: return R.string.stream_menu_mouse_mode;
            case SHOW_KEYBOARD: return R.string.stream_menu_show_keyboard;
            case FULL_KEYBOARD: return R.string.stream_menu_full_keyboard;
            case TASK_MANAGER: return R.string.stream_menu_task_manager;
            case CONTROLLER_MOUSE: return R.string.stream_menu_controller_mouse;
            case GAMEPAD: return R.string.stream_menu_gamepad;
            case VIRTUAL_KEYS: return R.string.stream_menu_virtual_keys;
            case FLOATING_BUTTON: return R.string.stream_menu_floating_button;
            case TOUCH_SENSITIVITY: return R.string.stream_menu_touch_sensitivity;
            case PC_COMMANDS: return R.string.stream_menu_pc_commands;
            case QUIT: return R.string.stream_menu_quit;
            default: throw new IllegalArgumentException(id.name());
        }
    }

    /** How the thing an action changes is now, if known. */
    @Nullable
    private String valueOf(Id id, StreamMenuState state) {
        switch (id) {
            case HEADSET_VOLUME: return getContext().getString(R.string.stream_menu_percent, state.headsetPercent);
            case VOICE_BADGE: return state.voiceCorner;
            case ZOOM: return getContext().getString(onOff(state.zoomOn));
            case CONTROLLER_MOUSE: return getContext().getString(onOff(state.controllerMouseOn));
            default: return null;
        }
    }

    @StringRes
    private static int onOff(boolean on) {
        return on ? R.string.stream_menu_on : R.string.stream_menu_off;
    }

    private final Application.ActivityLifecycleCallbacks whenGone = new Application.ActivityLifecycleCallbacks() {
        @Override
        public void onActivityDestroyed(@NonNull Activity destroyed) {
            if (owners.contains(destroyed)) dismiss();
        }

        @Override
        public void onActivityStopped(@NonNull Activity stopped) {
            if (stopped == host) dismiss();
        }

        @Override
        public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) {}
        @Override
        public void onActivityStarted(@NonNull Activity a) {}
        @Override
        public void onActivityResumed(@NonNull Activity a) {}
        @Override
        public void onActivityPaused(@NonNull Activity a) {}
        @Override
        public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle state) {}
    };
}
