package com.limelight.home;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.ui.kit.Device;

import java.util.Arrays;

/**
 * The home screen's page: a grid whose first item, across all columns, is the header with the buttons and the PCs. The
 * rest are the selected PC's games. So covers are recycled, and yet it all scrolls as one page.
 * <p>
 * The arrows follow one path from top to bottom: buttons, "Add a console", PCs, games. The page decides each step by
 * position and not by what lies nearest, so it is the same with one PC or ten, and while things scroll or change.
 */
public class HomePage extends RecyclerView {
    static final int TV_COLUMNS = 6, TV_COLUMNS_SMALL = 8;
    /** In the adapter: 0 is the header. */
    static final int FIRST_GAME = 1;

    /** What only the screen knows about where the focus belongs. */
    interface FocusGuide {
        /** The position of the PC that arrows enter the row at. */
        int consoleToEnter();

        /** What gets the focus when nothing has it, or null for the first button. */
        @Nullable
        View whenLost();
    }

    private final Layout layout;
    private final boolean tv;
    private boolean smallCovers;
    private int measuredWidth;
    private FocusGuide guide;

    private View header;
    /** The profile, then those that go below it if the text is large. */
    private View[] buttons;
    private View add;
    private ConsoleRow consoles;

    public HomePage(Context context, AttributeSet attrs) {
        super(context, attrs);
        tv = Device.isTv(context);
        layout = new Layout(context);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return position < FIRST_GAME ? layout.getSpanCount() : 1;
            }
        });
        setLayoutManager(layout);
        setItemAnimator(null);
        setFocusable(false);
    }

    /** Call once, before the adapter is set. */
    void setUp(View header, FocusGuide guide) {
        this.header = header;
        this.guide = guide;
        buttons = new View[]{header.findViewById(R.id.profilesButton), header.findViewById(R.id.helpButton), header.findViewById(R.id.settingsButton)};
        add = header.findViewById(R.id.manuallyAddPc);
        consoles = header.findViewById(R.id.op_home_consoles);
    }

    void setSmallCovers(boolean small) {
        if (smallCovers != small) {
            smallCovers = small;
            measuredWidth = 0;
            requestLayout();
        }
    }

    int columns() {
        return layout.getSpanCount();
    }

    /** The width of a cover in pixels, or 0 before the page has a size. */
    int coverWidth() {
        int inside = measuredWidth - getPaddingLeft() - getPaddingRight();
        return Math.max(0, inside / columns() - 2 * getResources().getDimensionPixelSize(R.dimen.op_home_game_half_gap));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (width != measuredWidth && width > 0) {
            measuredWidth = width;
            arrangeFor(width);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void arrangeFor(int width) {
        int inside = width - getPaddingLeft() - getPaddingRight();
        int columns;
        if (tv) {
            columns = smallCovers ? TV_COLUMNS_SMALL : TV_COLUMNS;
        } else {
            int cover = getResources().getDimensionPixelSize(smallCovers ? R.dimen.op_home_cover_min_small : R.dimen.op_home_cover_min);
            int gap = 2 * getResources().getDimensionPixelSize(R.dimen.op_home_game_half_gap);
            columns = Math.max(1, inside / (cover + gap));
        }
        layout.setSpanCount(columns);
        // The default of 5 would inflate covers again while scrolling
        getRecycledViewPool().setMaxRecycledViews(GameAdapter.TYPE_GAME, 3 * columns);

        if (consoles != null) {
            HomeHeader.arrange(header, width, inside);
            ConsoleAdapter cards = (ConsoleAdapter) consoles.getAdapter();
            if (cards != null) {
                int gap = 2 * getResources().getDimensionPixelSize(R.dimen.op_home_card_half_gap);
                cards.setCardWidth(tv
                        ? (inside - consoles.getPaddingLeft() - consoles.getPaddingRight()) / 3 - gap
                        : getResources().getDimensionPixelSize(R.dimen.op_home_card_width));
            }
        }
    }

    /** The item at a position of the adapter, scrolled into sight if needed, or null. */
    @Nullable
    View item(int position) {
        if (position < 0 || position >= layout.getItemCount()) {
            return null;
        }
        View item = layout.findViewByPosition(position);
        for (int i = 0; item == null && i < layout.getItemCount(); i++) {
            int first = layout.findFirstVisibleItemPosition();
            if (first == NO_POSITION) {
                return null;
            }
            scrollBy(0, (position < first ? -1 : 1) * Math.max(1, getHeight() / 2));
            item = layout.findViewByPosition(position);
        }
        return item;
    }

    /** The card of a PC, with the header back on the page if it was scrolled away, or null. */
    @Nullable
    View card(int position) {
        return item(0) == null ? null : consoles.card(position);
    }

    @Nullable
    View addButton() {
        return item(0) == null ? null : add;
    }

    /** A button of the header by the name of its ID, or null if it isn't there. */
    @Nullable
    View button(String name) {
        for (int i = 0; i < buttons.length + 1; i++) {
            View button = i < buttons.length ? buttons[i] : add;
            if (button.getVisibility() == VISIBLE && getResources().getResourceEntryName(button.getId()).equals(name)) {
                return item(0) == null ? null : button;
            }
        }
        return null;
    }

    /** The PC to enter, or "Add a console" if there is none. */
    private View consolesFromBelow() {
        View card = card(guide.consoleToEnter());
        return card != null ? card : addButton();
    }

    private View next(View focused, int direction) {
        View item = findContainingItemView(focused);
        if (item == null || header == null) {
            return null;
        }
        View next = item == header ? nextInHeader(focused, direction) : nextToGame(layout.getPosition(item), direction);
        // The end of the path: stay
        return next != null ? next : focused;
    }

    private View nextInHeader(View focused, int direction) {
        if (focused == add) {
            return direction == FOCUS_UP ? lastButton() : direction == FOCUS_DOWN ? card(guide.consoleToEnter()) : null;
        }
        int place = Arrays.asList(buttons).indexOf(focused);
        if (place >= 0) {
            boolean below = place > 0 && ((View) focused.getParent()).getTop() >= buttons[0].getBottom();
            if (direction == FOCUS_UP) {
                return below ? buttons[0] : null;
            }
            if (direction == FOCUS_DOWN) {
                View next = place == 0 ? nextButton(0, 1) : null;
                return next != null && ((View) next.getParent()).getTop() >= focused.getBottom() ? next : add;
            }
            return nextButton(place, direction == FOCUS_LEFT ? -1 : 1);
        }
        // A card. Left and right are ConsoleRow's.
        return direction == FOCUS_UP ? add : direction == FOCUS_DOWN ? item(FIRST_GAME) : null;
    }

    private View nextButton(int place, int step) {
        for (int i = place + step; i >= 0 && i < buttons.length; i += step) {
            if (buttons[i].getVisibility() == VISIBLE) {
                return buttons[i];
            }
        }
        return null;
    }

    private View lastButton() {
        return nextButton(buttons.length, -1);
    }

    private View nextToGame(int position, int direction) {
        int columns = columns();
        int index = position - FIRST_GAME;
        int last = layout.getItemCount() - 1 - FIRST_GAME;
        switch (direction) {
            case FOCUS_LEFT:
                return index % columns == 0 ? null : item(position - 1);
            case FOCUS_RIGHT:
                return index % columns == columns - 1 ? null : item(position + 1);
            case FOCUS_UP:
                return index < columns ? consolesFromBelow() : item(position - columns);
            case FOCUS_DOWN:
                if (index / columns == last / columns) {
                    return null;
                }
                // The last row may be shorter
                return item(FIRST_GAME + Math.min(index + columns, last));
            default:
                return null;
        }
    }

    /** The window looks for something to focus: at the start, when a remote is first used, or when what had it went away. */
    @Override
    protected boolean onRequestFocusInDescendants(int direction, Rect previouslyFocusedRect) {
        if (guide != null && !isComputingLayout()) {
            View start = guide.whenLost();
            if (start != null && start.requestFocus(direction)) {
                return true;
            }
        }
        return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
    }

    private final class Layout extends GridLayoutManager {
        Layout(Context context) {
            super(context, 1);
        }

        @Override
        public View onInterceptFocusSearch(@NonNull View focused, int direction) {
            boolean arrow = direction == FOCUS_UP || direction == FOCUS_DOWN || direction == FOCUS_LEFT || direction == FOCUS_RIGHT;
            return arrow ? next(focused, direction) : null;
        }

        /** Half a page ahead and behind: the next row's covers are there before the focus is. */
        @Override
        protected void calculateExtraLayoutSpace(@NonNull State state, @NonNull int[] extra) {
            extra[0] = extra[1] = getHeight() / 2;
        }

        /**
         * At once, as in OutlineScrollView. The page's padding leaves room for the outline. With what has the focus,
         * the page shows as much above it as fits, up to the top: so the first games keep their PC in sight.
         */
        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect,
                                                     boolean immediate, boolean focusedChildVisible) {
            Rect wanted = new Rect(rect);
            int above = child == header ? rect.top
                    : getPosition(child) < FIRST_GAME + getSpanCount() && header.getParent() == parent
                            ? child.getTop() + rect.top - header.getTop() : 0;
            int room = getHeight() - getPaddingTop() - getPaddingBottom() - rect.height();
            wanted.top -= Math.max(0, Math.min(above, room));
            return super.requestChildRectangleOnScreen(parent, child, wanted, true, focusedChildVisible);
        }
    }
}
