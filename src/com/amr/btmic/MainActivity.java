package com.amr.btmic;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Turns the phone into a wireless microphone: it captures the built-in mic and
 * plays it out of the connected Bluetooth speaker, with three voice settings.
 *
 * Everything is built in code so the whole app is a couple of files that can be
 * read and rebuilt without an IDE.
 */
public class MainActivity extends Activity {

    private static final int SAMPLE_RATE = 16000;
    private static final int CHUNK = 480;          // 30 ms of audio per pass
    private static final int PERM_REQUEST = 1001;

    private static final float PITCH_NORMAL = 1.00f;
    private static final float PITCH_DEEP = 0.72f;
    private static final float PITCH_CHILD = 1.45f;

    private static final int COLOR_BG = 0xFF101014;
    private static final int COLOR_CARD = 0xFF262B33;
    private static final int COLOR_CARD_EDGE = 0xFF3C4552;
    private static final int COLOR_ACCENT = 0xFFE8B84B;
    private static final int COLOR_TEXT = 0xFFEDEDED;
    private static final int COLOR_MUTED = 0xFF9AA0A6;
    private static final int COLOR_STATUS = 0xFFB9C4D0;
    private static final int COLOR_TIP = 0xFF6E767F;

    private AudioRecord recorder;
    private AudioTrack player;
    private Thread worker;
    private PitchShifter shifter = new PitchShifter();

    private volatile boolean running = false;
    private volatile float pitch = PITCH_NORMAL;
    private volatile boolean frameworkShift = true;

