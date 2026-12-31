package com.limelight.home;

import static com.limelight.home.GameActions.Id.*;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

/** The game menu and the OK press: same as the old games screen. */
public class GameActionsTest {
    private static final int GAME = 5;
    private static final int OTHER = 9;

    private static void assertActions(int running, boolean hidden, boolean virtual, int sdk,
                                      GameActions.Id... expected) {
        assertEquals(Arrays.asList(expected),
                GameActions.forGame(GAME, hidden, running, virtual, sdk));
    }

    @Test
    public void nothingRunningOffersTheVirtualDisplayWhenNotTheDefault() {
        assertActions(0, false, false, 34,
                START_VIRTUAL, HIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void nothingRunningOffersThePcScreenWhenVirtualIsTheDefault() {
        assertActions(0, false, true, 34,
                START_PC_SCREEN, HIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void theRunningGameOffersResumeAndQuitWithoutHide() {
        assertActions(GAME, false, false, 34,
                RESUME, QUIT, DETAILS, SHORTCUT, EXPORT);
        assertActions(GAME, false, true, 34,
                RESUME, QUIT, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void aHiddenRunningGameCanBeUnhidden() {
        assertActions(GAME, true, false, 34,
                RESUME, QUIT, UNHIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void anotherGameRunningPutsThePcScreenFirst() {
        assertActions(OTHER, false, false, 34,
                QUIT_START_PC_SCREEN, QUIT_START_VIRTUAL, HIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void anotherGameRunningPutsTheVirtualDisplayFirstWhenItIsTheDefault() {
        assertActions(OTHER, false, true, 34,
                QUIT_START_VIRTUAL, QUIT_START_PC_SCREEN, HIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void aHiddenGameOffersUnhide() {
        assertActions(0, true, false, 34,
                START_VIRTUAL, UNHIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void noShortcutBeforeAndroid8() {
        assertActions(0, false, false, 25,
                START_VIRTUAL, HIDE, DETAILS, EXPORT);
        assertActions(0, false, false, 26,
                START_VIRTUAL, HIDE, DETAILS, SHORTCUT, EXPORT);
    }

    @Test
    public void okStartsWhenNothingIsRunning() {
        assertEquals(GameActions.Press.START, GameActions.onPress(GAME, 0, false));
        assertEquals(GameActions.Press.START, GameActions.onPress(GAME, 0, true));
    }

    @Test
    public void okOpensTheMenuWhenAGameIsRunning() {
        assertEquals(GameActions.Press.OPEN_MENU, GameActions.onPress(GAME, GAME, false));
        assertEquals(GameActions.Press.OPEN_MENU, GameActions.onPress(GAME, OTHER, false));
        assertEquals(GameActions.Press.OPEN_MENU, GameActions.onPress(GAME, OTHER, true));
    }

    @Test
    public void okResumesTheRunningGameWithQuickResume() {
        assertEquals(GameActions.Press.RESUME, GameActions.onPress(GAME, GAME, true));
    }
}
