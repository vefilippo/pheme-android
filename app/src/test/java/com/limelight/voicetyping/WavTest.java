package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class WavTest {
    @Test public void writesStandardHeader() {
        short[] pcm = new short[1600];
        pcm[0] = 0x1234;
        pcm[1599] = -2;
        byte[] wav = Wav.encode(pcm, 16000);
        assertEquals(3244, wav.length);
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
        assertEquals(3236, b.getInt(4));
        assertEquals("WAVE", new String(wav, 8, 4, StandardCharsets.US_ASCII));
        assertEquals("fmt ", new String(wav, 12, 4, StandardCharsets.US_ASCII));
        assertEquals(16, b.getInt(16));
        assertEquals(1, b.getShort(20)); // PCM
        assertEquals(1, b.getShort(22)); // channels
        assertEquals(16000, b.getInt(24));
        assertEquals(32000, b.getInt(28)); // byte rate
        assertEquals(2, b.getShort(32)); // block align
        assertEquals(16, b.getShort(34)); // bits per sample
        assertEquals("data", new String(wav, 36, 4, StandardCharsets.US_ASCII));
        assertEquals(3200, b.getInt(40));
        assertEquals(0x1234, b.getShort(44));
        assertEquals(-2, b.getShort(44 + 2 * 1599));
    }
}
