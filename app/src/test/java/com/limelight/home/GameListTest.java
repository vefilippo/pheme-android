package com.limelight.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.limelight.nvstream.http.NvApp;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GameListTest {
    private static NvApp app(int id, int index, String name) {
        NvApp app = new NvApp(name);
        app.setAppId(id);
        app.setAppIndex(index);
        return app;
    }

    private static final List<NvApp> APPS = Arrays.asList(
            app(1, 0, "zelda"), app(2, 0, "Braid"), app(3, 1, "Aaru"), app(4, 0, "celeste"));

    private static Set<Integer> ids(Integer... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    private static List<String> names(GameList list) {
        List<String> names = new ArrayList<>();
        for (GameList.Entry entry : list.visible()) {
            names.add(entry.app.getAppName());
        }
        return names;
    }

    @Test
    public void startsEmpty() {
        assertTrue(new GameList().visible().isEmpty());
    }

    @Test
    public void ordersByIndexThenNameIgnoringCase() {
        GameList list = new GameList();
        list.setApps(APPS);
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
    }

    @Test
    public void theRunningGameComesFirstAndIsMarked() {
        GameList list = new GameList();
        list.setApps(APPS);
        list.setRunning(3);
        assertEquals(Arrays.asList("Aaru", "Braid", "celeste", "zelda"), names(list));
        assertTrue(list.visible().get(0).running);
        assertFalse(list.visible().get(1).running);

        list.setRunning(0);
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
        assertFalse(list.visible().get(3).running);
    }

    @Test
    public void gamesHiddenWhenTheListIsLoadedAreLeftOut() {
        GameList list = new GameList();
        list.setHidden(ids(2));
        list.setApps(APPS);
        assertEquals(Arrays.asList("celeste", "zelda", "Aaru"), names(list));
    }

    @Test
    public void showAllIncludesHiddenGamesAndMarksThem() {
        GameList list = new GameList();
        list.setHidden(ids(2));
        list.setShowHidden(true);
        list.setApps(APPS);
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
        assertTrue(list.visible().get(0).hidden);
        assertFalse(list.visible().get(1).hidden);

        list.setShowHidden(false);
        assertEquals(Arrays.asList("celeste", "zelda", "Aaru"), names(list));
    }

    @Test
    public void aGameHiddenFromItsMenuStaysDimmedWhenTheListIsUpdated() {
        GameList list = new GameList();
        list.setApps(APPS);
        list.setHidden(ids(2));
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
        assertTrue(list.visible().get(0).hidden);

        List<NvApp> more = new ArrayList<>(APPS);
        more.add(app(5, 2, "Doom"));
        list.setApps(more);
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru", "Doom"), names(list));
        assertTrue(list.visible().get(0).hidden);

        GameList reopened = new GameList();
        reopened.setHidden(ids(2));
        reopened.setApps(more);
        assertEquals(Arrays.asList("celeste", "zelda", "Aaru", "Doom"), names(reopened));
    }

    @Test
    public void onlyGamesNewToTheListAreFilteredOnAnUpdate() {
        GameList list = new GameList();
        list.setApps(APPS.subList(0, 2));
        list.setHidden(ids(2, 3));
        list.setApps(APPS);
        // 2 was already there, 3 arrives hidden
        assertEquals(Arrays.asList("Braid", "celeste", "zelda"), names(list));

        // a game that left and came back is new again
        list.setApps(APPS.subList(2, 4));
        list.setApps(APPS);
        assertEquals(Arrays.asList("celeste", "zelda"), names(list));
    }

    @Test
    public void aHiddenRunningGameIsShownOnlyWithShowAll() {
        GameList list = new GameList();
        list.setHidden(ids(2));
        list.setApps(APPS);
        list.setRunning(2);
        assertEquals(Arrays.asList("celeste", "zelda", "Aaru"), names(list));

        list.setShowHidden(true);
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
        assertTrue(list.visible().get(0).running);
    }

    @Test
    public void namesAreComparedIgnoringCase() {
        GameList list = new GameList();
        list.setApps(Arrays.asList(app(1, 0, "Braid"), app(2, 0, "apple")));
        assertEquals(Arrays.asList("apple", "Braid"), names(list));
    }

    @Test
    public void anUnhiddenGameIsShownAgain() {
        GameList list = new GameList();
        list.setHidden(ids(2));
        list.setApps(APPS);
        list.setHidden(Collections.<Integer>emptySet());
        assertEquals(Arrays.asList("Braid", "celeste", "zelda", "Aaru"), names(list));
        assertFalse(list.visible().get(0).hidden);
    }

    @Test
    public void keepsItsOwnCopyOfWhatItIsGiven() {
        List<NvApp> apps = new ArrayList<>(APPS);
        Set<Integer> hidden = ids(2);
        GameList list = new GameList();
        list.setHidden(hidden);
        list.setApps(apps);
        apps.clear();
        hidden.clear();
        assertEquals(Arrays.asList("celeste", "zelda", "Aaru"), names(list));
    }
}
