package com.limelight.binding.audio.usb;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A ready USB headset whose capture stream is 48 kHz mono 16-bit and returns the queued chunks,
 * for tests outside this package (the stream config type is package-private).
 */
public final class FakeUsbHeadset implements UsbHeadsetPcmSource.Provider {
    private final LinkedBlockingQueue<byte[]> chunks = new LinkedBlockingQueue<>();

    /** Queues 48 kHz mono samples for the capture stream to return. */
    public void queue(short[] samples) {
        byte[] b = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            b[2 * i] = (byte) samples[i];
            b[2 * i + 1] = (byte) (samples[i] >> 8);
        }
        chunks.add(b);
    }

    @Override public boolean isHeadsetReady() { return true; }
    @Override public String headsetLabel() { return "Fake headset"; }

    @Override
    public UsbHeadsetPcmSource.CaptureInput openCapture() {
        UacDescriptors.AltSetting alt = new UacDescriptors.AltSetting();
        alt.isInput = true;
        alt.channels = 1;
        alt.subframeBytes = 2;
        alt.bitResolution = 16;
        final UacStreamConfig cfg = new UacStreamConfig(alt, 48000);
        return new UsbHeadsetPcmSource.CaptureInput() {
            private volatile boolean closed;

            @Override public UacStreamConfig config() { return cfg; }
            @Override public boolean start() { return true; }

            @Override
            public int read(byte[] buf, int max, int timeoutMs) {
                if (closed) return -1;
                try {
                    byte[] c = chunks.poll(timeoutMs, TimeUnit.MILLISECONDS);
                    if (c == null) return closed ? -1 : 0;
                    int n = Math.min(max, c.length);
                    System.arraycopy(c, 0, buf, 0, n);
                    return n;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return -1;
                }
            }

            @Override public void close() { closed = true; }
        };
    }
}
