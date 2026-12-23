package com.temzit.music;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class PlayerService extends Service {
    static final String A_TOGGLE = "com.temzit.music.TOGGLE", A_NEXT = "com.temzit.music.NEXT",
            A_PREV = "com.temzit.music.PREV", A_STOP = "com.temzit.music.STOP";
    private static final String CHANNEL = "playback";

    interface Listener { void onChanged(); }

    static PlayerService inst;
    static final List<Listener> listeners = new ArrayList<>();
    static List<Track> queue = new ArrayList<>();
    static int index = -1;
    static boolean shuffle = false;
    static int repeat = 0; // 0 off, 1 all, 2 one
    static boolean playing = false;
    static long sleepEnd = 0;

    static long sleepRemaining() {
        return sleepEnd == 0 ? 0 : Math.max(0, sleepEnd - android.os.SystemClock.elapsedRealtime());
    }

    private final Runnable sleepRun = () -> { sleepEnd = 0; endSleep(); };
    private boolean fading = false;

    private void endSleep() {
        int f = Prefs.fade(this);
        if (f > 0 && playing && mp != null && prepared) startFade(f * 1000L);
        else pause();
        notifyAllListeners();
    }

    private void setVol(float v) { if (mp != null) { try { mp.setVolume(v, v); } catch (Exception ignored) {} } }

    /** Stops a sleep-timer fade that is still running and puts the volume back. */
    private void cancelFade() {
        if (!fading) return;
        fading = false;
        setVol(1f);
    }

    private void startFade(long total) {
        fading = true;
        final long t0 = android.os.SystemClock.uptimeMillis();
        handler.post(new Runnable() {
            @Override public void run() {
                if (!fading) return;
                float p = (android.os.SystemClock.uptimeMillis() - t0) / (float) total;
                if (p >= 1f) { pause(); return; }
                float v = (1f - p) * (1f - p);
                setVol(v);
                handler.postDelayed(this, 80);
            }
        });
    }

    void setSleep(int minutes) {
        handler.removeCallbacks(sleepRun);
        sleepEnd = android.os.SystemClock.elapsedRealtime() + minutes * 60000L;
        handler.postDelayed(sleepRun, minutes * 60000L);
        notifyAllListeners();
    }

    void cancelSleep() {
        handler.removeCallbacks(sleepRun);
        cancelFade();
        sleepEnd = 0;
        notifyAllListeners();
    }

    private MediaPlayer mp;
    private android.media.audiofx.Equalizer eq;
    private Silence silence;
    private long loadedId = Long.MIN_VALUE;
    private boolean countedPlay, startedLogged;
    private int playedSec = 0, tickN = 0;
    private long lastSkipAt = 0;
    static float speed = 1f;
    private boolean prepared = false;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focusReq;
    private boolean resumeOnFocus = false;
    private final Random rnd = new Random();
    private final ArrayList<Integer> history = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Bitmap art;
    private boolean foreground = false;

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    static void notifyAllListeners() {
        for (Listener l : new ArrayList<>(listeners)) l.onChanged();
    }

    /** Returns how many tracks were actually added. Starts playback if there is no queue yet. */
    static int addToQueue(Context c, List<Track> ts) {
        if (queue.isEmpty() || index < 0 || index >= queue.size()) {
            if (ts.isEmpty()) return 0;
            start(c, new ArrayList<>(ts), 0);
            return ts.size();
        }
        int n = 0;
        for (Track t : ts) {
            boolean dup = false;
            for (Track q : queue) if (q.id == t.id && q.uri.equals(t.uri)) { dup = true; break; }
            if (!dup) { queue.add(t); n++; }
        }
        notifyAllListeners();
        return n;
    }

    /** Removes tracks (matched by id) from the queue; the playing track is kept. Returns false if it was among them. */
    static boolean removeFromQueue(List<Track> ts) {
        Track cur = current();
        boolean keptCurrent = false;
        ArrayList<Track> rest = new ArrayList<>();
        for (Track q : queue) {
            boolean rm = false;
            for (Track t : ts) if (t.id == q.id && t.uri.equals(q.uri)) { rm = true; break; }
            if (rm && q == cur) { keptCurrent = true; rm = false; }
            if (!rm) rest.add(q);
        }
        queue = rest;
        index = cur == null ? -1 : queue.indexOf(cur);
        if (inst != null) inst.history.clear();
        notifyAllListeners();
        return !keptCurrent;
    }

    static void clearUpcoming() {
        if (index >= 0 && index + 1 < queue.size()) queue = new ArrayList<>(queue.subList(0, index + 1));
        if (inst != null) inst.history.clear();
        notifyAllListeners();
    }

    static void playAt(Context c, int i) {
        if (i < 0 || i >= queue.size()) return;
        if (inst == null) { start(c, queue, i); return; }
        if (i == index) { if (!playing) inst.play(); return; }
        if (index >= 0) {
            inst.history.add(index);
            if (inst.history.size() > 100) inst.history.remove(0);
        }
        index = i;
        inst.loadCurrent(true);
    }

    /** Removes the playing song from the queue and moves on to the song that takes its place. */
    static void removeCurrent() {
        if (current() == null) return;
        if (queue.size() <= 1) {
            queue = new ArrayList<>();
            index = -1;
            if (inst != null) { inst.history.clear(); inst.stopAll(); }
            notifyAllListeners();
            return;
        }
        boolean was = playing;
        queue.remove(index);
        if (index >= queue.size()) index = 0;
        if (inst != null) { inst.history.clear(); inst.loadCurrent(was); }
        notifyAllListeners();
    }

    static Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }

    @Override public void onCreate() {
        super.onCreate();
        Loc.set(this);
        inst = this;
        Stats.load(this);
        speed = 1f;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, Loc.s(R.string.playback), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        session = new MediaSession(this, "LocalMusic");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(true); }
            @Override public void onSkipToPrevious() { prev(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
            @Override public void onStop() { stopAll(); }
        });
        session.setActive(true);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (A_TOGGLE.equals(a)) { if (playing) pause(); else play(); }
        else if (A_NEXT.equals(a)) next(true);
        else if (A_PREV.equals(a)) prev();
        else if (A_STOP.equals(a)) stopAll();
        else if (!foreground) { updateNotification(); }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (artPool != null) { artPool.shutdownNow(); artPool = null; }
        try { unregisterReceiver(noisy); } catch (Exception ignored) {}
        release();
        abandonFocus();
        session.release();
        playing = false;
        sleepEnd = 0;
        inst = null;
        notifyAllListeners();
        super.onDestroy();
    }

    // ---- control API (main thread) ----
    static void start(Context c, List<Track> q, int i) {
        if (i < 0 || i >= q.size()) return;
        queue = new ArrayList<>(q); index = i;
        Intent it = new Intent(c, PlayerService.class);
        c.startForegroundService(it);
        if (inst != null) inst.history.clear();
        // service may not be created yet: post to run after onCreate
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            int tries = 0;
            @Override public void run() {
                if (inst != null) inst.loadCurrent(true);
                else if (tries++ < 50) new Handler(Looper.getMainLooper()).postDelayed(this, 40);
            }
        });
    }

    private void release() {
        saveProgress();
        if (silence != null) { silence.cancel(); silence = null; }
        if (eq != null) { try { eq.release(); } catch (Exception ignored) {} eq = null; }
        if (mp != null) { try { mp.release(); } catch (Exception ignored) {} mp = null; }
        prepared = false;
    }

    void loadCurrent(boolean autoplay) {
        Track t = current();
        if (t == null) return;
        release();
        art = null;
        if (loadedId != t.id) speed = 1f;
        loadedId = t.id;
        countedPlay = false; startedLogged = false; playedSec = 0;
        mp = new MediaPlayer();
        mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        try {
            mp.setDataSource(this, t.uri);
            mp.setOnPreparedListener(m -> {
                prepared = true; failStreak = 0;
                restorePosition(t);
                applyEq();
                startSilence();
                if (autoplay) play(); else { updateState(); notifyAllListeners(); }
            });
            mp.setOnCompletionListener(m -> onComplete());
            mp.setOnErrorListener((m, w, e) -> { prepared = false; handler.post(this::onTrackFailed); return true; });
            mp.prepareAsync();
        } catch (Exception e) {
            handler.post(this::onTrackFailed);
            return;
        }
        playing = false;
        loadArtAsync(t);
        updateMetadata();
        updateState();
        updateNotification();
        notifyAllListeners();
    }

    private java.util.concurrent.ExecutorService artPool;

    private void loadArtAsync(Track t) {
        if (artPool == null)
            artPool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread th = new Thread(r, "player-art");
                th.setDaemon(true);
                return th;
            });
        try {
            artPool.execute(() -> {
                Bitmap b = ArtLoader.load(this, t, 512);
                handler.post(() -> {
                    if (current() == t) { art = b; updateMetadata(); updateNotification(); }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    void play() {
        if (mp == null || !prepared) { if (mp == null && current() != null) loadCurrent(true); return; }
        if (!requestFocus()) return;
        cancelFade(); // the user is taking over: a running sleep fade must not keep pulling the volume down
        mp.start();
        applySpeed();
        playing = true;
        Track ct = current();
        if (ct != null && !startedLogged) { startedLogged = true; Stats.started(ct.id); }
        tick();
        updateState();
        updateNotification();
        notifyAllListeners();
    }

    void pause() {
        cancelFade();
        if (mp != null && prepared && playing) mp.pause();
        saveProgress();
        playing = false;
        resumeOnFocus = false;
        updateState();
        updateNotification();
        notifyAllListeners();
    }

    void next(boolean user) {
        if (queue.isEmpty()) return;
        history.add(index);
        if (history.size() > 100) history.remove(0);
        if (shuffle && queue.size() > 1) {
            int n; do { n = rnd.nextInt(queue.size()); } while (n == index);
            index = n;
        } else if (index + 1 < queue.size()) index++;
        else if (repeat == 1 || user) index = 0;
        else { loadCurrent(false); return; }
        loadCurrent(true);
    }

    private int failStreak = 0;

    /** A file could not be opened (deleted, moved or damaged): try the next one, but stop once every song in the queue has failed. */
    private void onTrackFailed() {
        if (++failStreak >= Math.max(1, queue.size())) {
            failStreak = 0;
            playing = false;
            updateState(); updateNotification(); notifyAllListeners();
            return;
        }
        next(false);
    }

    void prev() {
        if (mp != null && prepared && mp.getCurrentPosition() > 3000) { seekTo(0); return; }
        if (!history.isEmpty()) index = history.remove(history.size() - 1);
        else if (index > 0) index--;
        else index = queue.size() - 1;
        loadCurrent(true);
    }

    private void onComplete() {
        Stats.clearPos(loadedId);
        if (repeat == 2 && mp != null) { mp.seekTo(0); mp.start(); return; }
        if (!shuffle && repeat == 0 && index + 1 >= queue.size()) {
            index = 0; loadCurrent(false); return; // end of the list: go back to the first, paused
        }
        next(false);
    }

    void seekTo(int ms) {
        if (mp != null && prepared) { mp.seekTo(ms); updateState(); notifyAllListeners(); }
    }

    void seekBy(int deltaMs) {
        if (mp == null || !prepared) return;
        int d = duration();
        int p = Math.max(0, Math.min(Math.max(0, d - 300), mp.getCurrentPosition() + deltaMs));
        seekTo(p);
    }

    // ---- speed, position memory, silence, equalizer ----
    private void applySpeed() {
        if (mp == null || !prepared) return;
        try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed).setPitch(1f)); } catch (Exception ignored) {}
    }

    static void setSpeed(Context c, float s) {
        speed = s;
        if (inst != null) {
            if (playing) inst.applySpeed();
            inst.updateState();
        }
        notifyAllListeners();
    }

    private void restorePosition(Track t) {
        try {
            if (!Prefs.resume(this) || mp == null) return;
            long d = mp.getDuration();
            long p = Stats.pos(t.id);
            if (d >= Stats.LONG_MS && p > 5000 && p < d - 10000) mp.seekTo((int) Math.max(0, p - 2000));
        } catch (Exception ignored) {}
    }

    private void saveProgress() {
        try {
            if (mp == null || !prepared || loadedId == Long.MIN_VALUE || !Prefs.resume(this)) return;
            int d = mp.getDuration(), p = mp.getCurrentPosition();
            if (d < Stats.LONG_MS) return;
            if (p > d - 10000) Stats.clearPos(loadedId);
            else if (p > 5000) Stats.setPos(loadedId, p);
        } catch (Exception ignored) {}
    }

    private void startSilence() {
        if (silence != null) { silence.cancel(); silence = null; }
        Track t = current();
        if (t == null || !Prefs.skipSilence(this)) return;
        silence = new Silence();
        silence.start(this, t.uri);
    }

    /** Called when a setting that affects playback changed. */
    static void settingsChanged() {
        if (inst == null) return;
        inst.startSilence();
        inst.applyEq();
    }

    private void applyEq() {
        if (eq != null) { try { eq.release(); } catch (Exception ignored) {} eq = null; }
        if (mp == null || !Prefs.eqOn(this)) return;
        try {
            eq = new android.media.audiofx.Equalizer(0, mp.getAudioSessionId());
            short n = eq.getNumberOfBands();
            short[] r = eq.getBandLevelRange();
            int[] lv = Prefs.eqLevels(this, n);
            for (short i = 0; i < n; i++) eq.setBandLevel(i, (short) Math.max(r[0], Math.min(r[1], lv[i])));
            eq.setEnabled(true);
        } catch (Exception e) { eq = null; }
    }

    /** Re-reads the title, artist and cover of the playing song for the notification and lock screen. */
    static void refreshMeta() {
        if (inst == null) return;
        Track t = current();
        if (t != null) inst.loadArtAsync(t);
        inst.updateMetadata();
        inst.updateNotification();
    }

    int position() { return mp != null && prepared ? mp.getCurrentPosition() : 0; }
    int duration() {
        Track t = current();
        return mp != null && prepared ? mp.getDuration() : (t == null ? 0 : (int) t.duration);
    }

    void stopAll() {
        pause();
        stopForeground(true);
        foreground = false;
        getSystemService(NotificationManager.class).cancel(1);
        stopSelf();
    }

    private void tick() {
        handler.removeCallbacks(ticker);
        if (playing) handler.postDelayed(ticker, silence != null ? 250 : 1000);
    }
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!playing) return;
            int step = silence != null ? 250 : 1000;
            tickN++;
            if (silence != null && mp != null && prepared) {
                long now = android.os.SystemClock.uptimeMillis();
                long pos = mp.getCurrentPosition();
                long to = silence.target(pos);
                if (to > 0 && to - pos > 300 && now - lastSkipAt > 600) { lastSkipAt = now; mp.seekTo((int) to); }
            }
            if (tickN * step >= 1000) {
                tickN = 0;
                updateState();
                playedSec++;
                Track ct = current();
                if (ct != null && !countedPlay && playedSec >= Math.min(30, Math.max(5, duration() / 2000))) { countedPlay = true; Stats.played(ct.id); }
                if (playedSec % 5 == 0) saveProgress();
            }
            tick();
        }
    };

    // ---- audio focus ----
    private boolean requestFocus() {
        if (focusReq == null) {
            focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(c -> handler.post(() -> onFocus(c))).build();
        }
        return am.requestAudioFocus(focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }
    private void abandonFocus() { if (focusReq != null) am.abandonAudioFocusRequest(focusReq); }
    private void onFocus(int c) {
        if (c == AudioManager.AUDIOFOCUS_LOSS) { abandonFocus(); pause(); }
        else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { if (playing) { resumeOnFocus = true; saveProgress(); if (mp != null) mp.pause(); playing = false; updateState(); updateNotification(); notifyAllListeners(); } }
        else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { if (mp != null) mp.setVolume(0.25f, 0.25f); }
        else if (c == AudioManager.AUDIOFOCUS_GAIN) {
            if (mp != null) mp.setVolume(1f, 1f);
            if (resumeOnFocus) { resumeOnFocus = false; play(); }
        }
    }

    // ---- session + notification ----
    private void updateMetadata() {
        Track t = current();
        if (t == null) return;
        MediaMetadata.Builder b = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, t.duration);
        if (art != null) b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(b.build());
    }

    private void updateState() {
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), playing ? speed : 0f).build());
    }

    private PendingIntent act(String a, int rc) {
        Intent i = new Intent(this, PlayerService.class).setAction(a);
        return PendingIntent.getService(this, rc, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void updateNotification() {
        Track t = current();
        if (t == null) { // nothing to play: a foreground service with no notification would be killed by the system
            stopForeground(true);
            foreground = false;
            stopSelf();
            return;
        }
        Intent open = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("open_player", true);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(t.title).setContentText(t.artist)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true).setShowWhen(false)
                .setColor(0xFFFC4058)
                .setDeleteIntent(act(A_STOP, 4))
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithBitmap(Ui.iconBitmap(Ui.PREV, 96, 0xFF000000)), Loc.s(R.string.previous), act(A_PREV, 1)).build())
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithBitmap(Ui.iconBitmap(playing ? Ui.PAUSE : Ui.PLAY, 96, 0xFF000000)), playing ? Loc.s(R.string.pause) : Loc.s(R.string.play), act(A_TOGGLE, 2)).build())
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithBitmap(Ui.iconBitmap(Ui.NEXT, 96, 0xFF000000)), Loc.s(R.string.next), act(A_NEXT, 3)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        if (art != null) b.setLargeIcon(art);
        Notification n = b.build();
        if (playing || !foreground) {
            startForeground(1, n);
            foreground = true;
            if (!playing) { stopForeground(STOP_FOREGROUND_DETACH); foreground = false; getSystemService(NotificationManager.class).notify(1, n); }
        } else {
            getSystemService(NotificationManager.class).notify(1, n);
        }
    }
}
