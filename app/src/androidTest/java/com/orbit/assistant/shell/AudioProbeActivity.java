package com.orbit.assistant.shell;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;

/**
 * \u6b63\u5728\u51fa\u58f0\u7684\u63a2\u9488\u9875:\u6253\u5f00\u540e\u4e00\u76f4\u5faa\u73af\u64ad\u653e\u4e00\u6bb5\u65e0\u58f0\u7684\u58f0\u97f3(\u64ad\u653e\u5668\u72b6\u6001\u662f\u300c\u5728\u64ad\u300d,\u542c\u4e0d\u5230),\u5173\u6389\u65f6\u505c\u4e0b\u3002
 * \u5176\u4f59\u540c {@link ShellProbeActivity}(\u628a\u5c4f\u3001\u4efb\u52a1\u62a5\u7ed9\u6d4b\u8bd5)\u3002\u4efb\u52a1\u7ed3\u675f\u65f6\u300c\u6b63\u5728\u51fa\u58f0\u7684 App \u9ed8\u8ba4\u5173\u6389\u300d\u7528\u5b83\u6765\u6d4b\u3002
 */
public class AudioProbeActivity extends ShellProbeActivity {
    private static final int RATE = 8000;
    private AudioTrack track;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        short[] silence = new short[RATE / 2];
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(silence.length * 2)
                .build();
        track.write(silence, 0, silence.length);
        track.setLoopPoints(0, silence.length, -1);
        track.play();
    }

    @Override
    protected void onDestroy() {
        if (track != null) {
            try {
                track.stop();
            } catch (IllegalStateException ignored) {
                // \u6ca1\u5f00\u59cb\u64ad\u653e\u5c31\u88ab\u5173\u6389\u4e86
            }
            track.release();
            track = null;
        }
        super.onDestroy();
    }
}
