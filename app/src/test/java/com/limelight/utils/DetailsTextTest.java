package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.PairingManager;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class DetailsTextTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    private static ComputerDetails pc() {
        ComputerDetails pc = new ComputerDetails();
        pc.name = "Living-room PC";
        pc.uuid = "abc";
        pc.state = ComputerDetails.State.ONLINE;
        pc.pairState = PairingManager.PairState.PAIRED;
        pc.localAddress = new ComputerDetails.AddressTuple("192.168.1.20", 47989);
        return pc;
    }

    @Test
    public void pc_saysWhatIsKnown() {
        assertEquals("Name: Living-room PC\nState: on\nPaired: yes\n\nLocal address: 192.168.1.20:47989\nID: abc",
                DetailsText.of(context, pc()));
    }

    @Test
    @Config(qualifiers = "it")
    public void pc_inItalian_withItsPermissions() {
        ComputerDetails pc = pc();
        pc.state = ComputerDetails.State.OFFLINE;
        pc.permission = 0x04000100;
        String text = DetailsText.of(context, pc);
        assertTrue(text, text.startsWith("Nome: Living-room PC\nStato: spento o non raggiungibile\nAssociato: sì\n"));
        assertTrue(text, text.contains("\nController: sì\nTouch: no\n"));
        assertTrue("Starting games includes watching", text.endsWith("Vedere i giochi: no\nGuardare lo streaming: sì\nAvviare i giochi: sì"));
        assertFalse(text, text.contains("null"));
    }

    /** The app doesn't store it, so nobody knows until the PC has answered once. */
    @Test
    public void pc_thatHasNotAnswered_isNotCalledUnpaired() {
        ComputerDetails pc = pc();
        pc.pairState = null;
        assertFalse(DetailsText.of(context, pc).contains("Paired"));
        pc.pairState = PairingManager.PairState.NOT_PAIRED;
        assertTrue(DetailsText.of(context, pc).contains("Paired: no\n"));
    }

    @Test
    public void game_saysItsNameAndIds() {
        assertEquals("Name: Star Courier\nHDR: yes\nID: 7\nUUID: u-7", DetailsText.of(context, new NvApp("Star Courier", "u-7", 7, true)));
        assertEquals("Name: Star Courier\nID: 7", DetailsText.of(context, new NvApp("Star Courier", null, 7, false)));
    }
}