    private Button startButton;
    private Button normalButton;
    private Button deepButton;
    private Button childButton;
    private TextView statusText;
    private TextView deviceText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildUi());
        updateModeButtons();
        updateDeviceLabel();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateDeviceLabel();
        if (!hasRecordPermission()) {
            requestPermissions();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Version 1 keeps the mic alive only while the app is on screen.
        if (running) {
            stopMic();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseAudio();
    }

    // ------------------------------------------------------------------ the screen

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("مايك بلوتوث");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(8), 0, dp(4));
        root.addView(title);

        deviceText = new TextView(this);
        deviceText.setTextColor(COLOR_MUTED);
        deviceText.setTextSize(15);
        deviceText.setGravity(Gravity.CENTER);
        deviceText.setPadding(0, 0, 0, dp(18));
        root.addView(deviceText);

        TextView voiceLabel = new TextView(this);
        voiceLabel.setText("نوع الصوت");
        voiceLabel.setTextColor(COLOR_MUTED);
        voiceLabel.setTextSize(15);
        voiceLabel.setPadding(0, 0, 0, dp(8));
        root.addView(voiceLabel);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, dp(24));

        normalButton = makeModeButton("عادي");
        deepButton = makeModeButton("تخين");
        childButton = makeModeButton("طفل");

        LinearLayout.LayoutParams third = new LinearLayout.LayoutParams(0,
                dp(76), 1f);
        third.setMargins(dp(4), 0, dp(4), 0);
        row.addView(normalButton, third);
        row.addView(deepButton, new LinearLayout.LayoutParams(third));
        row.addView(childButton, new LinearLayout.LayoutParams(third));
        root.addView(row);

        View.OnClickListener modeClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (v == normalButton) {
                    setPitch(PITCH_NORMAL);
                } else if (v == deepButton) {
                    setPitch(PITCH_DEEP);
                } else {
                    setPitch(PITCH_CHILD);
                }
            }
        };
        normalButton.setOnClickListener(modeClick);
        deepButton.setOnClickListener(modeClick);
        childButton.setOnClickListener(modeClick);

        statusText = new TextView(this);
        statusText.setText("الميك واقف");
        statusText.setTextColor(COLOR_STATUS);
        statusText.setTextSize(17);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(0, 0, 0, dp(20));
        root.addView(statusText);

        startButton = new Button(this);
        startButton.setText("ابدأ");
        startButton.setTextSize(26);
        startButton.setTypeface(null, android.graphics.Typeface.BOLD);
        startButton.setTextColor(Color.WHITE);
        startButton.setBackground(makeBackground(false, COLOR_ACCENT));
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) {
                    stopMic();
                } else if (hasRecordPermission()) {
                    startMic();
                } else {
                    requestPermissions();
                }
            }
        });
        root.addView(startButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(110)));

        TextView tip = new TextView(this);
        tip.setText("سيب التطبيق مفتوح على الشاشة. قرّب الموبايل من بقك، وبعّد "
                + "الموبايل عن السماعة عشان ما يعملش صفير.");
        tip.setTextColor(COLOR_TIP);
        tip.setTextSize(13);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, dp(20), 0, 0);
        root.addView(tip);

        return root;
    }

    private Button makeModeButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(19);
        b.setBackground(makeBackground(false, COLOR_CARD));
        return b;
    }

    private GradientDrawable makeBackground(boolean selected, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(14));
        if (selected) {
            d.setColor(COLOR_ACCENT);
            d.setStroke(dp(1), COLOR_ACCENT);
        } else {
            d.setColor(fill);
            d.setStroke(dp(1), COLOR_CARD_EDGE);
        }
        return d;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ permissions

    private boolean hasRecordPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.BLUETOOTH_CONNECT
            }, PERM_REQUEST);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                    PERM_REQUEST);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != PERM_REQUEST) {
            return;
        }
        if (hasRecordPermission()) {
            updateDeviceLabel();
            Toast.makeText(this, "تمام، الإذن اتاخد", Toast.LENGTH_SHORT).show();
        } else {
            statusText.setText("محتاج إذن الميكروفون");
            Toast.makeText(this, "لازم تسمح للميكروفون عشان التطبيق يشتغل",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ audio

    private void setPitch(float p) {
        pitch = p;
        if (running) {
            applyPitch();
        }
        updateModeButtons();
    }

    private void applyPitch() {
        if (player == null || !frameworkShift) {
            return;
        }
        try {
            PlaybackParams params = player.getPlaybackParams();
            params.setSpeed(1.0f);
            params.setPitch(pitch);
            player.setPlaybackParams(params);
        } catch (Throwable t) {
            // Some phones reject runtime pitch changes: fall back to our own shifter.
            frameworkShift = false;
            try {
                PlaybackParams flat = player.getPlaybackParams();
                flat.setSpeed(1.0f);
                flat.setPitch(1.0f);
                player.setPlaybackParams(flat);
            } catch (Throwable ignored) {
            }
        }
    }

    private void startMic() {
        int minRec = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minRec <= 0 || minOut <= 0) {
            statusText.setText("مش قادر أشغل الميك");
            return;
        }

        // Keep the buffers small: every millisecond of buffering is added to the
        // Bluetooth delay the user already accepts.
        int recBuf = Math.max(minRec * 2, CHUNK * 4);
        int outBuf = Math.max(minOut, CHUNK * 2);

        try {
            recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBuf);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                statusText.setText("مش قادر أشغل الميك");
                releaseAudio();
                return;
            }

            player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(outBuf)
                    .build();
            if (player.getState() != AudioTrack.STATE_INITIALIZED) {
                statusText.setText("مش قادر أشغل الميك");
                releaseAudio();
                return;
            }
        } catch (Throwable t) {
            statusText.setText("مش قادر أشغل الميك\n" + t);
            releaseAudio();
            return;
        }

        AudioDeviceInfo bt = findBluetoothOutput();
        if (bt != null) {
            try {
                player.setPreferredDevice(bt);
            } catch (Throwable ignored) {
            }
        }

        frameworkShift = true;
        running = true;
        shifter = new PitchShifter();
        recorder.startRecording();
        player.play();
        applyPitch();

        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "mic-loop");
        worker.start();

        startButton.setText("قف");
        startButton.setBackground(makeBackground(true, COLOR_ACCENT));
        startButton.setTextColor(Color.BLACK);
        statusText.setText(bt != null
                ? "شغال على سماعة البلوتوث"
                : "شغال على سماعة الموبايل (مفيش بلوتوث متصل)");
        updateDeviceLabel();
    }

    private void loop() {
        short[] in = new short[CHUNK];
        short[] out = new short[CHUNK];
        while (running) {
            try {
                AudioRecord rec = recorder;
                AudioTrack play = player;
                if (rec == null || play == null) {
                    break;
                }
                int n = rec.read(in, 0, in.length);
                if (n <= 0) {
                    continue;
                }
                if (frameworkShift) {
                    play.write(in, 0, n);
                } else {
                    shifter.process(in, n, out, pitch);
                    play.write(out, 0, n);
                }
            } catch (Throwable t) {
                // A released recorder or track must not take the app down.
                if (!running) {
                    break;
                }
            }
        }
    }

    private void stopMic() {
        running = false;
        Thread t = worker;
        worker = null;
        if (t != null) {
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
            }
        }
        releaseAudio();
        startButton.setText("ابدأ");
        startButton.setBackground(makeBackground(false, COLOR_ACCENT));
        startButton.setTextColor(Color.WHITE);
        statusText.setText("الميك واقف");
        updateDeviceLabel();
    }

    private void releaseAudio() {
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (Throwable ignored) {
            }
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            recorder = null;
        }
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
    }

    // ------------------------------------------------------------------ bluetooth

    private AudioDeviceInfo findBluetoothOutput() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) {
                return null;
            }
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int type = d.getType();
                if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                    return d;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void updateDeviceLabel() {
        AudioDeviceInfo bt = findBluetoothOutput();
        if (bt == null) {
            deviceText.setText("مفيش سماعة بلوتوث متصلة");
            return;
        }
        CharSequence name = null;
        try {
            name = bt.getProductName();
        } catch (Throwable ignored) {
        }
        String label = name == null ? "" : name.toString();
        deviceText.setText("متصل بـ: " + label);
    }

    private void updateModeButtons() {
        styleMode(normalButton, Math.abs(pitch - PITCH_NORMAL) < 0.01f);
        styleMode(deepButton, Math.abs(pitch - PITCH_DEEP) < 0.01f);
        styleMode(childButton, Math.abs(pitch - PITCH_CHILD) < 0.01f);
    }

    private void styleMode(Button b, boolean selected) {
        if (b == null) {
            return;
        }
        b.setBackground(makeBackground(selected, COLOR_CARD));
        b.setTextColor(selected ? Color.BLACK : COLOR_TEXT);
    }
}

