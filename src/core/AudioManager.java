package core;

import java.awt.Color;
import java.util.function.BiConsumer;
import javax.sound.sampled.*;
import javax.swing.SwingUtilities;

public class AudioManager {
    private final BiConsumer<String, Color> logger;
    private volatile boolean sirenRunning = false;
    private volatile Thread  sirenThread  = null;

    public AudioManager(BiConsumer<String, Color> logger) {
        this.logger = logger;
    }

    public boolean isSirenRunning() { return sirenRunning; }

    public void playAlertSound() {
        java.awt.Toolkit.getDefaultToolkit().beep();
        new Thread(() -> {
            try {
                int sampleRate = 44100, freq = 880, durationMs = 700;
                int samples = sampleRate * durationMs / 1000;
                byte[] buf = new byte[samples * 2];
                for (int i = 0; i < samples; i++) {
                    double angle = 2.0 * Math.PI * freq * i / sampleRate;
                    double env   = Math.min(1.0, (double)(samples - i) / (sampleRate * 0.1));
                    short  val   = (short)(Math.sin(angle) * env * Short.MAX_VALUE * 0.75);
                    buf[i * 2]     = (byte)(val & 0xFF);
                    buf[i * 2 + 1] = (byte)((val >> 8) & 0xFF);
                }
                AudioFormat fmt = new AudioFormat(sampleRate, 16, 1, true, false);
                SourceDataLine sdl = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, fmt));
                sdl.open(fmt); sdl.start();
                sdl.write(buf, 0, buf.length);
                sdl.drain(); sdl.close();
            } catch (Exception ignored) {}
        }, "alert-sound").start();
    }

    public void startSirenSound() {
        if (sirenRunning) return;
        sirenRunning = true;
        sirenThread = new Thread(() -> {
            SourceDataLine sdl = null;
            try {
                AudioFormat fmt = new AudioFormat(44100, 16, 1, true, false);
                sdl = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, fmt));
                sdl.open(fmt); sdl.start();
                while (sirenRunning && !Thread.currentThread().isInterrupted()) {
                    writeTone(sdl, 760, 190);
                    writeTone(sdl, 1120, 190);
                }
            } catch (Exception e) {
                SwingUtilities.invokeLater(() ->
                    logger.accept("Siren sound failed: " + e.getMessage(), Constants.C_MED));
            } finally {
                if (sdl != null) {
                    try { sdl.drain(); } catch (Exception ig) {}
                    try { sdl.stop();  } catch (Exception ig) {}
                    try { sdl.close(); } catch (Exception ig) {}
                }
                sirenRunning = false;
            }
        }, "siren-sound");
        sirenThread.setDaemon(true);
        sirenThread.start();
    }

    public void stopSirenSound() {
        sirenRunning = false;
        Thread t = sirenThread;
        sirenThread = null;
        if (t != null) t.interrupt();
    }

    private void writeTone(SourceDataLine sdl, int freq, int durationMs) {
        int sampleRate = 44100;
        int samples    = sampleRate * durationMs / 1000;
        byte[] buf     = new byte[samples * 2];
        for (int i = 0; i < samples; i++) {
            double angle = 2.0 * Math.PI * freq * i / sampleRate;
            short  val   = (short)(Math.sin(angle) * Short.MAX_VALUE * 0.35);
            buf[i * 2]     = (byte)(val & 0xFF);
            buf[i * 2 + 1] = (byte)((val >> 8) & 0xFF);
        }
        sdl.write(buf, 0, buf.length);
    }
}
