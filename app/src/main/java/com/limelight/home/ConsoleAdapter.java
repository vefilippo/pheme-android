package com.limelight.home;

import android.content.Context;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.ui.kit.FocusOutline;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The cards of the PCs. Only what changed is drawn again, and each card stays the same view, so it keeps the focus. */
final class ConsoleAdapter extends RecyclerView.Adapter<ConsoleAdapter.Holder> {
    static final class Card {
        final String uuid, name, status;
        final boolean running, selected;

        Card(String uuid, String name, String status, boolean running, boolean selected) {
            this.uuid = uuid;
            this.name = name;
            this.status = status;
            this.running = running;
            this.selected = selected;
        }

        boolean looksLike(Card other) {
            return Objects.equals(name, other.name) && status.equals(other.status)
                    && running == other.running && selected == other.selected;
        }
    }

    interface Listener {
        void onConsolePressed(String uuid);

        void onConsoleMenu(String uuid);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView name, status;
        final View dot;

        Holder(View view) {
            super(view);
            name = view.findViewById(R.id.op_console_name);
            status = view.findViewById(R.id.op_console_status);
            dot = view.findViewById(R.id.op_console_dot);
        }
    }

    private final Listener listener;
    private final Map<String, Long> ids = new HashMap<>();
    private List<Card> cards = Collections.emptyList();
    private int cardWidth;

    ConsoleAdapter(Context context, Listener listener) {
        this.listener = listener;
        cardWidth = context.getResources().getDimensionPixelSize(R.dimen.op_home_card_width);
        setHasStableIds(true);
    }

    void setCardWidth(int width) {
        if (cardWidth != width) {
            cardWidth = width;
            notifyItemRangeChanged(0, cards.size());
        }
    }

    void setCards(List<Card> newCards) {
        List<Card> old = cards;
        cards = newCards;
        ListChanges.between(old.size(), newCards.size(), new ListChanges.Comparison() {
            @Override
            public boolean same(int oldIndex, int newIndex) {
                return old.get(oldIndex).uuid.equals(newCards.get(newIndex).uuid);
            }

            @Override
            public boolean unchanged(int oldIndex, int newIndex) {
                return old.get(oldIndex).looksLike(newCards.get(newIndex));
            }
        }, this, 0);
    }

    int positionOf(@Nullable String uuid) {
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).uuid.equals(uuid)) {
                return i;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    @Nullable
    String uuidAt(int position) {
        return position >= 0 && position < cards.size() ? cards.get(position).uuid : null;
    }

    @Override
    public int getItemCount() {
        return cards.size();
    }

    @Override
    public long getItemId(int position) {
        String uuid = cards.get(position).uuid;
        Long id = ids.get(uuid);
        if (id == null) {
            id = (long) ids.size();
            ids.put(uuid, id);
        }
        return id;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.op_home_console, parent, false);
        Holder holder = new Holder(view);
        FocusOutline.apply(view, R.drawable.op_focus_card);
        view.setOnClickListener(v -> {
            String uuid = uuidAt(holder.getBindingAdapterPosition());
            if (uuid != null) {
                listener.onConsolePressed(uuid);
            }
        });
        onMenu(view, () -> {
            String uuid = uuidAt(holder.getBindingAdapterPosition());
            if (uuid != null) {
                listener.onConsoleMenu(uuid);
            }
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Card card = cards.get(position);
        ViewGroup.LayoutParams size = holder.itemView.getLayoutParams();
        if (size.width != cardWidth) {
            size.width = cardWidth;
            holder.itemView.setLayoutParams(size);
        }
        holder.name.setText(card.name);
        holder.status.setText(card.status);
        holder.dot.setVisibility(card.running ? View.VISIBLE : View.GONE);
        holder.itemView.setSelected(card.selected);
    }

    /** Holding OK, a long press, or the remote's Menu button. */
    static void onMenu(View view, Runnable open) {
        view.setOnLongClickListener(v -> {
            open.run();
            return true;
        });
        view.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_MENU) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                open.run();
            }
            return true;
        });
    }
}