/**
 * Real-time pitch shifter, used only on phones whose AudioTrack refuses runtime
 * pitch changes. Two read taps run over a ring buffer, each moving at `ratio`
 * samples per output sample, and a triangular crossfade keeps their sum
 * continuous. Cheap, good enough for speech, colours the voice a little.
 */
class PitchShifter {

    private static final int SIZE = 1024;      // ~64 ms at 16 kHz
    private static final int HALF = SIZE / 2;
    private static final int MASK = SIZE - 1;

    private final float[] buf = new float[SIZE];
    private int write;
    private double delay = HALF * 0.5;

    void process(short[] in, int n, short[] out, float ratio) {
        if (Math.abs(ratio - 1f) < 0.005f) {
            System.arraycopy(in, 0, out, 0, n);
            for (int i = 0; i < n; i++) {
                buf[write] = in[i] / 32768f;
                write = (write + 1) & MASK;
            }
            return;
        }

        double delayStep = 1.0 - ratio;

        for (int i = 0; i < n; i++) {
            buf[write] = in[i] / 32768f;

            double d1 = delay;
            double d2 = d1 + HALF;
            if (d2 >= SIZE) {
                d2 -= SIZE;
            }

            float s1 = read(write - d1);
            float s2 = read(write - d2);

            float g1 = (float) (1.0 - Math.abs(d1 - HALF) / HALF);
            float g2 = (float) (1.0 - Math.abs(d2 - HALF) / HALF);

            float v = s1 * g1 + s2 * g2;
            if (v > 1f) {
                v = 1f;
            } else if (v < -1f) {
                v = -1f;
            }
            out[i] = (short) (v * 32767f);

            delay += delayStep;
            if (delay >= SIZE) {
                delay -= SIZE;
            } else if (delay < 0) {
                delay += SIZE;
            }
            write = (write + 1) & MASK;
        }
    }

    private float read(double pos) {
        while (pos < 0) {
            pos += SIZE;
        }
        while (pos >= SIZE) {
            pos -= SIZE;
        }
        int i0 = (int) pos;
        float f = (float) (pos - i0);
        int i1 = (i0 + 1) & MASK;
        return buf[i0] * (1f - f) + buf[i1] * f;
    }
}
