package com.abixlab.audioplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class PlayerService extends Service {

    public static final String PREFS = "abix_player";
    public static final String ACTION_TOGGLE = "com.abixlab.audioplayer.TOGGLE";
    public static final String ACTION_STOP = "com.abixlab.audioplayer.STOP";

    public static PlayerService instance;

    public MediaPlayer deckA, deckB;
    public String titleA = "", titleB = "";
    public Uri uriA, uriB;
    public boolean loadedA = false, loadedB = false;
    public float volA = 1f, volB = 1f;
    public float balA = 0f, balB = 0f;
    public boolean splitMode = false;

    // Each deck owns its queue so changing Deck A never overwrites Deck B's context.
    private final List<Uri> queueUrisA = new ArrayList<>();
    private final List<Uri> queueUrisB = new ArrayList<>();
    private final List<String> queueTitlesA = new ArrayList<>();
    private final List<String> queueTitlesB = new ArrayList<>();
    public int idxA = -1, idxB = -1;
    private boolean preparedA = false, preparedB = false;
    private boolean pendingPlayA = false, pendingPlayB = false;
    public boolean shuffleA = false, shuffleB = false;
    public int repeatA = 0, repeatB = 0; // 0 off, 1 all, 2 one

    private BassBoost bassA, bassB;
    private Equalizer eqA, eqB;
    private PowerManager.WakeLock wakeLock;
    private boolean pausedByHeadset = false;
    private boolean wasPlayingA = false, wasPlayingB = false;

    private final Handler sleepHandler = new Handler(Looper.getMainLooper());
    private Runnable sleepRunnable;
    public long sleepAtMs = 0;

    private final Random random = new Random();

    // ---------- lifecycle ----------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        deckA = new MediaPlayer();
        deckB = new MediaPlayer();
        createChannel();
        registerHeadset();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "abixplayer:play");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            if (ACTION_TOGGLE.equals(intent.getAction())) toggleBoth();
            if (ACTION_STOP.equals(intent.getAction())) { pauseDeck(deckA); pauseDeck(deckB); }
        }
        updateNotification();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(noisyReceiver); } catch (Exception ignored) {}
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null && deviceCallback != null) {
            try { am.unregisterAudioDeviceCallback(deviceCallback); } catch (Exception ignored) {}
        }
        cancelSleepTimer();
        releaseDeck(deckA);
        releaseDeck(deckB);
        deckA = null;
        deckB = null;
        releaseFx();
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) {}
        }
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // ---------- decks ----------

    public void setQueue(int deck, List<Uri> uris, List<String> titles, int index) {
        if (deck != 0 && deck != 1) return;
        List<Uri> targetUris = deck == 0 ? queueUrisA : queueUrisB;
        List<String> targetTitles = deck == 0 ? queueTitlesA : queueTitlesB;
        targetUris.clear();
        targetTitles.clear();
        if (uris != null) targetUris.addAll(uris);
        if (titles != null) targetTitles.addAll(titles);
        while (targetTitles.size() < targetUris.size()) targetTitles.add("Unknown track");
        while (targetTitles.size() > targetUris.size()) targetTitles.remove(targetTitles.size() - 1);
        int safeIndex = index >= 0 && index < targetUris.size() ? index : -1;
        if (deck == 0) idxA = safeIndex; else idxB = safeIndex;
    }

    public void loadDeck(int deck, Uri uri, String title) {
        if ((deck != 0 && deck != 1) || uri == null) return;

        MediaPlayer previous = deck == 0 ? deckA : deckB;
        releaseFxForDeck(deck);
        releaseDeck(previous);
        final MediaPlayer mp = new MediaPlayer();
        if (deck == 0) {
            deckA = mp;
            loadedA = true;
            preparedA = false;
            pendingPlayA = false;
            titleA = title == null || title.trim().isEmpty() ? "Unknown track" : title;
            uriA = uri;
        } else {
            deckB = mp;
            loadedB = true;
            preparedB = false;
            pendingPlayB = false;
            titleB = title == null || title.trim().isEmpty() ? "Unknown track" : title;
            uriB = uri;
        }

        final int d = deck;
        try {
            mp.setOnPreparedListener(p -> {
                if (p != (d == 0 ? deckA : deckB)) return;
                if (d == 0) preparedA = true; else preparedB = true;
                attachFx(d);
                applyVolumes();
                boolean shouldPlay = d == 0 ? pendingPlayA : pendingPlayB;
                if (d == 0) pendingPlayA = false; else pendingPlayB = false;
                if (shouldPlay) playDeck(p);
                updateNotification();
            });
            mp.setOnCompletionListener(p -> onDeckCompleted(d, p));
            mp.setOnErrorListener((p, what, extra) -> {
                if (p == (d == 0 ? deckA : deckB)) {
                    if (d == 0) {
                        loadedA = false; preparedA = false; pendingPlayA = false;
                        titleA = ""; uriA = null;
                        deckA = new MediaPlayer();
                    } else {
                        loadedB = false; preparedB = false; pendingPlayB = false;
                        titleB = ""; uriB = null;
                        deckB = new MediaPlayer();
                    }
                    releaseFxForDeck(d);
                    releaseDeck(p);
                    updateNotification();
                    Toast.makeText(this, "Unable to play this audio file", Toast.LENGTH_SHORT).show();
                }
                return true;
            });
            mp.setDataSource(this, uri);
            mp.prepareAsync();
            recordRecent(uri, titleAOrB(d));
        } catch (Exception e) {
            if (d == 0 && deckA == mp) {
                loadedA = false; preparedA = false; pendingPlayA = false;
                titleA = ""; uriA = null; deckA = new MediaPlayer();
            } else if (d == 1 && deckB == mp) {
                loadedB = false; preparedB = false; pendingPlayB = false;
                titleB = ""; uriB = null; deckB = new MediaPlayer();
            }
            releaseFxForDeck(d);
            releaseDeck(mp);
            Toast.makeText(this, "Could not open this audio file", Toast.LENGTH_SHORT).show();
        }
        updateNotification();
    }

    private String titleAOrB(int deck) { return deck == 0 ? titleA : titleB; }

    private void onDeckCompleted(int deck, MediaPlayer completedPlayer) {
        if (completedPlayer != (deck == 0 ? deckA : deckB)) return;
        int repeat = deck == 0 ? repeatA : repeatB;
        if (repeat == 2) {
            try { completedPlayer.seekTo(0); completedPlayer.start(); } catch (Exception ignored) {}
            return;
        }
        List<Uri> queue = deck == 0 ? queueUrisA : queueUrisB;
        if (!queue.isEmpty()) next(deck, true);
        updateNotification();
    }

    public void next(int deck, boolean auto) {
        List<Uri> uris = deck == 0 ? queueUrisA : queueUrisB;
        List<String> titles = deck == 0 ? queueTitlesA : queueTitlesB;
        if (uris.isEmpty()) return;
        boolean shuffle = deck == 0 ? shuffleA : shuffleB;
        int repeat = deck == 0 ? repeatA : repeatB;
        int idx = deck == 0 ? idxA : idxB;
        int next;
        if (shuffle && uris.size() > 1) {
            do { next = random.nextInt(uris.size()); } while (next == idx);
        } else {
            next = idx < 0 ? 0 : idx + 1;
            if (next >= uris.size()) {
                if (auto && repeat != 1) return; // stop at end unless repeat-all
                next = 0;
            }
        }
        if (deck == 0) idxA = next; else idxB = next;
        loadDeck(deck, uris.get(next), titles.get(next));
        playDeck(deck == 0 ? deckA : deckB);
    }

    public void prev(int deck) {
        List<Uri> uris = deck == 0 ? queueUrisA : queueUrisB;
        List<String> titles = deck == 0 ? queueTitlesA : queueTitlesB;
        if (uris.isEmpty()) return;
        int idx = deck == 0 ? idxA : idxB;
        int prev = idx <= 0 ? uris.size() - 1 : idx - 1;
        if (deck == 0) idxA = prev; else idxB = prev;
        loadDeck(deck, uris.get(prev), titles.get(prev));
        playDeck(deck == 0 ? deckA : deckB);
    }

    public void playDeck(MediaPlayer mp) {
        if (mp == null) return;
        if (mp == deckA && !preparedA) {
            if (loadedA) pendingPlayA = true;
            updateNotification();
            return;
        }
        if (mp == deckB && !preparedB) {
            if (loadedB) pendingPlayB = true;
            updateNotification();
            return;
        }
        try { if (!mp.isPlaying()) mp.start(); } catch (Exception ignored) {}
        updateWakeLock();
        updateNotification();
    }

    public void pauseDeck(MediaPlayer mp) {
        if (mp == deckA) pendingPlayA = false;
        if (mp == deckB) pendingPlayB = false;
        try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Exception ignored) {}
        updateWakeLock();
        updateNotification();
    }

    public void toggleDeck(int deck) {
        MediaPlayer mp = deck == 0 ? deckA : deckB;
        if (mp == null) return;
        if (isPlaying(mp)) {
            pauseDeck(mp);
        } else if (deck == 0 && !preparedA && loadedA) {
            pendingPlayA = !pendingPlayA;
            updateNotification();
        } else if (deck == 1 && !preparedB && loadedB) {
            pendingPlayB = !pendingPlayB;
            updateNotification();
        } else {
            playDeck(mp);
        }
    }

    public void toggleBoth() {
        boolean anyPlayingOrPending = isPlaying(deckA) || isPlaying(deckB) || pendingPlayA || pendingPlayB;
        if (anyPlayingOrPending) { pauseDeck(deckA); pauseDeck(deckB); }
        else {
            if (loadedA) playDeck(deckA);
            if (loadedB) playDeck(deckB);
        }
    }

    public boolean isPlaying(MediaPlayer mp) {
        try { return mp != null && mp.isPlaying(); } catch (Exception e) { return false; }
    }

    private void releaseDeck(MediaPlayer mp) {
        if (mp == null) return;
        try { mp.stop(); } catch (Exception ignored) {}
        try { mp.release(); } catch (Exception ignored) {}
    }

    // ---------- recently played ----------

    private void recordRecent(Uri uri, String title) {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            String line = uri.toString() + "\t" + title;
            String old = sp.getString("recent", "");
            List<String> lines = new ArrayList<>();
            lines.add(line);
            if (old != null && !old.isEmpty()) {
                for (String l : old.split("\n")) {
                    if (!l.isEmpty() && !l.startsWith(uri.toString() + "\t") && lines.size() < 20) lines.add(l);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (String l : lines) { if (sb.length() > 0) sb.append("\n"); sb.append(l); }
            sp.edit().putString("recent", sb.toString()).apply();
        } catch (Exception ignored) {}
    }

    // ---------- sleep timer ----------

    public void setSleepTimer(int minutes) {
        cancelSleepTimer();
        if (minutes <= 0) return;
        sleepAtMs = System.currentTimeMillis() + minutes * 60000L;
        sleepRunnable = () -> {
            sleepAtMs = 0;
            pauseDeck(deckA);
            pauseDeck(deckB);
            Toast.makeText(this, "⏱ Sleep timer — playback stopped", Toast.LENGTH_LONG).show();
        };
        sleepHandler.postDelayed(sleepRunnable, minutes * 60000L);
        Toast.makeText(this, "⏱ Sleep timer set: " + minutes + " min", Toast.LENGTH_SHORT).show();
    }

    public void cancelSleepTimer() {
        if (sleepRunnable != null) sleepHandler.removeCallbacks(sleepRunnable);
        sleepRunnable = null;
        sleepAtMs = 0;
    }

    // ---------- volume / channels ----------

    public void applyVolumes() {
        applyDeckVolume(deckA, volA, balA, true);
        applyDeckVolume(deckB, volB, balB, false);
    }

    private void applyDeckVolume(MediaPlayer mp, float vol, float bal, boolean isA) {
        if (mp == null) return;
        float left, right;
        if (splitMode) {
            left = isA ? vol : 0f;
            right = isA ? 0f : vol;
        } else {
            left = vol * (bal < 0 ? 1f : 1f - bal);
            right = vol * (bal > 0 ? 1f : 1f + bal);
        }
        try { mp.setVolume(left, right); } catch (Exception ignored) {}
    }

    // ---------- bass boost + EQ ----------

    private void releaseFxForDeck(int deck) {
        if (deck == 0) {
            try { if (bassA != null) bassA.release(); } catch (Exception ignored) {}
            try { if (eqA != null) eqA.release(); } catch (Exception ignored) {}
            bassA = null;
            eqA = null;
        } else {
            try { if (bassB != null) bassB.release(); } catch (Exception ignored) {}
            try { if (eqB != null) eqB.release(); } catch (Exception ignored) {}
            bassB = null;
            eqB = null;
        }
    }

    private void attachFx(int deck) {
        try {
            MediaPlayer mp = deck == 0 ? deckA : deckB;
            int session = mp.getAudioSessionId();
            releaseFxForDeck(deck);
            if (deck == 0) {
                bassA = new BassBoost(0, session);
                eqA = new Equalizer(0, session);
            } else {
                bassB = new BassBoost(0, session);
                eqB = new Equalizer(0, session);
            }
            applyFx();
        } catch (Exception ignored) {}
    }

    public void applyFx() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int bass = sp.getInt("bass", 0);
        int b = sp.getInt("eqBass", 0);
        int m = sp.getInt("eqMid", 0);
        int t = sp.getInt("eqTreble", 0);
        applyFxTo(bassA, eqA, bass, b, m, t);
        applyFxTo(bassB, eqB, bass, b, m, t);
    }

    private void applyFxTo(BassBoost bb, Equalizer eq, int bass, int b, int m, int t) {
        try {
            if (bb != null) {
                bb.setEnabled(bass > 0);
                if (bb.getStrengthSupported()) bb.setStrength((short) (bass * 10));
            }
        } catch (Exception ignored) {}
        try {
            if (eq != null) {
                eq.setEnabled(b != 0 || m != 0 || t != 0);
                short[] range = eq.getBandLevelRange();
                int bands = eq.getNumberOfBands();
                for (short i = 0; i < bands; i++) {
                    int freq = eq.getCenterFreq(i) / 1000;
                    int pct = freq < 250 ? b : (freq > 4000 ? t : m);
                    short level = (short) (pct >= 0 ? pct * range[1] / 100 : pct * (-range[0]) / 100);
                    eq.setBandLevel(i, level);
                }
            }
        } catch (Exception ignored) {}
    }

    private void releaseFx() {
        try { if (bassA != null) bassA.release(); } catch (Exception ignored) {}
        try { if (bassB != null) bassB.release(); } catch (Exception ignored) {}
        try { if (eqA != null) eqA.release(); } catch (Exception ignored) {}
        try { if (eqB != null) eqB.release(); } catch (Exception ignored) {}
    }

    // ---------- headset auto play/pause ----------

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) onHeadsetOut();
        }
    };

    private AudioDeviceCallback deviceCallback;

    private void registerHeadset() {
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, filter, RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(noisyReceiver, filter);
        }
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        deviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                for (AudioDeviceInfo d : addedDevices) if (isHeadset(d)) { onHeadsetIn(); break; }
            }
            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                for (AudioDeviceInfo d : removedDevices) if (isHeadset(d)) { onHeadsetOut(); break; }
            }
        };
        am.registerAudioDeviceCallback(deviceCallback, null);
    }

    private boolean isHeadset(AudioDeviceInfo d) {
        int t = d.getType();
        return t == AudioDeviceInfo.TYPE_WIRED_HEADSET
            || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            || t == AudioDeviceInfo.TYPE_USB_HEADSET
            || (Build.VERSION.SDK_INT >= 28 && t == AudioDeviceInfo.TYPE_BLE_HEADSET);
    }

    private boolean headsetAutoEnabled() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("headsetAuto", true);
    }

    private void onHeadsetOut() {
        if (!headsetAutoEnabled()) return;
        wasPlayingA = isPlaying(deckA) || pendingPlayA;
        wasPlayingB = isPlaying(deckB) || pendingPlayB;
        if (wasPlayingA || wasPlayingB) {
            pausedByHeadset = true;
            pauseDeck(deckA);
            pauseDeck(deckB);
            Toast.makeText(this, "🎧 Headphones disconnected — Paused", Toast.LENGTH_SHORT).show();
        }
    }

    private void onHeadsetIn() {
        if (!headsetAutoEnabled()) return;
        if (pausedByHeadset) {
            pausedByHeadset = false;
            if (wasPlayingA && loadedA) playDeck(deckA);
            if (wasPlayingB && loadedB) playDeck(deckB);
            wasPlayingA = wasPlayingB = false;
            Toast.makeText(this, "🎧 Headphones connected — Playing", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- notification / foreground ----------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(
                new NotificationChannel("player", "Playback", NotificationManager.IMPORTANCE_LOW));
        }
    }

    private PendingIntent pi(String action) {
        Intent i = new Intent(this, PlayerService.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, action.hashCode(), i, flags);
    }

    public void updateNotification() {
        String title = "ABIX Player";
        String text = "Load a song to start";
        if (loadedA && loadedB) text = titleA + "  +  " + titleB;
        else if (loadedA) text = titleA;
        else if (loadedB) text = titleB;
        boolean playing = isPlaying(deckA) || isPlaying(deckB);

        Intent open = new Intent(this, MainActivity.class);
        int oflags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open, oflags);

        Notification n = new Notification.Builder(this, "player")
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openPi)
            .setOngoing(playing)
            .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", pi(ACTION_TOGGLE))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pi(ACTION_STOP))
            .build();
        try { startForeground(42, n); } catch (Exception ignored) {}
    }

    private void updateWakeLock() {
        if (wakeLock == null) return;
        if (isPlaying(deckA) || isPlaying(deckB)) {
            if (!wakeLock.isHeld()) wakeLock.acquire(4 * 60 * 60 * 1000L);
        } else if (wakeLock.isHeld()) wakeLock.release();
    }
}
