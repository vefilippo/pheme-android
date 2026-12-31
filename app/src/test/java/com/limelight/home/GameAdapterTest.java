package com.limelight.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.animation.Animation;
import android.widget.FrameLayout;

import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.grid.assets.CachedAppAssetLoader;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.grid.assets.MemoryAssetLoader;
import com.limelight.grid.assets.NetworkAssetLoader;
import com.limelight.grid.assets.ScaledBitmap;
import com.limelight.nvstream.http.NvApp;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/** Covers, on a view that is used again. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class GameAdapterTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private GameAdapter adapter;
    private GameAdapter.Holder holder;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        new MemoryAssetLoader().clearCache();
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_Opossum);
        FrameLayout parent = new FrameLayout(activity);
        adapter = new GameAdapter(new View(activity), mock(GameAdapter.Listener.class));
        holder = (GameAdapter.Holder) adapter.onCreateViewHolder(parent, GameAdapter.TYPE_GAME);
    }

    private static List<GameList.Entry> game(int id) {
        GameList list = new GameList();
        list.setApps(Collections.singletonList(new NvApp("Game " + id, null, id, false)));
        return list.visible();
    }

    private static Bitmap art() {
        return Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
    }

    /** A PC's covers. A load of one waits until the latch is open. */
    private static CachedAppAssetLoader loader(String uuid, Bitmap art, CountDownLatch open) {
        DiskAssetLoader disk = mock(DiskAssetLoader.class);
        when(disk.loadBitmapFromCache(any(), anyInt())).thenAnswer(call -> {
            open.await();
            return new ScaledBitmap(300, 400, art);
        });
        return new CachedAppAssetLoader(HomeBench.pc(uuid, uuid), 1, mock(NetworkAssetLoader.class), new MemoryAssetLoader(), disk,
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
    }

    private static CountDownLatch opened() {
        return new CountDownLatch(0);
    }

    private void show(List<GameList.Entry> games, CachedAppAssetLoader loader) {
        adapter.setGames(games, loader);
        adapter.onBindViewHolder(holder, HomePage.FIRST_GAME);
    }

    private void settle() throws Exception {
        for (int i = 0; i < 30; i++) {
            Thread.sleep(5);
            ShadowLooper.idleMainLooper();
        }
    }

    @Test
    public void otherLoaderDuringTheFirstLoad_theCoverStillComes() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        CachedAppAssetLoader first = loader("a", art(), slow);
        Bitmap wanted = art();
        show(game(1), first);
        // "Show all games": the same PC and game, but another loader
        first.close();
        show(game(1), loader("a", wanted, opened()));
        HomeBench.waitFor(() -> holder.bitmap() != null);
        assertSame(wanted, holder.bitmap());
        assertEquals(View.VISIBLE, holder.art.getVisibility());

        slow.countDown();
        settle();
        assertSame(wanted, holder.bitmap());
    }

    @Test
    public void otherPc_neverShowsTheArtOfTheOneBefore() throws Exception {
        CountDownLatch slow = new CountDownLatch(1), later = new CountDownLatch(1);
        CachedAppAssetLoader first = loader("a", art(), slow);
        Bitmap wanted = art();
        show(game(1), first);
        first.close();
        // Both PCs number their games from 1
        show(game(1), loader("b", wanted, later));
        slow.countDown();
        settle();
        assertNull(holder.bitmap());
        later.countDown();
        HomeBench.waitFor(() -> holder.bitmap() != null);
        assertSame(wanted, holder.bitmap());
    }

    @Test
    public void otherGameWhileACoverFades_theOldArtDoesNotComeBack() throws Exception {
        Bitmap old = art();
        show(game(1), loader("a", old, opened()));
        HomeBench.waitFor(() -> holder.bitmap() == old);
        // As after a load from the network: the placeholder fades out, then the art is set
        Animation fade = new android.view.animation.AlphaAnimation(1, 0);
        fade.setAnimationListener(new Animation.AnimationListener() {
            @Override
            public void onAnimationStart(Animation animation) {
            }

            @Override
            public void onAnimationEnd(Animation animation) {
                holder.art.setImageBitmap(old);
            }

            @Override
            public void onAnimationRepeat(Animation animation) {
            }
        });
        fade.setDuration(100);
        holder.art.startAnimation(fade);
        fade.initialize(1, 1, 1, 1);
        // Views do this when they draw: the end is told later, not where it is caused
        ReflectionHelpers.callInstanceMethod(fade, "setListenerHandler",
                ReflectionHelpers.ClassParameter.from(android.os.Handler.class, new android.os.Handler(android.os.Looper.getMainLooper())));
        fade.getTransformation(android.os.SystemClock.uptimeMillis(), new android.view.animation.Transformation());

        Bitmap wanted = art();
        show(game(2), loader("b", wanted, opened()));
        HomeBench.waitFor(() -> holder.bitmap() == wanted);
        settle();
        assertSame(wanted, ((BitmapDrawable) holder.art.getDrawable()).getBitmap());
    }
}
