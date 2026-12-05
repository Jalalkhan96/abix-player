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

    // queues — v4.3: har deck ki APNI independent queue (pehle ek shared list thi)
    public final List<Uri> queueUrisA = new ArrayList<>();
    public final List<String> queueTitlesA = new ArrayList<>();
    public final List<Uri> queueUrisB = new ArrayList<>();
    public final List<String> queueTitlesB = new ArrayList<>();
    public int idxA = -1, idxB = -1;
    public boolean shuffleA = false, shuffleB = false;
    public int repeatA = 0, repeatB = 0; // 0 off, 1 all, 2 one

    // v4.3: safe async playback state
    public boolean preparedA = false, preparedB = false;
    private boolean pendingPlayA = false, pendingPlayB = false;
    private int errorCountA = 0, errorCountB = 0;

    private List<Uri> queueUris(int deck) { return deck == 0 ? queueUrisA : queueUrisB; }
    private List<String> queueTitles(int deck) { return deck == 0 ? queueTitlesA : queueTitlesB; }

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
        if (am != null && deviceCallback != null) am.unregisterAudioDeviceCallback(deviceCallback);
        cancelSleepTimer();
        releaseDeck(deckA); releaseDeck(deckB);
        releaseFx();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // ---------- decks ----------

    public void setQueue(int deck, List<Uri> uris, List<String> titles, int index) {
        List<Uri> qu = queueUris(deck);
        List<String> qt = queueTitles(deck);
        qu.clear();
        qu.addAll(uris);
        qt.clear();
        qt.addAll(titles);
        if (deck == 0) idxA = index; else idxB = index;
    }

    public void loadDeck(int deck, Uri uri, String title) {
        MediaPlayer mp = deck == 0 ? deckA : deckB;
        final int d = deck;
        // purane session ke audio effects pehle saaf karo (v4.3 cleanup)
        releaseFxFor(deck);
        if (deck == 0) { preparedA = false; pendingPlayA = false; }
        else { preparedB = false; pendingPlayB = false; }
        try {
            mp.reset();
            mp.setDataSource(this, uri);
            mp.setOnPreparedListener(p -> {
                if (d == 0) preparedA = true; else preparedB = true;
                if (d == 0) errorCountA = 0; else errorCountB = 0;
                attachFx(d);
                applyVolumes();
                boolean want = d == 0 ? pendingPlayA : pendingPlayB;
                if (d == 0) pendingPlayA = false; else pendingPlayB = false;
                if (want) playDeck(p);
                updateNotification();
            });
            mp.setOnCompletionListener(p -> onDeckCompleted(d));
            mp.setOnErrorListener((p, what, extra) -> {
                onDeckError(d, uri, title);
                return true; // handled — default error UI nahi
            });
            mp.prepareAsync();
            if (deck == 0) { titleA = title; uriA = uri; loadedA = true; }
            else { titleB = title; uriB = uri; loadedB = true; }
            recordRecent(uri, title);
        } catch (Exception e) {
            if (deck == 0) loadedA = false; else loadedB = false;
        }
        updateNotification();
    }

    // v4.3: loading error se recovery — ek dafa reload, phir queue ka next track
    private void onDeckError(int deck, Uri uri, String title) {
        if (deck == 0) preparedA = false; else preparedB = false;
        int count = deck == 0 ? ++errorCountA : ++errorCountB;
        if (count <= 1 && uri != null) {
            // ek retry: wahi track dobara load karo
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                boolean wantPlay = deck == 0 ? pendingPlayA : pendingPlayB;
                loadDeck(deck, uri, title);
                if (wantPlay) playDeck(deck == 0 ? deckA : deckB);
            }, 600);
            return;
        }
        if (deck == 0) { errorCountA = 0; loadedA = false; } else { errorCountB = 0; loadedB = false; }
        Toast.makeText(this, "⚠ Track load nahi ho saka — skip kar raha hoon", Toast.LENGTH_SHORT).show();
        if (!queueUris(deck).isEmpty()) next(deck, true);
        updateNotification();
    }

    private void onDeckCompleted(int deck) {
        int repeat = deck == 0 ? repeatA : repeatB;
        MediaPlayer mp = deck == 0 ? deckA : deckB;
        if (repeat == 2) {
            try { mp.seekTo(0); mp.start(); } catch (Exception ignored) {}
            return;
        }
        if (!queueUris(deck).isEmpty()) next(deck, true);
        updateNotification();
    }

    public void next(int deck, boolean auto) {
        List<Uri> qu = queueUris(deck);
        List<String> qt = queueTitles(deck);
        if (qu.isEmpty()) return;
        boolean shuffle = deck == 0 ? shuffleA : shuffleB;
        int repeat = deck == 0 ? repeatA : repeatB;
        int idx = deck == 0 ? idxA : idxB;
        int next;
        if (shuffle && qu.size() > 1) {
            do { next = random.nextInt(qu.size()); } while (next == idx);
        } else {
            next = idx + 1;
            if (next >= qu.size()) {
                if (auto && repeat != 1) return; // stop at end unless repeat-all
                next = 0;
            }
        }
        if (deck == 0) idxA = next; else idxB = next;
        loadDeck(deck, qu.get(next), qt.get(next));
        playDeck(deck == 0 ? deckA : deckB);
    }

    public void prev(int deck) {
        List<Uri> qu = queueUris(deck);
        List<String> qt = queueTitles(deck);
        if (qu.isEmpty()) return;
        int idx = deck == 0 ? idxA : idxB;
        int prev = idx - 1;
        if (prev < 0) prev = qu.size() - 1;
        if (deck == 0) idxA = prev; else idxB = prev;
        loadDeck(deck, qu.get(prev), qt.get(prev));
        playDeck(deck == 0 ? deckA : deckB);
    }

    public void playDeck(MediaPlayer mp) {
        if (mp == null) return;
        boolean isA = mp == deckA;
        boolean prepared = isA ? preparedA : preparedB;
        if (!prepared) {
            // abhi prepare ho raha hai — prepared hote hi khud chalega (v4.3 safe async)
            if (isA) pendingPlayA = true; else pendingPlayB = true;
            return;
        }
        try { if (!mp.isPlaying()) mp.start(); } catch (Exception ignored) {}
        updateWakeLock();
        updateNotification();
    }

    public void pauseDeck(MediaPlayer mp) {
        if (mp == null) return;
        if (mp == deckA) pendingPlayA = false; else pendingPlayB = false;
        try { if (mp.isPlaying()) mp.pause(); } catch (Exception ignored) {}
        updateWakeLock();
        updateNotification();
    }

    public void toggleDeck(int deck) {
        MediaPlayer mp = deck == 0 ? deckA : deckB;
        if (mp == null) return;
        boolean pending = deck == 0 ? pendingPlayA : pendingPlayB;
        try {
            if (mp.isPlaying() || pending) pauseDeck(mp); else playDeck(mp);
        } catch (Exception ignored) {}
    }

    public void toggleBoth() {
        boolean anyPlaying = isPlaying(deckA) || isPlaying(deckB);
        if (anyPlaying) { pauseDeck(deckA); pauseDeck(deckB); }
        else {
            if (loadedA) playDeck(deckA);
            if (loadedB) playDeck(deckB);
        }
    }

    public boolean isPlaying(MediaPlayer mp) {
        try { return mp != null && mp.isPlaying(); } catch (Exception e) { return false; }
    }

    private void releaseDeck(MediaPlayer mp) {
        try { if (mp != null) { mp.stop(); mp.release(); } } catch (Exception ignored) {}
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

    private void attachFx(int deck) {
        try {
            MediaPlayer mp = deck == 0 ? deckA : deckB;
            int session = mp.getAudioSessionId();
            if (deck == 0) {
                if (bassA != null) bassA.release();
                if (eqA != null) eqA.release();
                bassA = new BassBoost(0, session);
                eqA = new Equalizer(0, session);
            } else {
                if (bassB != null) bassB.release();
                if (eqB != null) eqB.release();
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
        bassA = bassB = null;
        eqA = eqB = null;
    }

    // v4.3: sirf ek deck ke effects saaf karo (naya track load hone se pehle)
    private void releaseFxFor(int deck) {
        try {
            if (deck == 0) {
                if (bassA != null) { bassA.release(); bassA = null; }
                if (eqA != null) { eqA.release(); eqA = null; }
            } else {
                if (bassB != null) { bassB.release(); bassB = null; }
                if (eqB != null) { eqB.release(); eqB = null; }
            }
        } catch (Exception ignored) {}
    }

    // ---------- headset auto play/pause ----------

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) onHeadsetOut();
            // v4.3: wired headset plug/unplug bhi suno (kuch phones par BECOMING_NOISY late aata hai)
            if (Intent.ACTION_HEADSET_PLUG.equals(intent.getAction())) {
                int state = intent.getIntExtra("state", -1);
                if (state == 0) onHeadsetOut();
                else if (state == 1) onHeadsetIn();
            }
        }
    };

    private AudioDeviceCallback deviceCallback;

    private void registerHeadset() {
        IntentFilter f = new IntentFilter();
        f.addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        f.addAction(Intent.ACTION_HEADSET_PLUG);
        registerReceiver(noisyReceiver, f);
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
        wasPlayingA = isPlaying(deckA);
        wasPlayingB = isPlaying(deckB);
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
