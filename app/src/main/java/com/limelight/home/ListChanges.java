package com.limelight.home;

import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListUpdateCallback;
import androidx.recyclerview.widget.RecyclerView;

/** Tells an adapter what changed between two lists, item by item. The lists are short, so it runs where it is called. */
final class ListChanges {
    interface Comparison {
        boolean same(int oldIndex, int newIndex);

        boolean unchanged(int oldIndex, int newIndex);
    }

    private ListChanges() {}

    /** @param offset how many other items the adapter has before the list */
    static void between(int oldSize, int newSize, Comparison comparison, RecyclerView.Adapter<?> adapter, int offset) {
        // What nearly every poll finds
        boolean equal = oldSize == newSize;
        for (int i = 0; equal && i < newSize; i++) {
            equal = comparison.same(i, i) && comparison.unchanged(i, i);
        }
        if (equal) {
            return;
        }

        DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldSize;
            }

            @Override
            public int getNewListSize() {
                return newSize;
            }

            @Override
            public boolean areItemsTheSame(int oldIndex, int newIndex) {
                return comparison.same(oldIndex, newIndex);
            }

            @Override
            public boolean areContentsTheSame(int oldIndex, int newIndex) {
                return comparison.unchanged(oldIndex, newIndex);
            }
        }).dispatchUpdatesTo(new ListUpdateCallback() {
            @Override
            public void onInserted(int position, int count) {
                adapter.notifyItemRangeInserted(offset + position, count);
            }

            @Override
            public void onRemoved(int position, int count) {
                adapter.notifyItemRangeRemoved(offset + position, count);
            }

            @Override
            public void onMoved(int from, int to) {
                adapter.notifyItemMoved(offset + from, offset + to);
            }

            @Override
            public void onChanged(int position, int count, Object payload) {
                adapter.notifyItemRangeChanged(offset + position, count, payload);
            }
        });
    }
}
