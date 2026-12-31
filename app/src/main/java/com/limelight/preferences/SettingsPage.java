package com.limelight.preferences;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.FocusFinder;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.ui.kit.FocusOutline;

import java.util.List;

/**
 * Groups and rows: side by side where there is room, else one after the other. It also decides where the focus goes. Up
 * and Down stay among the groups, or among the rows; only the buttons at the top, if there are any, can be reached from
 * both. The group that has the focus is the one whose rows are shown.
 */
public class SettingsPage extends LinearLayout {
    interface Rows {
        @Nullable
        String keyAt(int position);

        /** The position of a visible row, or -1. */
        int positionOf(String key);
    }

    interface Listener {
        /** The rows of this group are the ones to show. The list may follow a moment later. */
        void onGroupShown(SettingsGroups group);

        /** The focus or the page has changed: {@link #canGoBack()} may say something else now. */
        void onPlaceChanged();
    }

    private LinearLayout bar;
    private TextView titleView;
    private ViewGroup buttons, groupList;
    private View groupScroller, rowFrame;

    private List<SettingsGroups> groups;
    private SettingsGroups current;
    private RecyclerView list;
    private Rows rows;
    private Listener listener;
    private CharSequence title = "";

    private boolean wide = true;
    /** The user is in the rows: on a narrow screen only they are shown. */
    private boolean opened;
    /** Where the focus was last in this group. */
    @Nullable
    private String lastRow;
    /** The focus goes into the rows as soon as they are there. */
    private boolean entering;
    /** The list still shows the rows of the group before. */
    private boolean stale, updated;
    /** Parts appear and disappear: where the focus lands meanwhile means nothing. */
    private boolean arranging;

    public SettingsPage(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        bar = findViewById(R.id.op_settings_bar);
        titleView = findViewById(R.id.op_settings_title);
        buttons = findViewById(R.id.op_settings_buttons);
        groupScroller = findViewById(R.id.op_settings_groups_scroller);
        groupList = findViewById(R.id.op_settings_groups);
        rowFrame = findViewById(R.id.op_settings_rows);
    }

