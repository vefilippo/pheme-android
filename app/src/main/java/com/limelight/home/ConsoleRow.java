package com.limelight.home;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** The PCs, side by side. Left and right go from one to the next and stop at the ends. */
public class ConsoleRow extends RecyclerView {
    private final Layout layout;

    public ConsoleRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        layout = new Layout(context);
        setLayoutManager(layout);
        // Cards change where they are, without a fade
        setItemAnimator(null);
        // RecyclerView makes itself focusable: the focus would rest on nothing
        setFocusable(false);
    }

    /** The card at a position of the adapter, scrolled into the row if needed, or null. */
    @Nullable
    View card(int position) {
        if (position < 0 || position >= layout.getItemCount()) {
            return null;
        }
        View card = layout.findViewByPosition(position);
        // One screen of cards at a time
        for (int i = 0; card == null && i < layout.getItemCount(); i++) {
            int first = layout.findFirstVisibleItemPosition();
            if (first == NO_POSITION) {
                return null;
            }
            scrollBy(position < first ? -getWidth() : getWidth(), 0);
            card = layout.findViewByPosition(position);
        }
        return card;
    }

    /** Scrolls the row so that a card is in sight as a whole. The page stays where it is. */
    void show(int position) {
        View card = card(position);
        if (card != null) {
            layout.requestChildRectangleOnScreen(this, card, new Rect(0, 0, card.getWidth(), card.getHeight()), true, false);
        }
    }

    private final class Layout extends LinearLayoutManager {
        Layout(Context context) {
            super(context, HORIZONTAL, false);
        }

        @Override
        public View onInterceptFocusSearch(@NonNull View focused, int direction) {
            if (direction != FOCUS_LEFT && direction != FOCUS_RIGHT) {
                return null;
            }
            View item = findContainingItemView(focused);
            if (item == null) {
                return null;
            }
            View next = card(getPosition(item) + (direction == FOCUS_RIGHT ? 1 : -1));
            return next != null ? next : focused;
        }

        /** Cards slide under the page's margin; keep them until they are out of sight there too. */
        @Override
        protected void calculateExtraLayoutSpace(@NonNull State state, @NonNull int[] extra) {
            int margin = getResources().getDimensionPixelSize(com.limelight.R.dimen.op_margin_horizontal);
            extra[0] = margin;
            extra[1] = margin;
        }

        /**
         * At once: Android's own move takes longer than ours may. With the card's own margins, so that the first and the
         * last one stop where the page's margin is, and the outline has its room.
         */
        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect,
                                                     boolean immediate, boolean focusedChildVisible) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
            Rect wanted = new Rect(rect);
            wanted.left -= margins.leftMargin;
            wanted.right += margins.rightMargin;
            return super.requestChildRectangleOnScreen(parent, child, wanted, true, focusedChildVisible);
        }
    }
}
