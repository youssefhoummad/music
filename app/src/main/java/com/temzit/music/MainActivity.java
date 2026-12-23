package com.temzit.music;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.WindowInsetsController;

import java.util.ArrayList;
import java.util.Collections;

public class MainActivity extends Activity implements MusicScreen.Host {
    private MusicScreen screen;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean askedOnce = false;
    private int loadGen = 0;
    private boolean scanning = false, scanPending = false;
    private final java.util.concurrent.ExecutorService scanner = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "library-scan");
        t.setDaemon(true);
        return t;
    });

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Loc.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Loc.set(this);
        // Phones stay portrait; tablets (smallest width 600dp+) may rotate.
        if (getResources().getConfiguration().smallestScreenWidthDp < 600)
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarContrastEnforced(false);
        screen = new MusicScreen(this);
        screen.setHost(this);
        setContentView(screen);
        screen.syncBars();
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            int m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(Ui.dark ? 0 : m, m);
        }
        if (!hasAudioPermission()) { askedOnce = true; askPermission(); }
        handleIntent(getIntent());
        if (b != null) {
            final boolean ps = b.getBoolean("p"), ss = b.getBoolean("s");
            h.post(() -> { if (ps) screen.showPlayerNow(); if (ss) screen.showSettingsNow(); });
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        if (i.getBooleanExtra("open_player", false)) {
            i.removeExtra("open_player");
            h.post(() -> screen.openPlayer(true));
        }
        if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            Uri u = i.getData();
            i.setAction(null);
            String name = Loc.s(R.string.audio_file);
            try (Cursor q = getContentResolver().query(u, null, null, null, null)) {
                if (q != null && q.moveToFirst()) {
                    int ix = q.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (ix >= 0 && q.getString(ix) != null) name = q.getString(ix).replaceFirst("\\.[^.]+$", "");
                }
            } catch (Exception ignored) {}
            Track t = new Track(Math.abs(u.hashCode()), name, Loc.s(R.string.external_file), "", 0, u, 0);
            PlayerService.start(this, new ArrayList<>(Collections.singletonList(t)), 0);
        }
    }

    private boolean hasAudioPermission() {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void askPermission() {
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
        else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
    }

    @Override public void openSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        super.onRequestPermissionsResult(rc, p, r);
        loadLibrary();
    }

    @Override protected void onResume() {
        super.onResume();
        loadLibrary();
    }

    private void loadLibrary() {
        if (!hasAudioPermission()) {
            String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
            screen.showPermissionNeeded(!askedOnce || shouldShowRequestPermissionRationale(p));
            return;
        }
        // One scan at a time: a resume while a scan is still running just asks for one more pass afterwards.
        if (scanning) { scanPending = true; return; }
        scanning = true;
        final int gen = ++loadGen;
        scanner.execute(() -> {
            final ArrayList<Track> t = Library.load(this);
            h.post(() -> {
                scanning = false;
                if (gen == loadGen && !isDestroyed()) screen.setTracks(t);
                if (scanPending) { scanPending = false; loadLibrary(); }
            });
        });
    }

    @Override protected void onDestroy() {
        scanner.shutdownNow();
        super.onDestroy();
    }

    private Runnable writeOk;
    private java.util.function.Consumer<Uri> imgCb;

    @Override public void requestWrite(Uri u, Runnable ok, Runnable denied) {
        try {
            android.app.PendingIntent pi = android.provider.MediaStore.createWriteRequest(getContentResolver(), Collections.singletonList(u));
            writeOk = ok; writeNo = denied;
            startIntentSenderForResult(pi.getIntentSender(), 21, null, 0, 0, 0);
        } catch (Exception e) { if (denied != null) denied.run(); }
    }
    private Runnable writeNo, delOk, delNo;

    @Override public void requestDelete(Uri u, Runnable ok, Runnable denied) {
        try {
            android.app.PendingIntent pi = android.provider.MediaStore.createDeleteRequest(getContentResolver(), Collections.singletonList(u));
            delOk = ok; delNo = denied;
            startIntentSenderForResult(pi.getIntentSender(), 25, null, 0, 0, 0);
        } catch (Exception e) { if (denied != null) denied.run(); }
    }

    @Override public void pickImage(java.util.function.Consumer<Uri> cb) {
        imgCb = cb;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try { startActivityForResult(i, 22); } catch (Exception e) { imgCb = null; }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == 21) {
            Runnable r = res == RESULT_OK ? writeOk : writeNo;
            writeOk = null; writeNo = null;
            if (r != null) r.run();
        } else if (rc == 25) {
            Runnable r = res == RESULT_OK ? delOk : delNo;
            delOk = null; delNo = null;
            if (r != null) r.run();
        } else if (rc == 23 || rc == 24) {
            java.util.function.Consumer<Uri> cb = docCb;
            docCb = null;
            if (res == RESULT_OK && data != null && data.getData() != null && cb != null) cb.accept(data.getData());
        } else if (rc == 22) {
            java.util.function.Consumer<Uri> cb = imgCb;
            imgCb = null;
            if (res == RESULT_OK && data != null && data.getData() != null && cb != null) cb.accept(data.getData());
        }
    }

    private java.util.function.Consumer<Uri> docCb;
    private byte[] pendingExport;

    @Override public void exportFile(String name, byte[] data, Runnable done) {
        pendingExport = data;
        docCb = u -> {
            try (java.io.OutputStream o = getContentResolver().openOutputStream(u, "wt")) { o.write(pendingExport); } catch (Exception e) { pendingExport = null; return; }
            pendingExport = null;
            if (done != null) done.run();
        };
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, name);
        try { startActivityForResult(i, 23); } catch (Exception e) { docCb = null; }
    }

    @Override public void importFile(java.util.function.Consumer<byte[]> cb) {
        docCb = u -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int k; long tot = 0;
                while ((k = in.read(b)) > 0) { bo.write(b, 0, k); tot += k; if (tot > 8 * 1024 * 1024) { cb.accept(null); return; } }
                cb.accept(bo.toByteArray());
            } catch (Exception e) { cb.accept(null); }
        };
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, 24); } catch (Exception e) { docCb = null; }
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Tablets rotate: rebuild the UI so phone/tablet and portrait/landscape layouts re-resolve.
        if (!isFinishing()) recreate();
    }

    @Override public void recreateUi() { recreate(); }

    @Override public void reload() { loadLibrary(); }

    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putBoolean("p", screen.playerOpen());
        o.putBoolean("s", screen.settingsOpen());
    }

    @Override public void onBackPressed() {
        if (screen.settingsOpen()) screen.openSettings(false);
        else if (screen.playerOpen()) screen.openPlayer(false);
        else if (screen.consumeBack()) { }
        else if (screen.searchOpen()) { closeSearch(); }
        else super.onBackPressed();
    }

    private void closeSearch() { screen.closeSearch(); }
}
