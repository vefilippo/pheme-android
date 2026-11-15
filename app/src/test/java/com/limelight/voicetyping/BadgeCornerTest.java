package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class BadgeCornerTest {
    @Test public void nextGoesRoundTheScreenClockwiseFromTopRight() {
        assertEquals(BadgeCorner.BOTTOM_RIGHT, BadgeCorner.TOP_RIGHT.next());
        assertEquals(BadgeCorner.BOTTOM_LEFT, BadgeCorner.BOTTOM_RIGHT.next());
        assertEquals(BadgeCorner.TOP_LEFT, BadgeCorner.BOTTOM_LEFT.next());
        assertEquals(BadgeCorner.TOP_RIGHT, BadgeCorner.TOP_LEFT.next());
    }

    @Test public void unknownOrMissingValueIsTopRight() {
        assertEquals(BadgeCorner.TOP_RIGHT, BadgeCorner.fromValue(null));
        assertEquals(BadgeCorner.TOP_RIGHT, BadgeCorner.fromValue("middle"));
        assertEquals(BadgeCorner.BOTTOM_LEFT, BadgeCorner.fromValue("bottom_left"));
    }

    @Test public void savedCornerLoadsBack() {
        SharedPreferences prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("badge_test", Context.MODE_PRIVATE);
        assertEquals(BadgeCorner.TOP_RIGHT, BadgeCorner.load(prefs));
        BadgeCorner.BOTTOM_LEFT.save(prefs);
        assertEquals(BadgeCorner.BOTTOM_LEFT, BadgeCorner.load(prefs));
    }

    @Test public void gravityMatchesCorner() {
        assertEquals(Gravity.TOP | Gravity.END, BadgeCorner.TOP_RIGHT.gravity());
        assertEquals(Gravity.BOTTOM | Gravity.START, BadgeCorner.BOTTOM_LEFT.gravity());
    }
}
