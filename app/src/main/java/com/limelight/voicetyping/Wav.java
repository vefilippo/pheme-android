package com.limelight.voicetyping;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Minimal WAV encoder for mono 16-bit PCM. */
public final class Wav {
    private static final int HEADER = 44;

    private Wav() {}

    /** Returns a complete WAV file: 44-byte header followed by little-endian samples. */
    public static byte[] encode(short[] pcm, int sampleRate) {
        int dataBytes = pcm.length * 2;
        ByteBuffer b = ByteBuffer.allocate(HEADER + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'R', 'I', 'F', 'F'}).putInt(HEADER - 8 + dataBytes);
        b.put(new byte[] {'W', 'A', 'V', 'E'});
        b.put(new byte[] {'f', 'm', 't', ' '}).putInt(16);
        b.putShort((short) 1);            // PCM
        b.putShort((short) 1);            // mono
        b.putInt(sampleRate);
        b.putInt(sampleRate * 2);         // byte rate
        b.putShort((short) 2);            // block align
        b.putShort((short) 16);           // bits per sample
        b.put(new byte[] {'d', 'a', 't', 'a'}).putInt(dataBytes);
        b.asShortBuffer().put(pcm);
        return b.array();
    }
}
