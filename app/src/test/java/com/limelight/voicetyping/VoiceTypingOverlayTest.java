package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class VoiceTypingOverlayTest {
    private TextView view;
    private VoiceTypingOverlay overlay;

    @Before public void setUp() {
        view = new TextView((Context) ApplicationProvider.getApplicationContext());
        overlay = new VoiceTypingOverlay(view);
    }

    private void show(OverlayState.Mode mode, String lang, String text, int seconds) {
        overlay.showOverlay(new OverlayState(mode, lang, text, seconds));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void advance(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private String text() {
        return view.getText().toString();
    }

    @Test public void idleIsTheMicBadgeAndViewIsInert() {
        show(OverlayState.Mode.IDLE, null, "", 0);
        assertEquals("🎙", text());
        assertFalse(view.isFocusable());
        assertFalse(view.isClickable());
    }

    @Test public void openShowsLanguageAndText() {
        show(OverlayState.Mode.OPEN, "it", "", 0);
        assertEquals("🎙 IT · …", text());
        show(OverlayState.Mode.TRANSCRIBING, "it", "ciao", 0);
        assertEquals("🎙 IT · ciao…", text());
        show(OverlayState.Mode.OPEN, "it", "ciao a tutti", 0);
        assertEquals("🎙 IT · ciao a tutti", text());
    }

    @Test public void longTextShowsItsEnd() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 30; i++) sb.append("parola").append(i).append(' ');
        sb.append("FINE");
        show(OverlayState.Mode.OPEN, "it", sb.toString(), 0);
        assertTrue(text().endsWith("FINE"));
        assertTrue(text().startsWith("🎙 IT · …"));
        assertTrue(text().length() < sb.length());
    }

    @Test public void countdownFollowsMessageLanguage() {
        show(OverlayState.Mode.COUNTDOWN, "it", "ciao", 2);
        assertEquals("Invio tra 2…", text());
        show(OverlayState.Mode.COUNTDOWN, "en", "hi", 1);
        assertEquals("Sending in 1…", text());
    }

    @Test public void noticeIsHeldThenFollowedByNextState() {
        overlay.showOverlay(new OverlayState(OverlayState.Mode.SENT, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.IDLE, null, "", 0));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Inviato ✓", text());
        advance(1400);
        assertEquals("Inviato ✓", text());
        advance(200);
        assertEquals("🎙", text());
    }

    @Test public void unclearStaysUpOverItsFollowingOpenState() {
        overlay.showOverlay(new OverlayState(OverlayState.Mode.UNCLEAR, "en", "hi", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.OPEN, "en", "hi", 0));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("?", text());
        advance(1600);
        assertEquals("🎙 EN · hi", text());
    }

    @Test public void countdownReplacesHeldNoticeAtOnce() {
        overlay.showOverlay(new OverlayState(OverlayState.Mode.UNCLEAR, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.OPEN, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.COUNTDOWN, "it", "ciao", 2));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Invio tra 2…", text());
        advance(2000);
        assertEquals("Invio tra 2…", text()); // the old notice's timer doesn't overwrite it
    }

    @Test public void newPhraseReplacesHeldNoticeAtOnce() {
        overlay.showOverlay(new OverlayState(OverlayState.Mode.REPEAT_SEND, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.OPEN, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.TRANSCRIBING, "it", "ciao", 0));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("🎙 IT · ciao…", text());
    }

    @Test public void noticesFollowMessageLanguage() {
        show(OverlayState.Mode.CANCELLED_SILENCE, "it", "", 0);
        assertEquals("Annullato (silenzio)", text());
        show(OverlayState.Mode.REPEAT_SEND, "it", "x", 0);
        assertEquals("Ripeti “invia”", text());
        show(OverlayState.Mode.NOTHING_TO_SEND, "en", "", 0);
        assertEquals("Nothing to send", text());
        show(OverlayState.Mode.CANCELLED, "en", "", 0);
        assertEquals("Cancelled", text());
    }

    @Test public void problemReplacesIdleBadgeAndClears() {
        show(OverlayState.Mode.IDLE, null, "", 0);
        overlay.setProblem("⚠ Whisper server unreachable");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("⚠ Whisper server unreachable", text());
        overlay.setProblem(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("🎙", text());
    }

    @Test public void alertProblemIsTheMicOnRedOnlyWhileIdle() {
        show(OverlayState.Mode.IDLE, null, "", 0);
        overlay.setProblem("🎙", true);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("🎙", text());
        assertEquals(VoiceTypingOverlay.ALERT_BACKGROUND,
                ((android.graphics.drawable.ColorDrawable) view.getBackground()).getColor());
        show(OverlayState.Mode.OPEN, "it", "ciao", 0);
        assertFalse(view.getBackground() instanceof android.graphics.drawable.ColorDrawable
                && ((android.graphics.drawable.ColorDrawable) view.getBackground()).getColor()
                        == VoiceTypingOverlay.ALERT_BACKGROUND);
        show(OverlayState.Mode.IDLE, null, "", 0);
        overlay.setProblem(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(view.getBackground() instanceof android.graphics.drawable.ColorDrawable
                && ((android.graphics.drawable.ColorDrawable) view.getBackground()).getColor()
                        == VoiceTypingOverlay.ALERT_BACKGROUND);
    }

    @Test public void openMessageTakesOverlayAndProblemReturnsWhenIdle() {
        overlay.setProblem("⚠ X");
        show(OverlayState.Mode.OPEN, "it", "ciao", 0);
        assertEquals("🎙 IT · ciao", text());
        overlay.setProblem("⚠ Y"); // not shown over the message
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("🎙 IT · ciao", text());
        show(OverlayState.Mode.IDLE, null, "", 0);
        assertEquals("⚠ Y", text());
    }

    @Test public void problemSetDuringNoticeShowsAfterIt() {
        overlay.showOverlay(new OverlayState(OverlayState.Mode.SENT, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.IDLE, null, "", 0));
        overlay.setProblem("⚠ X");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Inviato ✓", text());
        advance(1600);
        assertEquals("⚠ X", text());
    }

    @Test public void hideWhenIdleHidesOnlyTheIdleBadge() {
        overlay.setHideWhenIdle(true);
        overlay.setShown(true);
        show(OverlayState.Mode.IDLE, null, "", 0);
        assertEquals(View.GONE, view.getVisibility());
        show(OverlayState.Mode.OPEN, "it", "ciao", 0);
        assertEquals(View.VISIBLE, view.getVisibility());
        show(OverlayState.Mode.COUNTDOWN, "it", "ciao", 2);
        assertEquals(View.VISIBLE, view.getVisibility());
        overlay.showOverlay(new OverlayState(OverlayState.Mode.SENT, "it", "ciao", 0));
        overlay.showOverlay(new OverlayState(OverlayState.Mode.IDLE, null, "", 0));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, view.getVisibility()); // the notice still shows
        advance(1600);
        assertEquals(View.GONE, view.getVisibility());
    }

    @Test public void hideWhenIdleStillShowsAProblem() {
        overlay.setHideWhenIdle(true);
        overlay.setShown(true);
        show(OverlayState.Mode.IDLE, null, "", 0);
        overlay.setProblem("⚠ X");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, view.getVisibility());
        overlay.setProblem(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.GONE, view.getVisibility());
    }

    @Test public void hideWhenIdleNeverShowsWhileSwitchedOff() {
        overlay.setHideWhenIdle(true);
        overlay.setShown(false);
        show(OverlayState.Mode.OPEN, "it", "ciao", 0);
        assertEquals(View.GONE, view.getVisibility());
    }

    @Test public void cornerMovesTheBadge() {
        android.widget.FrameLayout parent = new android.widget.FrameLayout(view.getContext());
        parent.addView(view, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        overlay.setCorner(BadgeCorner.BOTTOM_LEFT);
        shadowOf(Looper.getMainLooper()).idle();
        android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) view.getLayoutParams();
        assertEquals(android.view.Gravity.BOTTOM | android.view.Gravity.START, lp.gravity);
    }

    @Test public void setShownTogglesVisibility() {
        overlay.setShown(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, view.getVisibility());
        overlay.setShown(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.GONE, view.getVisibility());
    }
}