    /** Call once, when the list has its adapter. */
    void setUp(List<SettingsGroups> groups, SettingsGroups current, RecyclerView list, Rows rows, Listener listener) {
        this.groups = groups;
        this.current = current;
        this.list = list;
        this.rows = rows;
        this.listener = listener;

        for (SettingsGroups group : groups) {
            TextView view = (TextView) LayoutInflater.from(getContext()).inflate(R.layout.op_settings_group, groupList, false);
            view.setText(group.title);
            FocusOutline.apply(view, R.drawable.op_focus_control);
            view.setOnClickListener(v -> {
                show(group);
                openRows();
            });
            view.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && wide && !arranging) {
                    show(group);
                }
            });
            groupList.addView(view);
        }

        list.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                if (stale) {
                    updated = true;
                    list.scrollToPosition(0);
                }
            }
        });
        groupScroller.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            // The phone was turned
            if (r - l != or - ol || b - t != ob - ot) {
                View group = currentGroup();
                group.requestRectangleOnScreen(new Rect(0, 0, group.getWidth(), group.getHeight()), true);
            }
        });
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (updated) {
                stale = updated = false;
            }
            if (entering && !stale) {
                post(this::enter);
            }
        });
        arrange();
    }

    public void setTitle(CharSequence title) {
        this.title = title;
        showTitle();
    }

    private void showTitle() {
        titleView.setText(!wide && opened ? getContext().getString(current.title) : title);
    }

    void setWide(boolean wide) {
        if (this.wide != wide) {
            this.wide = wide;
            arrange();
        }
    }

    /** Back to where the user was before the screen was made again. Before it is in a window. */
    void restore(boolean opened, @Nullable String lastRow) {
        this.opened = opened;
        this.lastRow = lastRow;
        arrange();
    }

    boolean isOpened() {
        return opened;
    }

    @Nullable
    String getLastRow() {
        return lastRow;
    }

    /** Whether Back goes to the groups. If not, it leaves. */
    boolean canGoBack() {
        return wide ? list.hasFocus() : opened;
    }

    private void show(SettingsGroups group) {
        if (group == current) {
            return;
        }
        current = group;
        lastRow = null;
        entering = false;
        stale = true;
        updated = false;
        listener.onGroupShown(group);
        markCurrent();
    }

    private void markCurrent() {
        for (int i = 0; i < groups.size(); i++) {
            groupList.getChildAt(i).setSelected(wide && groups.get(i) == current);
        }
    }

    private View currentGroup() {
        return groupList.getChildAt(Math.max(0, groups.indexOf(current)));
    }

    private void openRows() {
        if (!opened) {
            opened = true;
            arrange();
        }
        entering = true;
        enter();
    }

    void closeRows() {
        entering = false;
        opened = false;
        arrange();
        currentGroup().requestFocus();
        listener.onPlaceChanged();
    }

    private void arrange() {
        boolean hadFocus = hasFocus();
        arranging = true;
        boolean showGroups = wide || !opened, showRows = wide || opened;
        // What appears comes first, so the focus always has somewhere to go
        if (showGroups) groupScroller.setVisibility(VISIBLE);
        if (showRows) rowFrame.setVisibility(VISIBLE);
        if (!showGroups) groupScroller.setVisibility(GONE);
        if (!showRows) rowFrame.setVisibility(GONE);

        LayoutParams side = (LayoutParams) groupScroller.getLayoutParams();
        side.width = wide ? getResources().getDimensionPixelSize(R.dimen.op_settings_groups_width) : 0;
        side.weight = wide ? 0 : 1;
        side.rightMargin = getResources().getDimensionPixelSize(wide ? R.dimen.op_settings_gap : R.dimen.op_focus_outset);
        groupScroller.setLayoutParams(side);

        bar.setOrientation(wide ? HORIZONTAL : VERTICAL);
        LayoutParams titleParams = (LayoutParams) titleView.getLayoutParams();
        titleParams.width = wide ? 0 : LayoutParams.MATCH_PARENT;
        titleParams.weight = wide ? 1 : 0;
        titleView.setLayoutParams(titleParams);
        arranging = false;

        showTitle();
        markCurrent();
        if (hadFocus && !(opened ? list : groupList).hasFocus() && !buttons.hasFocus()) {
            focusPlace();
        }
        listener.onPlaceChanged();
    }

    private void focusPlace() {
        if (opened) {
            entering = true;
            enter();
        } else {
            currentGroup().requestFocus();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (groups == null || isInTouchMode() || list.hasFocus()) {
            return;
        }
        boolean wasOpened = opened;
        // The rows aren't there yet. On a narrow screen this does nothing if they are what is shown.
        currentGroup().requestFocus();
        opened = wasOpened;
        if (opened) {
            entering = true;
        }
    }

    // Into the rows

    private void enter() {
        if (!entering || stale) {
            return;
        }
        View row = rowToEnter();
        if (row != null) {
            entering = false;
            if (!isInTouchMode()) {
                row.requestFocus();
            }
        } else if (list.getChildCount() > 0 && !list.isLayoutRequested()) {
            // All of them are off
            entering = false;
        }
    }

    /** The row where the focus was, else the first that can have it. Null if they aren't laid out yet. */
    @Nullable
    private View rowToEnter() {
        int position = lastRow == null ? -1 : rows.positionOf(lastRow);
        if (position >= 0) {
            RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
            if (holder == null) {
                list.scrollToPosition(position);
                return null;
            }
            if (holder.itemView.hasFocusable()) {
                return holder.itemView;
            }
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i).hasFocusable()) {
                return list.getChildAt(i);
            }
        }
        return null;
    }

    /** A row that is in sight as a whole: the one where the focus was, else the first. */
    @Nullable
    private View rowInSight() {
        View first = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.hasFocusable() && row.getTop() >= list.getPaddingTop() && row.getBottom() <= list.getHeight() - list.getPaddingBottom()) {
                String key = rows.keyAt(list.getChildAdapterPosition(row));
                if (key != null && key.equals(lastRow)) {
                    return row;
                }
                if (first == null) {
                    first = row;
                }
            }
        }
        return first;
    }

    // Where the focus is, and where it goes

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        if (groups == null || arranging) {
            return;
        }
        if (list.hasFocus()) {
            opened = true;
            RecyclerView.ViewHolder holder = list.findContainingViewHolder(focused);
            String key = holder == null ? null : rows.keyAt(holder.getBindingAdapterPosition());
            if (key != null) {
                lastRow = key;
            }
        } else if (wide) {
            opened = false;
            entering = false;
        }
        listener.onPlaceChanged();
    }

    @Override
    public void clearChildFocus(View child) {
        super.clearChildFocus(child);
        if (groups != null) {
            listener.onPlaceChanged();
        }
    }

    /**
     * The focus comes from nowhere: the screen opens, a wheel moved the row that had it out of sight, or a key was
     * pressed after a finger was used. Android would take the first group, and that would show other rows. Among the rows
     * it would take one that is above the screen, and the list would jump to it.
     */
    @Override
    protected boolean onRequestFocusInDescendants(int direction, Rect previouslyFocusedRect) {
        if (groups != null && (wide || !opened) && currentGroup().requestFocus()) {
            return true;
        }
        if (groups != null && !wide && opened) {
            View row = rowInSight();
            if (row != null && row.requestFocus()) {
                return true;
            }
        }
        return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
    }

    /** Never null: an arrow with nowhere to go leaves the focus where it is. */
    @Override
    public View focusSearch(@NonNull View focused, int direction) {
        if (direction != FOCUS_LEFT && direction != FOCUS_RIGHT && direction != FOCUS_UP && direction != FOCUS_DOWN) {
            return super.focusSearch(focused, direction);
        }
        View next = null;
        int toRows = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? FOCUS_LEFT : FOCUS_RIGHT;
        if (buttons.hasFocus()) {
            next = direction == FOCUS_DOWN ? (opened && !wide ? rowToEnter() : currentGroup()) : within(buttons, focused, direction);
        } else if (groupList.hasFocus()) {
            if (direction == toRows) {
                if (!wide || stale || (next = rowToEnter()) == null) {
                    openRowsLater();
                }
            } else if (direction == FOCUS_UP || direction == FOCUS_DOWN) {
                next = within(groupList, focused, direction);
            }
        } else if (list.hasFocus() && wide && (direction == FOCUS_LEFT || direction == FOCUS_RIGHT) && direction != toRows) {
            next = currentGroup();
        }
        if (next == null && direction == FOCUS_UP && !buttons.hasFocus()) {
            next = firstButton();
        }
        return next != null ? next : focused;
    }

    /** Not during the search itself: that must not move anything. */
    private void openRowsLater() {
        entering = true;
        post(() -> {
            if (entering) {
                openRows();
            }
        });
    }

    @Nullable
    private static View within(ViewGroup group, View focused, int direction) {
        return FocusFinder.getInstance().findNextFocus(group, focused, direction);
    }

    @Nullable
    private View firstButton() {
        if (buttons.getVisibility() == VISIBLE) {
            for (int i = 0; i < buttons.getChildCount(); i++) {
                if (buttons.getChildAt(i).isFocusable()) {
                    return buttons.getChildAt(i);
                }
            }
        }
        return null;
    }
}
