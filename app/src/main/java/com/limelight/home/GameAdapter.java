package com.limelight.home;

import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.Animation;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.grid.assets.CachedAppAssetLoader;
import com.limelight.ui.kit.FocusOutline;

import java.util.Collections;
import java.util.List;

/**
 * The page's items: the header, which the screen makes and fills by itself, then the games. As with the PCs, only what
 * changed is drawn again, and a game stays the same view when it moves.
 */
final class GameAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    static final int TYPE_HEADER = 0, TYPE_GAME = 1;
    // App IDs are ints, so this is none of them
    private static final long HEADER_ID = Long.MIN_VALUE;
    private static final float HIDDEN_ALPHA = 0.4f;

    interface Listener {
        void onGamePressed(GameList.Entry game, @Nullable Bitmap art);

        void onGameMenu(GameList.Entry game, @Nullable Bitmap art);
    }

    private static final class Header extends RecyclerView.ViewHolder {
        Header(View view) {
            super(view);
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        /** All of the cover but its outline. */
        final View coverContent;
        final ImageView art;
        final TextView coverName, name, running;
        /** Whose art the cover shows or waits for. */
        @Nullable
        CachedAppAssetLoader artFrom;
        int artOf, artRound;

        Holder(View view) {
            super(view);
            coverContent = view.findViewById(R.id.op_game_cover_content);
            art = view.findViewById(R.id.op_game_art);
            coverName = view.findViewById(R.id.op_game_cover_name);
            name = view.findViewById(R.id.op_game_name);
            running = view.findViewById(R.id.op_game_running);
        }

        /** The loaded picture. While it loads, and when there is none, the loader puts a single empty pixel there. */
        @Nullable
        Bitmap bitmap() {
            Drawable drawable = art.getDrawable();
            Bitmap bitmap = drawable instanceof BitmapDrawable ? ((BitmapDrawable) drawable).getBitmap() : null;
            return bitmap != null && bitmap.getWidth() > 1 ? bitmap : null;
        }
    }

    private final View header;
    private final Listener listener;
    private List<GameList.Entry> games = Collections.emptyList();
    @Nullable
    private CachedAppAssetLoader loader;
    /** Goes up when loads that were stopped have to be asked for again. */
    private int artRound;
    /** The game whose start waits for the PC, or 0. */
    private int checkedGame;

    GameAdapter(View header, Listener listener) {
        this.header = header;
        this.listener = listener;
        setHasStableIds(true);
    }

    void setGames(List<GameList.Entry> newGames, @Nullable CachedAppAssetLoader newLoader) {
        boolean otherLoader = loader != newLoader;
        loader = newLoader;

        List<GameList.Entry> old = games;
        games = newGames;
        ListChanges.between(old.size(), newGames.size(), new ListChanges.Comparison() {
            @Override
            public boolean same(int oldIndex, int newIndex) {
                return old.get(oldIndex).app.getAppId() == newGames.get(newIndex).app.getAppId();
            }

            @Override
            public boolean unchanged(int oldIndex, int newIndex) {
                GameList.Entry a = old.get(oldIndex), b = newGames.get(newIndex);
                return a.running == b.running && a.hidden == b.hidden && a.app.getAppName().equals(b.app.getAppName());
            }
        }, this, HomePage.FIRST_GAME);

        if (otherLoader) {
            loadMissingArt();
        }
    }

    /** Asks again for covers that are missing, because loading them was stopped. */
    void loadMissingArt() {
        artRound++;
        notifyItemRangeChanged(HomePage.FIRST_GAME, games.size());
    }

    /** @param appId the game whose start waits for the PC, or 0 */
    void setCheckedGame(int appId) {
        if (checkedGame == appId) {
            return;
        }
        int before = positionOf(checkedGame), now = positionOf(appId);
        checkedGame = appId;
        if (before != RecyclerView.NO_POSITION) {
            notifyItemChanged(before);
        }
        if (now != RecyclerView.NO_POSITION) {
            notifyItemChanged(now);
        }
    }

    int positionOf(int appId) {
        for (int i = 0; i < games.size(); i++) {
            if (games.get(i).app.getAppId() == appId) {
                return i + HomePage.FIRST_GAME;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    @Nullable
    GameList.Entry gameAt(int position) {
        int index = position - HomePage.FIRST_GAME;
        return index >= 0 && index < games.size() ? games.get(index) : null;
    }

    @Override
    public int getItemCount() {
        return HomePage.FIRST_GAME + games.size();
    }

    @Override
    public int getItemViewType(int position) {
        return position < HomePage.FIRST_GAME ? TYPE_HEADER : TYPE_GAME;
    }

    @Override
    public long getItemId(int position) {
        return position < HomePage.FIRST_GAME ? HEADER_ID : games.get(position - HomePage.FIRST_GAME).app.getAppId();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            return new Header(header);
        }

        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.op_home_game, parent, false);
        Holder holder = new Holder(view);
        FocusOutline.apply(view.findViewById(R.id.op_game_cover), R.drawable.op_focus_control);
        // The cover itself can't clip: the outline is outside it
        float radius = parent.getResources().getDimension(R.dimen.op_radius_control);
        holder.art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View art, Outline outline) {
                outline.setRoundRect(0, 0, art.getWidth(), art.getHeight(), radius);
            }
        });
        holder.art.setClipToOutline(true);

        view.setOnClickListener(v -> {
            GameList.Entry game = gameAt(holder.getBindingAdapterPosition());
            if (game != null) {
                listener.onGamePressed(game, holder.bitmap());
            }
        });
        ConsoleAdapter.onMenu(view, () -> {
            GameList.Entry game = gameAt(holder.getBindingAdapterPosition());
            if (game != null) {
                listener.onGameMenu(game, holder.bitmap());
            }
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position) {
        GameList.Entry game = gameAt(position);
        if (game == null) {
            return;
        }
        Holder holder = (Holder) viewHolder;
        holder.name.setText(game.app.getAppName());
        boolean checked = checkedGame != 0 && game.app.getAppId() == checkedGame;
        holder.running.setText(checked ? R.string.home_state_checking : R.string.home_running);
        holder.running.setVisibility(checked || game.running ? View.VISIBLE : View.GONE);
        // Not the whole item: the focus has to show on a hidden game too
        float alpha = game.hidden ? HIDDEN_ALPHA : 1f;
        holder.coverContent.setAlpha(alpha);
        holder.name.setAlpha(alpha);
        holder.running.setAlpha(alpha);
        showArt(holder, game);
    }

    /** Leaves a cover alone that is there or on its way: a change of state must not make it blink. */
    private void showArt(Holder holder, GameList.Entry game) {
        int appId = game.app.getAppId();
        boolean same = holder.artFrom == loader && holder.artOf == appId;
        if (same && loader != null && (holder.bitmap() != null || holder.artRound == artRound)) {
            holder.coverName.setText(game.app.getAppName());
            return;
        }

        // Ends a fade first, and forgets it: at its end it would put the old picture back
        Animation fade = holder.art.getAnimation();
        if (fade != null) {
            fade.setAnimationListener(null);
        }
        holder.art.clearAnimation();
        if (same || holder.artFrom != loader) {
            // The loader would go on waiting for a load that was stopped, or for one of another loader
            holder.art.setImageDrawable(null);
        }
        holder.artFrom = loader;
        holder.artOf = appId;
        holder.artRound = artRound;
        if (loader == null) {
            holder.coverName.setText(game.app.getAppName());
            holder.coverName.setVisibility(View.VISIBLE);
        } else {
            loader.populateImageView(game.app, holder.art, holder.coverName);
        }
    }
}
