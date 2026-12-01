package com.temzit.music;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class MusicScreen extends FrameLayout implements PlayerService.Listener {
    interface Host { void askPermission(); void openSettings(); void recreateUi(); void reload();
        void requestWrite(android.net.Uri u, Runnable ok, Runnable denied); void requestDelete(android.net.Uri u, Runnable ok, Runnable denied); void pickImage(java.util.function.Consumer<android.net.Uri> cb);
        void exportFile(String name, byte[] data, Runnable done); void importFile(java.util.function.Consumer<byte[]> cb); }

    Host host;
    private final Context ctx;
    private List<Track> raw = new ArrayList<>();
    private List<Track> all = new ArrayList<>();
    private List<Track> shown = new ArrayList<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final LruCache<Long, Bitmap> thumbs = new LruCache<>(120);
    private final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);

    private int insetTop, insetBottom;
    // main page
    private LinearLayout mainPage, header, searchRow, emptyBox;
    private TextView titleTv, countTv, emptyTv, emptyBtn;
    private EditText searchEt;
    private IconView searchBtn, sortBtn, setBtn, timerBtn;
    private TextView timerTv;
    private LinearLayout settingsPage;
    private boolean settingsOpen = false;
    private android.app.Dialog dlg;
    private int mode = 0; // 0 all, 1 favorites, 2 playlists, 3 playlist detail
    private Store.Playlist curPl;
    private LinearLayout chipsRow, actionsRow, selBar, plBox;
    private TextView[] chips = new TextView[8];
    private LinearLayout albumBox;
    private ListView albumList;
    private BaseAdapter albumAdapter;
    private final ArrayList<Album> albums = new ArrayList<>();
    private final ArrayList<Album> artists = new ArrayList<>();
    private Album curAlbum;
    private IconView backBtn, moreBtn, selHeart;
    private TextView selCount;
    private IconView selRemove;
    private ListView plList;
    private BaseAdapter plAdapter;
    private boolean selectMode = false;
    private final java.util.LinkedHashSet<Long> selected = new java.util.LinkedHashSet<>();
    private float lastX, lastY;
    private IconView bHeart;
    private TextView[] fadeChips, minChips;
    private FrameLayout bodyFrame;
    private HorizontalScrollView chipsScroll;
    private ListView list;
    private SongAdapter adapter;
    // mini
    private LinearLayout mini;
    private ArtView miniArt;
    private TextView miniTitle, miniArtist;
    private IconView miniPlay, miniNext, miniPrev;
    // player page
    private LinearLayout player;
    private ArtView bigArt;
    private TextView pTitle, pArtist, tCur, tTot, pHead;
    private SeekView seek;
    private IconView bPlay, bNext, bPrev, bShuffle, bRepeat;
    private boolean playerOpen = false;
    private boolean twoPane = false;
    private FrameLayout introPage;
    private HorizontalScrollView introSv;
    private LinearLayout introDots;
    private TextView introSkip, introGo;
    private int introIdx = 0, introStartPage = 0, introW = 0;
    private final Handler introSnap = new Handler(Looper.getMainLooper());
    private long lastTrackId = Long.MIN_VALUE;
    private long bigArtFor = Long.MIN_VALUE;

    MusicScreen(Context c) {
        super(c);
        ctx = c;
        Ui.init(c);
        Store.load(c);
        setBackgroundColor(Ui.bg);
        buildMain();
        buildMini();
        buildPlayer();
        buildSettings();
        buildIntro();
        { int hm = Prefs.home(c); setMode(hm == 1 ? 7 : hm == 2 ? 5 : hm == 3 ? 2 : 0, null); }
        if (!Prefs.introDone(c)) showIntroNow();
        setOnApplyWindowInsetsListener((v, ins) -> {
            insetTop = ins.getInsets(WindowInsets.Type.systemBars()).top;
            insetBottom = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()).bottom;
            applyInsets();
            return WindowInsets.CONSUMED;
        });
    }

    void setInsets(int top, int bottom) { insetTop = top; insetBottom = bottom; applyInsets(); }

    void setHost(Host hh) { host = hh; }

    private boolean tablet() { return ctx.getResources().getConfiguration().smallestScreenWidthDp >= 600; }

    /** Content column width: full screen on phones, a centered 560dp column on tablets. */
    private int contentWidth() {
        if (!tablet()) return -1;
        return Math.min(ctx.getResources().getDisplayMetrics().widthPixels, Ui.dp(560));
    }

    private String versionName() {
        try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    // ---------- helpers ----------
    private TextView tv(float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static GradientDrawable round(int color, float dp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(dp));
        return g;
    }

    private static void clipRound(View v, float dp) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Ui.dp(dp)); }
        });
        v.setClipToOutline(true);
    }

    private void applyInsets() {
        header.setPaddingRelative(Ui.dp(12), insetTop + Ui.dp(16), Ui.dp(20), Ui.dp(8));
        searchRow.setPadding(Ui.dp(16), insetTop + Ui.dp(10), Ui.dp(16), Ui.dp(8));
        list.setPadding(0, 0, 0, Ui.dp(100) + insetBottom);
        ((LayoutParams) mini.getLayoutParams()).bottomMargin = Ui.dp(14) + insetBottom;
        int side = tablet() && !twoPane ? Math.max(Ui.dp(24), (ctx.getResources().getDisplayMetrics().widthPixels - Ui.dp(560)) / 2) : Ui.dp(24);
        player.setPadding(side, insetTop + Ui.dp(8), side, Ui.dp(24) + insetBottom);
        if (introPage != null) introPage.setPadding(0, insetTop, 0, insetBottom);
        if (settingsPage != null) settingsPage.setPadding(Ui.dp(20), insetTop + Ui.dp(8), Ui.dp(20), Ui.dp(16) + insetBottom);
        mini.requestLayout();
    }

    // ---------- main page ----------
    private void buildMain() {
        mainPage = new LinearLayout(ctx);
        mainPage.setOrientation(LinearLayout.VERTICAL);
        android.animation.LayoutTransition lt = new android.animation.LayoutTransition();
        lt.setDuration(180);
        lt.enableTransitionType(android.animation.LayoutTransition.CHANGING);
        mainPage.setLayoutTransition(lt);

        header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        titleTv = tv(30, Ui.text, true);
        titleTv.setText(Loc.s(R.string.header_title));
        countTv = tv(13.5f, Ui.text2, false);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = Ui.dp(6);
        col.addView(titleTv);
        col.addView(countTv, cp);
        backBtn = new IconView(ctx, Ui.BACK, Ui.text);
        backBtn.pad = 0.24f;
        backBtn.setContentDescription(Loc.s(R.string.back));
        backBtn.setVisibility(GONE);
        backBtn.setOnClickListener(v -> setMode(mode == 6 ? 5 : mode == 8 ? 7 : 2, null));
        header.addView(backBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        header.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        moreBtn = new IconView(ctx, Ui.MORE, Ui.text);
        moreBtn.pad = 0.26f;
        moreBtn.setVisibility(GONE);
        moreBtn.setContentDescription(Loc.s(R.string.more));
        moreBtn.setOnClickListener(v -> { if (mode == 4) showQueueMenu(v); else showPlaylistMenu(v, curPl); });
        header.addView(moreBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        searchBtn = new IconView(ctx, Ui.SEARCH, Ui.text);
        searchBtn.pad = 0.26f;
        searchBtn.setContentDescription(Loc.s(R.string.search));
        searchBtn.setOnClickListener(v -> openSearch(true));
        header.addView(searchBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        sortBtn = new IconView(ctx, Ui.SORT, Ui.text);
        sortBtn.pad = 0.26f;
        sortBtn.setContentDescription(Loc.s(R.string.sort));
        sortBtn.setOnClickListener(v -> showSortDialog());
        header.addView(sortBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        setBtn = new IconView(ctx, Ui.SETTINGS, Ui.text);
        setBtn.pad = 0.26f;
        setBtn.setContentDescription(Loc.s(R.string.settings));
        setBtn.setOnClickListener(v -> openSettings(true));
        header.addView(setBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        mainPage.addView(header, new LinearLayout.LayoutParams(-1, -2));

        searchRow = new LinearLayout(ctx);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setVisibility(GONE);
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(round(Ui.card, 24));
        box.setPaddingRelative(Ui.dp(4), 0, Ui.dp(16), 0);
        searchEt = new EditText(ctx);
        searchEt.setHint(Loc.s(R.string.search_hint));
        searchEt.setHintTextColor(Ui.text2);
        searchEt.setTextColor(Ui.text);
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        searchEt.setSingleLine(true);
        searchEt.setBackground(null);
        searchEt.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        searchEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchEt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { applyFilter(); }
        });
        box.addView(searchEt, new LinearLayout.LayoutParams(0, Ui.dp(48), 1f));
        IconView close = new IconView(ctx, Ui.CLOSE, Ui.text2);
        close.setContentDescription(Loc.s(R.string.close_search));
        close.setOnClickListener(v -> openSearch(false));
        box.addView(close, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        searchRow.addView(box, new LinearLayout.LayoutParams(-1, Ui.dp(48)));
        mainPage.addView(searchRow, new LinearLayout.LayoutParams(-1, -2));

        chipsRow = new LinearLayout(ctx);
        chipsRow.setPadding(Ui.dp(20), Ui.dp(4), Ui.dp(20), Ui.dp(8));
        String[] cn = {Loc.s(R.string.tab_all), Loc.s(R.string.tab_favorites), Loc.s(R.string.tab_playlists), Loc.s(R.string.tab_albums), Loc.s(R.string.tab_artists), Loc.s(R.string.tab_queue), Loc.s(R.string.tab_recent), Loc.s(R.string.tab_most_played)};
        final int[] cm = {0, 1, 2, 5, 7, 4, 9, 10};
        for (int i = 0; i < 8; i++) {
            final int k = i;
            TextView c = tv(14, Ui.text, false);
            c.setText(cn[i]);
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
            c.setOnClickListener(v -> setMode(cm[k], null));
            LinearLayout.LayoutParams ccp = new LinearLayout.LayoutParams(-2, Ui.dp(38));
            if (i > 0) ccp.setMarginStart(Ui.dp(8));
            chipsRow.addView(c, ccp);
            chips[i] = c;
        }
        chipsScroll = new HorizontalScrollView(ctx);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        chipsScroll.addView(chipsRow, new FrameLayout.LayoutParams(-2, -2));
        mainPage.addView(chipsScroll, new LinearLayout.LayoutParams(-1, -2));

        actionsRow = new LinearLayout(ctx);
        actionsRow.setPadding(Ui.dp(20), Ui.dp(4), Ui.dp(20), Ui.dp(8));
        actionsRow.setVisibility(GONE);
        TextView playAll = button(Loc.s(R.string.play), true);
        playAll.setOnClickListener(v -> playCurrent(false));
        TextView shuf = button(Loc.s(R.string.shuffle_play), false);
        shuf.setOnClickListener(v -> playCurrent(true));
        actionsRow.addView(playAll, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
        LinearLayout.LayoutParams shp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
        shp.setMarginStart(Ui.dp(10));
        actionsRow.addView(shuf, shp);
        mainPage.addView(actionsRow, new LinearLayout.LayoutParams(-1, -2));

        selBar = new LinearLayout(ctx);
        selBar.setGravity(Gravity.CENTER_VERTICAL);
        selBar.setVisibility(GONE);
        IconView selClose = new IconView(ctx, Ui.CLOSE, Ui.text);
        selClose.setContentDescription(Loc.s(R.string.cancel_selection));
        selClose.setOnClickListener(v -> exitSelect());
        selBar.addView(selClose, new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        selCount = tv(16, Ui.text, true);
        selBar.addView(selCount, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView selAll = tv(14, Ui.ACCENT, true);
        selAll.setText(Loc.s(R.string.tab_all));
        selAll.setGravity(Gravity.CENTER);
        selAll.setOnClickListener(v -> { for (Track t : shown) selected.add(t.id); updateSel(); adapter.notifyDataSetChanged(); });
        selBar.addView(selAll, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(48)));
        selHeart = new IconView(ctx, Ui.HEART, Ui.text);
        selHeart.setContentDescription(Loc.s(R.string.tab_favorites));
        selHeart.setOnClickListener(v -> favSelected());
        selBar.addView(selHeart, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(48)));
        IconView selAdd = new IconView(ctx, Ui.PLAYLIST_ADD, Ui.text);
        selAdd.setContentDescription(Loc.s(R.string.add_to_playlist_short));
        selAdd.setOnClickListener(v -> showAddToPlaylist(new ArrayList<>(selected), true));
        selBar.addView(selAdd, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(48)));
        IconView selQ = new IconView(ctx, Ui.QUEUE, Ui.text);
        selQ.setContentDescription(Loc.s(R.string.add_to_queue));
        selQ.setOnClickListener(v -> { addToQueue(tracksOf(new ArrayList<>(selected))); exitSelect(); });
        selBar.addView(selQ, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(48)));
        selRemove = new IconView(ctx, Ui.TRASH, Ui.text);
        selRemove.setContentDescription(Loc.s(R.string.remove_from_list));
        selRemove.setOnClickListener(v -> {
            if (mode == 4) {
                if (!PlayerService.removeFromQueue(tracksOf(new ArrayList<>(selected)))) toast(Loc.s(R.string.cant_remove_current));
            } else if (curPl != null) { Store.removeFrom(curPl, new ArrayList<>(selected)); }
            exitSelect(); applyFilter();
        });
        selBar.addView(selRemove, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(48)));
        mainPage.addView(selBar, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout body = new FrameLayout(ctx);
        bodyFrame = body;
        list = new ListView(ctx);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(OVER_SCROLL_NEVER);
        list.setSelector(new ColorDrawable(0x00000000));
        adapter = new SongAdapter();
        list.setAdapter(adapter);
        list.setOnTouchListener((v, e) -> { lastX = e.getRawX(); lastY = e.getRawY(); return false; });
        list.setOnItemClickListener((p, v, pos, id) -> {
            hideKeyboard();
            if (selectMode) { toggleSel(pos); return; }
            if (mode == 4) { Track c4 = PlayerService.current(); if (c4 != null && shown.get(pos).id == c4.id) { openPlayer(true); return; } PlayerService.playAt(ctx, PlayerService.queue.indexOf(shown.get(pos))); return; }
            Track cur0 = PlayerService.current();
            if (cur0 != null && shown.get(pos).id == cur0.id) { openPlayer(true); return; }
            PlayerService.start(ctx, new ArrayList<>(shown), pos);
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (selectMode) { toggleSel(pos); return true; }
            showTrackMenu(shown.get(pos));
            return true;
        });
        body.addView(list, new LayoutParams(-1, -1));

        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(Ui.dp(40), 0, Ui.dp(40), Ui.dp(80));
        ArtView ico = new ArtView(ctx);
        ico.radiusDp = 28;
        emptyBox.addView(ico, new LinearLayout.LayoutParams(Ui.dp(96), Ui.dp(96)));
        emptyTv = tv(16, Ui.text2, false);
        emptyTv.setSingleLine(false);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-2, -2);
        ep.topMargin = Ui.dp(20);
        emptyBox.addView(emptyTv, ep);
        emptyBtn = tv(15, 0xFFFFFFFF, true);
        emptyBtn.setGravity(Gravity.CENTER);
        emptyBtn.setBackground(round(Ui.ACCENT, 26));
        emptyBtn.setPadding(Ui.dp(28), 0, Ui.dp(28), 0);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, Ui.dp(52));
        bp.topMargin = Ui.dp(20);
        emptyBox.addView(emptyBtn, bp);
        emptyBox.setVisibility(GONE);
        body.addView(emptyBox, new LayoutParams(-1, -1));
        plBox = new LinearLayout(ctx);
        plBox.setOrientation(LinearLayout.VERTICAL);
        plBox.setVisibility(GONE);
        LinearLayout newRow = new LinearLayout(ctx);
        newRow.setGravity(Gravity.CENTER_VERTICAL);
        newRow.setBackground(round(Ui.dark ? 0x26FC4058 : 0x1AFC4058, 18));
        newRow.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        IconView plus = new IconView(ctx, Ui.PLUS, Ui.ACCENT);
        plus.setClickable(false);
        newRow.addView(plus, new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32)));
        TextView nt = tv(16, Ui.ACCENT, true);
        nt.setText(Loc.s(R.string.new_playlist));
        LinearLayout.LayoutParams ntp = new LinearLayout.LayoutParams(0, -2, 1f);
        ntp.setMarginStart(Ui.dp(10));
        newRow.addView(nt, ntp);
        newRow.setOnClickListener(v -> askName(Loc.s(R.string.new_playlist), "", Loc.s(R.string.create), name -> { Store.create(name); plAdapter.notifyDataSetChanged(); updateCount(); }));
        LinearLayout.LayoutParams nrp = new LinearLayout.LayoutParams(-1, Ui.dp(56));
        nrp.setMargins(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(6));
        plBox.addView(newRow, nrp);
        plList = new ListView(ctx);
        plList.setDivider(null);
        plList.setClipToPadding(false);
        plList.setVerticalScrollBarEnabled(false);
        plList.setOverScrollMode(OVER_SCROLL_NEVER);
        plList.setSelector(new ColorDrawable(0));
        plAdapter = new PlAdapter();
        plList.setAdapter(plAdapter);
        plList.setOnTouchListener((v, e) -> { lastX = e.getRawX(); lastY = e.getRawY(); return false; });
        plList.setOnItemClickListener((p, v, pos, id) -> setMode(3, Store.lists.get(pos)));
        plList.setOnItemLongClickListener((p, v, pos, id) -> { showPlaylistMenu(v, Store.lists.get(pos)); return true; });
        plBox.addView(plList, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView plEmpty = tv(15, Ui.text2, false);
        plEmpty.setSingleLine(false);
        plEmpty.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        plEmpty.setGravity(Gravity.CENTER);
        plEmpty.setText(Loc.s(R.string.empty_playlists));
        plEmpty.setPadding(Ui.dp(40), Ui.dp(30), Ui.dp(40), 0);
        plList.setEmptyView(plEmpty);
        plBox.addView(plEmpty, new LinearLayout.LayoutParams(-1, -2));
        body.addView(plBox, new LayoutParams(-1, -1));
        albumBox = new LinearLayout(ctx);
        albumBox.setOrientation(LinearLayout.VERTICAL);
        albumBox.setVisibility(GONE);
        albumList = new ListView(ctx);
        albumList.setDivider(null);
        albumList.setClipToPadding(false);
        albumList.setVerticalScrollBarEnabled(false);
        albumList.setOverScrollMode(OVER_SCROLL_NEVER);
        albumList.setSelector(new ColorDrawable(0));
        albumAdapter = new AlbumAdapter();
        albumList.setAdapter(albumAdapter);
        albumList.setOnItemClickListener((p, v, pos, id) -> setMode(mode == 7 ? 8 : 6, null, (mode == 7 ? artists : albums).get(pos)));
        albumBox.addView(albumList, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView alEmpty = tv(15, Ui.text2, false);
        alEmpty.setSingleLine(false);
        alEmpty.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        alEmpty.setGravity(Gravity.CENTER);
        alEmpty.setText(Loc.s(R.string.empty_albums));
        alEmpty.setPadding(Ui.dp(40), Ui.dp(30), Ui.dp(40), 0);
        albumList.setEmptyView(alEmpty);
        albumBox.addView(alEmpty, new LinearLayout.LayoutParams(-1, -2));
        body.addView(albumBox, new LayoutParams(-1, -1));
        mainPage.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        addView(mainPage, new LayoutParams(contentWidth(), -1, Gravity.CENTER_HORIZONTAL));
    }

    private void openSearch(boolean open) {
        searchRow.setVisibility(open ? VISIBLE : GONE);
        layoutBars();
        if (open) {
            searchEt.requestFocus();
            ((InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(searchEt, 0);
        } else {
            searchEt.setText("");
            hideKeyboard();
        }
    }

    private void layoutBars() {
        boolean sr = searchRow.getVisibility() == VISIBLE;
        header.setVisibility(selectMode || sr ? GONE : VISIBLE);
        selBar.setVisibility(selectMode ? VISIBLE : GONE);
        chipsScroll.setVisibility(selectMode || sr || mode == 3 || mode == 6 || mode == 8 ? GONE : VISIBLE);
        actionsRow.setVisibility(!selectMode && !sr && (mode == 3 || mode == 6 || mode == 8) ? VISIBLE : GONE);
        selBar.setPaddingRelative(Ui.dp(8), insetTop + Ui.dp(10), Ui.dp(12), Ui.dp(8));
        selRemove.setVisibility(mode == 3 || mode == 4 ? VISIBLE : GONE);
    }

    void openAlbumForPreview(int i) { setMode(6, null, albums.get(i)); }
    void openArtistForPreview(int i) { setMode(8, null, artists.get(i)); }

    void closeSearch() { openSearch(false); }

    boolean searchOpen() { return searchRow.getVisibility() == VISIBLE; }

    private void hideKeyboard() {
        ((InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
        searchEt.clearFocus();
    }

    private List<Track> base() {
        if (mode == 1) {
            ArrayList<Track> r = new ArrayList<>();
            for (Track t : all) if (Store.isFav(t.id)) r.add(t);
            return r;
        }
        if (mode == 4) return new ArrayList<>(PlayerService.queue);
        if (mode == 9 || mode == 10) {
            Stats.load(ctx);
            java.util.HashMap<Long, Track> byId = new java.util.HashMap<>();
            for (Track t : all) byId.put(t.id, t);
            ArrayList<Track> r = new ArrayList<>();
            for (long id : (mode == 9 ? Stats.recent() : Stats.mostPlayed())) { Track t = byId.get(id); if (t != null && r.size() < 100) r.add(t); }
            return r;
        }
        if ((mode == 6 || mode == 8) && curAlbum != null) {
            ArrayList<Track> r = new ArrayList<>();
            for (Track t : all) if ((mode == 8 ? artistKey(t) : albumKey(t)).equals(curAlbum.key)) r.add(t);
            return r;
        }
        if (mode == 3 && curPl != null) {
            java.util.HashMap<Long, Track> m = new java.util.HashMap<>();
            for (Track t : raw) m.put(t.id, t);
            ArrayList<Track> r = new ArrayList<>();
            for (long id : curPl.ids) { Track t = m.get(id); if (t != null) r.add(t); }
            return r;
        }
        return all;
    }

    private void applyFilter() {
        List<Track> b = base();
        String q = searchEt.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) shown = b;
        else {
            ArrayList<Track> r = new ArrayList<>();
            for (Track t : b) if (t.search.contains(q)) r.add(t);
            shown = r;
        }
        adapter.notifyDataSetChanged();
        updateCount();
        if (mode == 2 || mode == 5 || mode == 7 || all.isEmpty()) { if (mode == 2 || mode == 5 || mode == 7) emptyBox.setVisibility(GONE); return; }
        if (shown.isEmpty()) {
            String msg = !q.isEmpty() ? Loc.s(R.string.empty_search)
                    : mode == 1 ? Loc.s(R.string.empty_favorites)
                    : mode == 9 ? Loc.s(R.string.empty_recent)
                    : mode == 10 ? Loc.s(R.string.empty_most_played)
                    : mode == 4 ? Loc.s(R.string.empty_queue)
                    : Loc.s(R.string.empty_playlist);
            showEmpty(msg, null, null);
        } else emptyBox.setVisibility(GONE);
    }

    private void updateCount() {
        if (mode == 0) countTv.setText(countText(all.size()));
        else if (mode == 1) countTv.setText(countText(base().size()));
        else if (mode == 7) countTv.setText(Loc.plural(R.plurals.n_artists, R.string.artists_zero, artists.size()));
        else if (mode == 5) countTv.setText(Loc.plural(R.plurals.n_albums, R.string.albums_zero, albums.size()));
        else if (mode == 2) countTv.setText(Loc.plural(R.plurals.n_playlists, R.string.playlists_zero, Store.lists.size()));
        else countTv.setText(countText(base().size()));
        if (selectMode) selCount.setText(Loc.f(R.string.selected_count, selected.size()));
    }

    void setMode(int m, Store.Playlist pl) { setMode(m, pl, null); }

    void setMode(int m, Store.Playlist pl, Album al) {
        if (selectMode) exitSelect();
        if (m >= 5 && m <= 8) buildAlbums();
        if ((m == 6 || m == 8) && al != null) curAlbum = al;
        if (searchRow.getVisibility() == VISIBLE) openSearch(false);
        mode = m; curPl = pl;
        boolean detail = m == 3 || m == 6 || m == 8, idx = m == 2 || m == 5 || m == 7;
        for (int i = 0; i < 8; i++) {
            boolean on = i == (m == 9 ? 6 : m == 10 ? 7 : m == 3 ? 2 : m == 4 ? 5 : m == 5 || m == 6 ? 3 : m == 7 || m == 8 ? 4 : m);
            chips[i].setTextColor(on ? 0xFFFFFFFF : Ui.text);
            chips[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chips[i].setBackground(round(on ? Ui.ACCENT : Ui.card, 19));
        }
        backBtn.setVisibility(detail ? VISIBLE : GONE);
        moreBtn.setVisibility(m == 3 ? VISIBLE : GONE);
        moreBtn.set(m == 4 ? Ui.CLEAR_LIST : Ui.PENCIL, Ui.text);
        moreBtn.setContentDescription(m == 4 ? Loc.s(R.string.clear_upcoming) : Loc.s(R.string.edit_list));
        searchBtn.setVisibility(idx ? GONE : VISIBLE);
        sortBtn.setVisibility(detail || idx || m == 4 || m >= 9 ? GONE : VISIBLE);
        if (m == 4) { moreBtn.setVisibility(VISIBLE); }
        setBtn.setVisibility(detail ? GONE : VISIBLE);
        list.setVisibility(idx ? GONE : VISIBLE);
        plBox.setVisibility(m == 2 ? VISIBLE : GONE);
        albumBox.setVisibility(m == 5 || m == 7 ? VISIBLE : GONE);
        titleTv.setText(m == 3 && pl != null ? pl.name : (m == 6 || m == 8) && curAlbum != null ? curAlbum.name : Loc.s(R.string.header_title));
        plAdapter.notifyDataSetChanged();
        albumAdapter.notifyDataSetChanged();
        layoutBars();
        applyFilter();
        bodyFrame.setAlpha(0f);
        bodyFrame.animate().alpha(1f).setDuration(180).start();
    }

    /** Back press: true if handled. */
    boolean consumeBack() {
        if (selectMode) { exitSelect(); return true; }
        if (mode == 3) { setMode(2, null); return true; }
        if (mode == 6) { setMode(5, null); return true; }
        if (mode == 8) { setMode(7, null); return true; }
        if (mode != 0) { setMode(0, null); return true; }
        return false;
    }

    private void playCurrent(boolean shuffle) {
        List<Track> b = new ArrayList<>(base());
        if (b.isEmpty()) return;
        PlayerService.shuffle = shuffle;
        PlayerService.start(ctx, b, shuffle ? new java.util.Random().nextInt(b.size()) : 0);
        PlayerService.notifyAllListeners();
    }

    // ---------- selection ----------
    private void enterSelect(Track t) {
        if (searchRow.getVisibility() == VISIBLE) { hideKeyboard(); }
        selectMode = true;
        selected.clear();
        selected.add(t.id);
        layoutBars();
        updateSel();
        adapter.notifyDataSetChanged();
    }

    private void exitSelect() {
        selectMode = false;
        selected.clear();
        layoutBars();
        adapter.notifyDataSetChanged();
    }

    private void toggleSel(int pos) {
        long id = shown.get(pos).id;
        if (!selected.remove(id)) selected.add(id);
        if (selected.isEmpty()) { exitSelect(); return; }
        updateSel();
        adapter.notifyDataSetChanged();
    }

    private void updateSel() {
        selCount.setText(Loc.f(R.string.selected_count, selected.size()));
        boolean allFav = true;
        for (long id : selected) if (!Store.isFav(id)) { allFav = false; break; }
        selHeart.set(allFav ? Ui.HEART_FILL : Ui.HEART, allFav ? Ui.ACCENT : Ui.text);
    }

    private void favSelected() {
        boolean allFav = true;
        for (long id : selected) if (!Store.isFav(id)) { allFav = false; break; }
        if (allFav) Store.favs.removeAll(selected); else Store.favs.addAll(selected);
        Store.save();
        toast(allFav ? Loc.s(R.string.removed_from_favorites) : Loc.s(R.string.added_to_favorites));
        exitSelect();
        applyFilter();
        refresh();
    }

    private void toast(String m) { android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_SHORT).show(); }

    // ---------- player page menu and tag editing ----------
    private void showPlayerMenu() {
        final Track t = PlayerService.current();
        if (t == null) return;
        final boolean fav = Store.isFav(t.id);
        showMenu(new String[]{Loc.s(R.string.edit_tags), Loc.s(R.string.file_info), PlayerService.speed == 1f ? Loc.s(R.string.playback_speed) : Loc.f(R.string.speed_with, speedText(PlayerService.speed)), Loc.s(R.string.delete_from_queue), Loc.s(R.string.add_to_playlist), fav ? Loc.s(R.string.remove_from_favorites) : Loc.s(R.string.add_to_favorites)},
                new Runnable[]{
                        () -> showEditTags(t),
                        () -> showFileInfo(t),
                        () -> showSpeedDialog(),
                        () -> {
                            PlayerService.removeCurrent();
                            toast(Loc.s(R.string.removed_from_queue));
                            if (PlayerService.current() == null) openPlayer(false);
                            if (mode == 4) applyFilter();
                            refresh();
                        },
                        () -> showAddToPlaylist(new ArrayList<>(java.util.Collections.singletonList(t.id)), false),
                        () -> { Store.toggleFav(t.id); toast(fav ? Loc.s(R.string.removed_from_favorites) : Loc.s(R.string.added_to_favorites)); applyFilter(); refresh(); }},
                null);
    }

    // ---------- lyrics, speed, equalizer ----------
    private void toggleLyrics() {
        if (lyricsShown) { hideLyrics(true); return; }
        final Track t = PlayerService.current();
        if (t == null) return;
        lyricsShown = true;
        lyricsBox.setAlpha(0f);
        lyricsBox.setVisibility(VISIBLE);
        lyricsBox.animate().alpha(1f).setDuration(180).start();
        String c = lyricsCache.get(t.id);
        if (c != null) setLyricsText(c);
        else {
            lyricsTv.setText("");
            pool.execute(() -> {
                TagIo.Info i = TagIo.read(ctx, t);
                final String ly = i.lyrics == null ? "" : i.lyrics.trim();
                h.post(() -> { lyricsCache.put(t.id, ly); if (lyricsShown && lastTrackId == t.id) setLyricsText(ly); });
            });
        }
    }

    void showLyricsNow(String text) { lyricsShown = true; lyricsBox.setVisibility(VISIBLE); lyricsBox.setAlpha(1f); setLyricsText(text); }

    private void setLyricsText(String ly) {
        if (ly.isEmpty()) {
            lyricsTv.setTextColor(Ui.text2);
            lyricsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            lyricsTv.setText(Loc.s(R.string.no_lyrics));
        } else {
            lyricsTv.setTextColor(Ui.text);
            lyricsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            lyricsTv.setText(ly);
        }
        lyricsSv.scrollTo(0, 0);
    }

    private void hideLyrics(boolean animate) {
        if (!lyricsShown) return;
        lyricsShown = false;
        if (animate) lyricsBox.animate().alpha(0f).setDuration(160).withEndAction(() -> { if (!lyricsShown) lyricsBox.setVisibility(GONE); }).start();
        else { lyricsBox.animate().cancel(); lyricsBox.setVisibility(GONE); }
    }

    static String speedText(float s) {
        String x = s == (int) s ? String.valueOf((int) s) : String.valueOf(s);
        return x + "x";
    }

    private void showSpeedDialog() { dialog(buildSpeedBox()); }

    private LinearLayout buildSpeedBox() {
        LinearLayout box = dialogBox(Loc.s(R.string.playback_speed));
        final float[] sp = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        for (final float v : sp) {
            boolean on = Math.abs(PlayerService.speed - v) < 0.01f;
            TextView r = tv(16, on ? 0xFFFFFFFF : Ui.text, on);
            r.setText(v == 1f ? Loc.f(R.string.speed_normal, speedText(v)) : speedText(v));
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(18), 0, Ui.dp(18), 0);
            r.setBackground(round(on ? Ui.ACCENT : Ui.card, 16));
            r.setOnClickListener(x -> { PlayerService.setSpeed(ctx, v); if (dlg != null) dlg.dismiss(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(46));
            p.topMargin = Ui.dp(8);
            box.addView(r, p);
        }
        return box;
    }

    private static String eqName(String n) {
        switch (n.toLowerCase(java.util.Locale.ENGLISH)) {
            case "normal": return Loc.s(R.string.eq_normal); case "classical": return Loc.s(R.string.eq_classical); case "dance": return Loc.s(R.string.eq_dance);
            case "flat": return Loc.s(R.string.eq_flat); case "folk": return Loc.s(R.string.eq_folk); case "heavy metal": return Loc.s(R.string.eq_metal);
            case "hip hop": return Loc.s(R.string.eq_hiphop); case "jazz": return Loc.s(R.string.eq_jazz); case "pop": return Loc.s(R.string.eq_pop); case "rock": return Loc.s(R.string.eq_rock);
            default: return n;
        }
    }

    private LinearLayout buildEqBox(final int[] freq, final int[] lv, final short[] range, final int[][] presets, final String[] presetNames) {
        final int n = freq.length;
        final LinearLayout box = dialogBox(Loc.s(R.string.equalizer));
        LinearLayout sw = switchRow(Loc.s(R.string.eq_enable), null, Prefs.eqOn(ctx), on -> { Prefs.sp(ctx).edit().putBoolean("eqOn", on).apply(); PlayerService.settingsChanged(); });
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(-1, -2);
        swp.topMargin = Ui.dp(12);
        box.addView(sw, swp);
        final SeekBar[] bars = new SeekBar[n];
        final TextView[] vals = new TextView[n];
        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < n; i++) {
            final int k = i;
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView fl = tv(13, Ui.text2, false);
            int hz = freq[i];
            fl.setText(hz >= 1000 ? Loc.f(R.string.khz, String.format(java.util.Locale.ENGLISH, "%.1f", hz / 1000f).replace(".0", "")) : Loc.f(R.string.hz, hz));
            row.addView(fl, new LinearLayout.LayoutParams(Ui.dp(84), -2));
            SeekBar sb = new SeekBar(ctx);
            sb.setLayoutDirection(LAYOUT_DIRECTION_LTR);
            sb.setMax(range[1] - range[0]);
            sb.setProgress(lv[i] - range[0]);
            sb.getProgressDrawable().setTint(Ui.ACCENT);
            sb.getThumb().setTint(Ui.ACCENT);
            bars[i] = sb;
            TextView vt = tv(12.5f, Ui.text, false);
            vt.setTextDirection(TEXT_DIRECTION_LTR);
            vt.setGravity(Gravity.CENTER);
            vals[i] = vt;
            vt.setText(dbText(lv[i]));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                    if (!user) return;
                    lv[k] = p + range[0];
                    vals[k].setText(dbText(lv[k]));
                }
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) { Prefs.setEqLevels(ctx, lv); PlayerService.settingsChanged(); }
            });
            row.addView(sb, new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
            row.addView(vt, new LinearLayout.LayoutParams(Ui.dp(64), -2));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = Ui.dp(6);
            form.addView(row, rp);
        }
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = Ui.dp(14);
        box.addView(form, fp);
        LinearLayout btns = new LinearLayout(ctx);
        final TextView preset = button(Loc.s(R.string.eq_presets), false);
        TextView reset = button(Loc.s(R.string.eq_reset), false);
        final Runnable setAll = () -> {
            for (int i = 0; i < n; i++) { bars[i].setProgress(lv[i] - range[0]); vals[i].setText(dbText(lv[i])); }
            Prefs.setEqLevels(ctx, lv); PlayerService.settingsChanged();
        };
        preset.setOnClickListener(v -> {
            int[] loc = new int[2]; v.getLocationOnScreen(loc);
            lastX = loc[0] + v.getWidth() / 2f; lastY = loc[1] + v.getHeight() * 0.5f;
            Runnable[] acts = new Runnable[presetNames.length];
            String[] labels = new String[presetNames.length];
            for (int i = 0; i < acts.length; i++) {
                final int pi = i;
                labels[i] = eqName(presetNames[i]);
                acts[i] = () -> { for (int b = 0; b < n; b++) lv[b] = presets[pi][b]; setAll.run(); };
            }
            if (acts.length > 0) showMenu(labels, acts, null, Ui.SETTINGS);
        });
        reset.setOnClickListener(v -> { for (int b = 0; b < n; b++) lv[b] = 0; setAll.run(); });
        btns.addView(preset, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
        LinearLayout.LayoutParams rsp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
        rsp.setMarginStart(Ui.dp(8));
        btns.addView(reset, rsp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(16);
        box.addView(btns, bp);
        return box;
    }

    private static String dbText(int mb) { return String.format(java.util.Locale.ENGLISH, "%+.1f dB", mb / 100f).replace("+0.0", "0.0").replace("-0.0", "0.0"); }

    private void showEqDialog() {
        try {
            int sid = ((android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE)).generateAudioSessionId();
            android.media.audiofx.Equalizer e = new android.media.audiofx.Equalizer(0, sid);
            int n = e.getNumberOfBands();
            int[] freq = new int[n];
            for (short i = 0; i < n; i++) freq[i] = e.getCenterFreq(i) / 1000;
            short[] range = e.getBandLevelRange();
            int np = e.getNumberOfPresets();
            int[][] pr = new int[np][n];
            String[] pn = new String[np];
            for (short p = 0; p < np; p++) {
                pn[p] = e.getPresetName(p);
                e.usePreset(p);
                for (short b = 0; b < n; b++) pr[p][b] = e.getBandLevel(b);
            }
            e.release();
            dialog(buildEqBox(freq, Prefs.eqLevels(ctx, n), range, pr, pn));
        } catch (Throwable t) {
            toast(Loc.s(R.string.eq_unavailable));
        }
    }

    private LinearLayout switchRow(String title, String subtitle, boolean on, final java.util.function.Consumer<Boolean> cb) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(Ui.card, 18));
        row.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView a = tv(16, Ui.text, false);
        a.setSingleLine(false);
        a.setText(title);
        col.addView(a);
        if (subtitle != null) {
            TextView b = tv(12.5f, Ui.text2, false);
            b.setSingleLine(false);
            b.setText(subtitle);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = Ui.dp(4);
            col.addView(b, bp);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Switch sw = new android.widget.Switch(ctx);
        sw.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{0xFFFFFFFF, Ui.dark ? 0xFFB0B0B8 : 0xFFFFFFFF}));
        sw.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{Ui.ACCENT, Ui.dark ? 0xFF4A4A52 : 0xFFC9C5C5}));
        sw.setOnCheckedChangeListener((v, c) -> cb.accept(c));
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }

    private LinearLayout actionRow(String title, String subtitle, Runnable r) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(Ui.card, 18));
        row.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView a = tv(16, Ui.text, false);
        a.setSingleLine(false);
        a.setText(title);
        col.addView(a);
        if (subtitle != null) {
            TextView b = tv(12.5f, Ui.text2, false);
            b.setSingleLine(false);
            b.setText(subtitle);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = Ui.dp(4);
            col.addView(b, bp);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(v -> r.run());
        return row;
    }

    private void doExport() {
        if (host == null) return;
        if (Store.favs.isEmpty() && Store.lists.isEmpty()) { toast(Loc.s(R.string.export_nothing)); return; }
        try {
            byte[] data = Backup.export(raw);
            host.exportFile("LocalMusic-backup.json", data, () -> toast(Loc.s(R.string.file_saved)));
        } catch (Exception e) { toast(Loc.s(R.string.file_create_failed)); }
    }

    private void doImport() {
        if (host == null) return;
        host.importFile(bytes -> {
            if (bytes == null) { toast(Loc.s(R.string.file_read_failed)); return; }
            try {
                Backup.Result r = Backup.importFrom(bytes, raw);
                plAdapter.notifyDataSetChanged();
                applyFilter();
                refresh();
                String msg = Loc.f(R.string.import_done, r.lists, r.songs, r.favs);
                if (r.missing > 0) msg += "\n" + Loc.f(R.string.import_missing, r.missing);
                toast(msg);
            } catch (Exception e) { toast(Loc.s(R.string.not_a_backup)); }
        });
    }

    private LinearLayout previewEqBox() {
        int[] fr = {60, 230, 910, 3600, 14000};
        int[] lv = {300, 100, 0, -200, 400};
        return buildEqBox(fr, lv, new short[]{-1500, 1500}, new int[0][0], new String[0]);
    }
    void scrollSettings(int dp) { if (settingsContent != null) { ((FrameLayout.LayoutParams) settingsContent.getLayoutParams()).topMargin = -Ui.dp(dp); settingsContent.requestLayout(); } }

    private void showFileInfo(final Track t) {
        pool.execute(() -> {
            final FileInfo fi = FileInfo.load(ctx, t);
            h.post(() -> dialog(buildInfoBox(t, fi, playerArt)));
        });
    }

    private LinearLayout infoCell(String label, String value) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        c.setBackground(round(Ui.card, 14));
        TextView l = tv(12, Ui.text2, false);
        l.setText(label);
        TextView v = tv(16, Ui.text, false);
        v.setSingleLine(false);
        v.setText(value);
        v.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        c.addView(l, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-1, -2);
        vp.topMargin = Ui.dp(2);
        c.addView(v, vp);
        return c;
    }

    private void infoRow(LinearLayout form, String l1, String v1, String l2, String v2) {
        LinearLayout row = new LinearLayout(ctx);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -1, 1f);
        row.addView(infoCell(l1, v1), a);
        if (l2 != null) {
            LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -1, 1f);
            b.setMarginStart(Ui.dp(8));
            row.addView(infoCell(l2, v2), b);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = Ui.dp(8);
        form.addView(row, rp);
    }

    private void infoSection(LinearLayout form, String title) {
        TextView s = tv(14, Ui.ACCENT, true);
        s.setText(title);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Ui.dp(18);
        form.addView(s, p);
    }

    LinearLayout buildInfoBox(Track t, FileInfo f, Bitmap art) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(10));
        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        head.setBackground(round(Ui.card, 20));
        ArtView cv = new ArtView(ctx);
        cv.radiusDp = 14;
        cv.set(art, t.id);
        head.addView(cv, new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(64)));
        LinearLayout tc = new LinearLayout(ctx);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView tt = tv(17, Ui.text, true);
        tt.setSingleLine(false);
        tt.setMaxLines(2);
        tt.setText(t.title);
        TextView ta = tv(14, Ui.text2, false);
        ta.setText(t.artist);
        tc.addView(tt, new LinearLayout.LayoutParams(-1, -2));
        tc.addView(ta, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams tcp = new LinearLayout.LayoutParams(0, -2, 1f);
        tcp.setMarginStart(Ui.dp(14));
        head.addView(tc, tcp);
        form.addView(head, new LinearLayout.LayoutParams(-1, -2));
        infoSection(form, Loc.s(R.string.about_song));
        infoRow(form, Loc.s(R.string.album), f.album, Loc.s(R.string.duration), f.duration);
        infoRow(form, Loc.s(R.string.track_number), f.track, Loc.s(R.string.disc_number), f.disc);
        infoRow(form, Loc.s(R.string.year), f.year, Loc.s(R.string.genre), f.genre);
        infoSection(form, Loc.s(R.string.about_file));
        infoRow(form, Loc.s(R.string.file_type), f.type, Loc.s(R.string.file_size), f.size);
        infoRow(form, Loc.s(R.string.channels), f.channels, Loc.s(R.string.bitrate), f.bitrate);
        infoRow(form, Loc.s(R.string.modified), f.modified, Loc.s(R.string.in_media_library), f.inLib);
        infoRow(form, Loc.s(R.string.path), f.path, null, null);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(form, new LayoutParams(-1, -2));
        int maxH = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.72f);
        box.addView(new MaxHeight(ctx, sv, maxH), new LinearLayout.LayoutParams(-1, -2));
        TextView ok = button(Loc.s(R.string.close), false);
        ok.setOnClickListener(v -> { if (dlg != null) dlg.dismiss(); });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, Ui.dp(46));
        op.topMargin = Ui.dp(8);
        box.addView(ok, op);
        return box;
    }

    private void showEditTags(final Track t) {
        pool.execute(() -> {
            final TagIo.Info info = TagIo.read(ctx, t);
            h.post(() -> dialog(buildEditBox(t, info)));
        });
    }

    private EditText field(String hint, String value, boolean multi) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(Ui.text2);
        et.setTextColor(Ui.text);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        et.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        et.setBackground(round(Ui.card, 16));
        et.setText(value);
        if (multi) {
            et.setSingleLine(false);
            et.setGravity(Gravity.TOP | Gravity.START);
            et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            et.setMinHeight(Ui.dp(130));
            et.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        } else {
            et.setSingleLine(true);
            et.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        }
        return et;
    }

    LinearLayout buildEditBox(final Track t, final TagIo.Info info) {
        LinearLayout box = dialogBox(Loc.s(R.string.edit_tags));
        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        final byte[][] cover = {info.cover};
        final boolean[] changed = {false};
        final String[] mime = {info.coverMime};
        if (info.mp3) {
            LinearLayout cr = new LinearLayout(ctx);
            cr.setGravity(Gravity.CENTER_VERTICAL);
            final ArtView cv = new ArtView(ctx);
            cv.radiusDp = 16;
            cv.set(cover[0] == null ? null : decodeCover(cover[0], 300), t.id);
            cr.addView(cv, new LinearLayout.LayoutParams(Ui.dp(92), Ui.dp(92)));
            LinearLayout bc = new LinearLayout(ctx);
            bc.setOrientation(LinearLayout.VERTICAL);
            TextView pick = button(Loc.s(R.string.change_cover), false);
            TextView rem = button(Loc.s(R.string.remove_cover), false);
            pick.setOnClickListener(v -> {
                if (host == null) return;
                host.pickImage(uri -> pool.execute(() -> {
                    final byte[] jpg = readCover(uri);
                    h.post(() -> {
                        if (jpg == null) { toast(Loc.s(R.string.image_read_failed)); return; }
                        cover[0] = jpg; changed[0] = true; mime[0] = "image/jpeg";
                        cv.set(decodeCover(jpg, 300), t.id);
                    });
                }));
            });
            rem.setOnClickListener(v -> { cover[0] = null; changed[0] = true; cv.set(null, t.id); });
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(-1, Ui.dp(42));
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(-1, Ui.dp(42));
            b2.topMargin = Ui.dp(8);
            bc.addView(pick, b1);
            bc.addView(rem, b2);
            LinearLayout.LayoutParams bcp = new LinearLayout.LayoutParams(0, -2, 1f);
            bcp.setMarginStart(Ui.dp(14));
            cr.addView(bc, bcp);
            form.addView(cr, new LinearLayout.LayoutParams(-1, -2));
        }
        final EditText eTitle = field(Loc.s(R.string.title), info.title, false);
        final EditText eArtist = field(Loc.s(R.string.artist), info.artist, false);
        final EditText eYear = field(Loc.s(R.string.year), info.year, false);
        eYear.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        eYear.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        final EditText eLyr = info.mp3 ? field(Loc.s(R.string.lyrics), info.lyrics, true) : null;
        View[] vs = eLyr == null ? new View[]{eTitle, eArtist, eYear} : new View[]{eTitle, eArtist, eYear, eLyr};
        for (View v : vs) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, v == eLyr ? -2 : Ui.dp(50));
            p.topMargin = Ui.dp(v == eTitle && !info.mp3 ? 14 : 10);
            form.addView(v, p);
        }
        if (!info.mp3) {
            TextView note = tv(12.5f, Ui.text2, false);
            note.setSingleLine(false);
            note.setText(info.kind.isEmpty() ? Loc.s(R.string.tags_limited_library) : Loc.s(R.string.tags_limited));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
            np.topMargin = Ui.dp(10);
            form.addView(note, np);
        }
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(form, new LayoutParams(-1, -2));
        int maxH = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(new MaxHeight(ctx, sv, maxH), new LinearLayout.LayoutParams(-1, -2));
        TextView ok = button(Loc.s(R.string.save), true);
        ok.setOnClickListener(v -> {
            final String nt = eTitle.getText().toString().trim();
            if (nt.isEmpty()) { toast(Loc.s(R.string.enter_title)); return; }
            final Id3.Tag tag = new Id3.Tag();
            tag.title = nt;
            tag.artist = eArtist.getText().toString().trim();
            tag.year = eYear.getText().toString().trim();
            tag.lyrics = eLyr == null ? "" : eLyr.getText().toString();
            tag.cover = cover[0]; tag.coverMime = mime[0]; tag.coverChanged = changed[0];
            hideKeyboard();
            if (dlg != null) dlg.dismiss();
            saveTags(t, info, tag);
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, Ui.dp(48));
        op.topMargin = Ui.dp(16);
        box.addView(ok, op);
        return box;
    }

    private Bitmap decodeCover(byte[] d, int px) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
            int sm = 1;
            while (o.outWidth / (sm * 2) >= px) sm *= 2;
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sm;
            return android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
        } catch (Exception e) { return null; }
    }

    /** Reads a picked image, scales it to at most 1000 px and returns JPEG bytes. */
    private byte[] readCover(android.net.Uri u) {
        try {
            byte[] raw;
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(u)) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[16384]; int k;
                while ((k = in.read(b)) > 0) bo.write(b, 0, k);
                raw = bo.toByteArray();
            }
            Bitmap bm = decodeCover(raw, 1000);
            if (bm == null) return null;
            int mx = Math.max(bm.getWidth(), bm.getHeight());
            if (mx > 1000) { float f = 1000f / mx; bm = Bitmap.createScaledBitmap(bm, Math.round(bm.getWidth() * f), Math.round(bm.getHeight() * f), true); }
            java.io.ByteArrayOutputStream jo = new java.io.ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 90, jo);
            return jo.toByteArray();
        } catch (Exception e) { return null; }
    }

    private void saveTags(final Track t, final TagIo.Info info, final Id3.Tag tag) {
        final boolean mp3 = info.mp3;
        if (host == null) return;
        host.requestWrite(t.uri, () -> pool.execute(() -> {
            final String err = TagIo.save(ctx, t, info.kind, tag);
            h.post(() -> {
                if (err != null) { toast(err); return; }
                int yr = 0;
                try { yr = Integer.parseInt(tag.year.trim()); } catch (Exception ignored) {}
                final int fy = yr;
                String artist = tag.artist.trim().isEmpty() ? Loc.s(R.string.unknown_artist) : tag.artist.trim();
                for (int i = 0; i < PlayerService.queue.size(); i++) {
                    Track q = PlayerService.queue.get(i);
                    if (q.id == t.id) {
                        Track nq = new Track(q.id, tag.title.trim(), artist, q.album, q.duration, q.uri, q.albumId);
                        nq.year = fy;
                        PlayerService.queue.set(i, nq);
                    }
                }
                if (mp3 && tag.coverChanged) {
                    Bitmap nb = tag.cover == null ? null : decodeCover(tag.cover, 768);
                    thumbs.put(t.id, nb == null ? NONE : nb);
                    if (nb != null) { playerArt = nb; }
                    else playerArt = null;
                    applyPlayerBg();
                }
                lastTrackId = Long.MIN_VALUE;
                lyricsCache.remove(t.id);
                PlayerService.refreshMeta();
                PlayerService.notifyAllListeners();
                if (host != null) host.reload();
                refresh();
                toast(Loc.s(R.string.edits_saved));
            });
        }), () -> toast(Loc.s(R.string.edit_denied)));
    }

    // ---------- popup menu ----------
    private void showMenu(String[] labels, Runnable[] acts, boolean[] danger) { showMenu(labels, acts, danger, -1); }

    private void showMenu(String[] labels, Runnable[] acts, boolean[] danger, int defIcon) {
        final android.widget.PopupWindow[] ref = new android.widget.PopupWindow[1];
        LinearLayout mb = menuBox(labels, acts, danger, ref, defIcon);
        mb.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int fit = Math.max(Ui.dp(170), Math.min(mb.getMeasuredWidth() + Ui.dp(8), menuWidth()));
        showPopup(mb, fit, Ui.dp(16) + Ui.dp(52) * labels.length, ref);
    }

    private int menuWidth() { return Math.min(Ui.dp(300), ctx.getResources().getDisplayMetrics().widthPixels - Ui.dp(24)); }

    private void showPopup(LinearLayout box, int w, int hh, android.widget.PopupWindow[] ref) {
        final android.widget.PopupWindow pw = new android.widget.PopupWindow(box, w, -2, true);
        ref[0] = pw;
        pw.setBackgroundDrawable(round(Ui.dark ? Ui.card : Ui.surface, 18));
        pw.setElevation(Ui.dp(8));
        pw.setAnimationStyle(R.style.DialogAnim);
        int sw = ctx.getResources().getDisplayMetrics().widthPixels, sh = ctx.getResources().getDisplayMetrics().heightPixels;
        int x = Math.max(Ui.dp(12), Math.min((int) lastX - w / 2, sw - w - Ui.dp(12)));
        int y = (int) lastY + Ui.dp(8);
        if (y + hh > sh - Ui.dp(24)) y = Math.max(Ui.dp(24), (int) lastY - hh - Ui.dp(8));
        pw.showAtLocation(this, Gravity.TOP | Gravity.LEFT, x, y);
    }

    private static int menuIcon(String l) {
        if (l.equals(Loc.s(R.string.select))) return Ui.SELECT;
        if (l.equals(Loc.s(R.string.add_to_favorites))) return Ui.HEART;
        if (l.equals(Loc.s(R.string.remove_from_favorites))) return Ui.HEART_FILL;
        if (l.equals(Loc.s(R.string.add_to_queue))) return Ui.QUEUE;
        if (l.equals(Loc.s(R.string.add_to_playlist))) return Ui.PLAYLIST_ADD;
        if (l.equals(Loc.s(R.string.show_in_folder))) return Ui.FOLDER;
        if (l.equals(Loc.s(R.string.delete_file)) || l.equals(Loc.s(R.string.delete_playlist))) return Ui.TRASH;
        if (l.equals(Loc.s(R.string.remove_from_queue)) || l.equals(Loc.s(R.string.remove_from_this_list)) || l.equals(Loc.s(R.string.delete_from_queue))) return Ui.MINUS;
        if (l.equals(Loc.s(R.string.edit_tags)) || l.equals(Loc.s(R.string.rename))) return Ui.PENCIL;
        if (l.equals(Loc.s(R.string.file_info))) return Ui.INFO;
        if (l.equals(Loc.s(R.string.clear_upcoming))) return Ui.CLEAR_LIST;
        return l.startsWith(Loc.s(R.string.playback_speed)) ? Ui.SPEED : -1;
    }

    /** One menu row: thin icon on the right (RTL), then the label. */
    private LinearLayout menuRow(int icon, String label, int color) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(20), 0, Ui.dp(20), 0);
        row.setBackground(pressBg());
        if (icon >= 0) {
            IconView iv = new IconView(ctx, icon, color);
            iv.pad = 0;
            iv.setClickable(false);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
            ip.setMarginEnd(Ui.dp(14));
            row.addView(iv, ip);
        }
        TextView t = tv(15.5f, color, false);
        t.setText(label);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        t.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(48));
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private LinearLayout menuBox(String[] labels, Runnable[] acts, boolean[] danger, final android.widget.PopupWindow[] ref) { return menuBox(labels, acts, danger, ref, -1); }

    private LinearLayout menuBox(String[] labels, Runnable[] acts, boolean[] danger, final android.widget.PopupWindow[] ref, int defIcon) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        box.setBackground(round(Ui.dark ? Ui.card : Ui.surface, 18));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            int ic = menuIcon(labels[i]);
            LinearLayout row = menuRow(ic >= 0 ? ic : defIcon, labels[i], danger != null && danger[i] ? 0xFFE5484D : Ui.text);
            row.setOnClickListener(v -> { if (ref != null && ref[0] != null) ref[0].dismiss(); acts[k].run(); });
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        return box;
    }

    private void showTrackMenu(final Track t) {
        ArrayList<String> l = new ArrayList<>();
        ArrayList<Runnable> a = new ArrayList<>();
        l.add(Loc.s(R.string.select)); a.add(() -> enterSelect(t));
        boolean fav = Store.isFav(t.id);
        l.add(fav ? Loc.s(R.string.remove_from_favorites) : Loc.s(R.string.add_to_favorites));
        a.add(() -> { Store.toggleFav(t.id); toast(fav ? Loc.s(R.string.removed_from_favorites) : Loc.s(R.string.added_to_favorites)); applyFilter(); refresh(); });
        l.add(Loc.s(R.string.add_to_queue)); a.add(() -> addToQueue(new ArrayList<>(java.util.Collections.singletonList(t))));
        l.add(Loc.s(R.string.add_to_playlist)); a.add(() -> showAddToPlaylist(new ArrayList<>(java.util.Collections.singletonList(t.id)), false));
        if (mode == 4) {
            l.add(Loc.s(R.string.remove_from_queue));
            a.add(() -> { if (!PlayerService.removeFromQueue(java.util.Collections.singletonList(t))) toast(Loc.s(R.string.cant_remove_current)); applyFilter(); });
        }
        if (mode == 3 && curPl != null) {
            l.add(Loc.s(R.string.remove_from_this_list));
            a.add(() -> { Store.removeFrom(curPl, java.util.Collections.singletonList(t.id)); applyFilter(); });
        }
        l.add(Loc.s(R.string.show_in_folder)); a.add(() -> showInFolder(t));
        l.add(Loc.s(R.string.delete_file)); a.add(() -> confirmDeleteFile(t));
        boolean[] danger = new boolean[l.size()];
        danger[danger.length - 1] = true;
        showMenu(l.toArray(new String[0]), a.toArray(new Runnable[0]), danger);
    }

    /** Opens the file manager at the folder that holds the song. Best effort: falls back to showing the folder path. */
    private void showInFolder(Track t) {
        String rel = null, vol = null;
        try (android.database.Cursor q = ctx.getContentResolver().query(t.uri,
                new String[]{android.provider.MediaStore.Audio.Media.RELATIVE_PATH, android.provider.MediaStore.Audio.Media.VOLUME_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) { rel = q.getString(0); vol = q.getString(1); }
        } catch (Exception ignored) {}
        if (rel == null || rel.isEmpty()) { toast(Loc.s(R.string.folder_unknown)); return; }
        String dir = rel.endsWith("/") ? rel.substring(0, rel.length() - 1) : rel;
        if ("external_primary".equals(vol)) {
            try {
                android.net.Uri u = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + dir);
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, android.provider.DocumentsContract.Document.MIME_TYPE_DIR);
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ctx.startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        toast(Loc.f(R.string.folder_toast, dir));
    }

    private void confirmDeleteFile(final Track t) {
        LinearLayout box = dialogBox(Loc.s(R.string.delete_file_title));
        TextView m = tv(15, Ui.text2, false);
        m.setSingleLine(false);
        m.setText(Loc.f(R.string.delete_file_msg, t.title));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = Ui.dp(8);
        box.addView(m, mp);
        LinearLayout btns = new LinearLayout(ctx);
        TextView del = button(Loc.s(R.string.delete), true);
        del.setBackground(round(0xFFE5484D, 24));
        del.setOnClickListener(v -> { dlg.dismiss(); deleteFile(t); });
        TextView no = button(Loc.s(R.string.cancel), false);
        no.setOnClickListener(v -> dlg.dismiss());
        btns.addView(del, new LinearLayout.LayoutParams(0, Ui.dp(48), 1f));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, Ui.dp(48), 1f);
        np.setMarginStart(Ui.dp(10));
        btns.addView(no, np);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(18);
        box.addView(btns, bp);
        dialog(box);
    }

    /** Deletes through the system request (Android asks again). Lists and favorites are cleaned only after it succeeds. */
    private void deleteFile(final Track t) {
        if (host == null) return;
        host.requestDelete(t.uri, () -> {
            if (PlayerService.current() == t || (PlayerService.current() != null && PlayerService.current().id == t.id && PlayerService.current().uri.equals(t.uri))) PlayerService.removeCurrent();
            else PlayerService.removeFromQueue(java.util.Collections.singletonList(t));
            Store.favs.remove(t.id);
            for (Store.Playlist p : Store.lists) p.ids.remove(Long.valueOf(t.id));
            Store.save();
            Stats.forget(t.id);
            ArtLoader.fresh.remove(t.id);
            toast(Loc.s(R.string.file_deleted));
            host.reload();
        }, () -> toast(Loc.s(R.string.file_not_deleted)));
    }

    private void showQueueMenu(View anchor) {
        int[] loc = new int[2]; anchor.getLocationOnScreen(loc);
        lastX = loc[0] + anchor.getWidth() / 2f; lastY = loc[1] + anchor.getHeight() * 0.6f;
        showMenu(new String[]{Loc.s(R.string.clear_upcoming)}, new Runnable[]{() -> {
            PlayerService.clearUpcoming();
            applyFilter();
            toast(Loc.s(R.string.upcoming_cleared));
        }}, new boolean[]{true});
    }

    private List<Track> tracksOf(java.util.Collection<Long> ids) {
        ArrayList<Track> r = new ArrayList<>();
        java.util.HashMap<Long, Track> m = new java.util.HashMap<>();
        for (Track t : raw) m.put(t.id, t);
        for (long id : ids) { Track t = m.get(id); if (t != null) r.add(t); }
        return r;
    }

    private void addToQueue(List<Track> ts) {
        int n = PlayerService.addToQueue(ctx, ts);
        toast(n == 0 ? Loc.s(R.string.already_in_queue) : Loc.s(R.string.added_to_queue));
        if (mode == 4) applyFilter();
        refresh();
    }

    private void showPlaylistMenu(View anchor, final Store.Playlist pl) {
        if (pl == null) return;
        if (anchor == moreBtn) { int[] loc = new int[2]; anchor.getLocationOnScreen(loc); lastX = loc[0] + anchor.getWidth() / 2f; lastY = loc[1] + anchor.getHeight() * 0.6f; }
        showMenu(new String[]{Loc.s(R.string.rename), Loc.s(R.string.delete_playlist)}, new Runnable[]{
                () -> askName(Loc.s(R.string.rename_playlist), pl.name, Loc.s(R.string.save), name -> { pl.name = name; Store.save(); if (mode == 3) titleTv.setText(name); plAdapter.notifyDataSetChanged(); }),
                () -> confirmDelete(pl)}, new boolean[]{false, true});
    }

    private void confirmDelete(final Store.Playlist pl) {
        LinearLayout box = dialogBox(Loc.s(R.string.delete_playlist_title));
        TextView m = tv(15, Ui.text2, false);
        m.setSingleLine(false);
        m.setText(Loc.f(R.string.delete_playlist_msg, pl.name));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = Ui.dp(8);
        box.addView(m, mp);
        LinearLayout btns = new LinearLayout(ctx);
        TextView del = button(Loc.s(R.string.delete), true);
        del.setBackground(round(0xFFE5484D, 24));
        del.setOnClickListener(v -> { dlg.dismiss(); Store.delete(pl); setMode(2, null); });
        TextView no = button(Loc.s(R.string.cancel), false);
        no.setOnClickListener(v -> dlg.dismiss());
        btns.addView(del, new LinearLayout.LayoutParams(0, Ui.dp(48), 1f));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, Ui.dp(48), 1f);
        np.setMarginStart(Ui.dp(10));
        btns.addView(no, np);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(18);
        box.addView(btns, bp);
        dialog(box);
    }

    private interface Str { void ok(String s); }

    private void askName(String title, String initial, String okLabel, final Str cb) {
        LinearLayout box = dialogBox(title);
        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        et.setHint(Loc.s(R.string.playlist_name));
        et.setHintTextColor(Ui.text2);
        et.setTextColor(Ui.text);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        et.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        et.setBackground(round(Ui.card, 16));
        et.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        et.setText(initial);
        et.setSelection(initial.length());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, Ui.dp(52));
        ep.topMargin = Ui.dp(16);
        box.addView(et, ep);
        TextView ok = button(okLabel, true);
        ok.setOnClickListener(v -> {
            String n = et.getText().toString().trim();
            if (n.isEmpty()) { toast(Loc.s(R.string.enter_playlist_name)); return; }
            dlg.dismiss();
            cb.ok(n);
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(48));
        bp.topMargin = Ui.dp(16);
        box.addView(ok, bp);
        dialog(box);
        focusAndShowKeyboard(et);
    }

    private void focusAndShowKeyboard(final EditText et) {
        et.requestFocus();
        h.postDelayed(() -> ((InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(et, InputMethodManager.SHOW_IMPLICIT), 200);
    }

    private void showAddToPlaylist(final List<Long> ids, final boolean fromSelection) { dialog(buildAddBox(ids, fromSelection)); }

    private LinearLayout buildAddBox(final List<Long> ids, final boolean fromSelection) {
        LinearLayout box = dialogBox(Loc.s(R.string.add_to_playlist_short));
        LinearLayout items = new LinearLayout(ctx);
        items.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nr = new LinearLayout(ctx);
        nr.setGravity(Gravity.CENTER_VERTICAL);
        nr.setBackground(pressBg());
        IconView plus = new IconView(ctx, Ui.PLUS, Ui.ACCENT);
        plus.setClickable(false);
        nr.addView(plus, new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32)));
        TextView nt = tv(16.5f, Ui.ACCENT, true);
        nt.setText(Loc.s(R.string.new_list));
        LinearLayout.LayoutParams ntp = new LinearLayout.LayoutParams(0, -2, 1f);
        ntp.setMarginStart(Ui.dp(10));
        nr.addView(nt, ntp);
        nr.setOnClickListener(v -> {
            dlg.dismiss();
            askName(Loc.s(R.string.new_playlist), "", Loc.s(R.string.create_and_add), name -> {
                Store.Playlist p = Store.create(name);
                Store.addTo(p, ids);
                toast(Loc.f(R.string.added_to_named, name));
                if (fromSelection) exitSelect();
                plAdapter.notifyDataSetChanged();
            });
        });
        items.addView(nr, new LinearLayout.LayoutParams(-1, Ui.dp(52)));
        for (final Store.Playlist p : Store.lists) {
            LinearLayout r = new LinearLayout(ctx);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setBackground(pressBg());
            r.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
            TextView n = tv(16.5f, Ui.text, false);
            n.setText(p.name);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView c = tv(13, Ui.text2, false);
            c.setText(String.valueOf(p.ids.size()));
            r.addView(c, new LinearLayout.LayoutParams(-2, -2));
            r.setOnClickListener(v -> {
                dlg.dismiss();
                int n2 = Store.addTo(p, ids);
                toast(Loc.f(n2 == 0 ? R.string.already_in_named : R.string.added_to_named, p.name));
                if (fromSelection) exitSelect();
                plAdapter.notifyDataSetChanged();
                applyFilter();
            });
            items.addView(r, new LinearLayout.LayoutParams(-1, Ui.dp(52)));
        }
        android.widget.ScrollView sc = new android.widget.ScrollView(ctx);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(items);
        int hgt = Math.min(Ui.dp(52) * (Store.lists.size() + 1), Ui.dp(312));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, hgt);
        sp.topMargin = Ui.dp(8);
        box.addView(sc, sp);
        return box;
    }

    // playlist index adapter
    static final class Album {
        String key, name, artist;
        ArrayList<Track> tracks = new ArrayList<>();
    }

    private static String artistKey(Track t) { return t.artist.trim().toLowerCase(java.util.Locale.ROOT); }

    private static String albumKey(Track t) { return t.album.isEmpty() ? "" : t.album.toLowerCase(java.util.Locale.ROOT); }

    private void buildAlbums() {
        java.util.LinkedHashMap<String, Album> m = new java.util.LinkedHashMap<>();
        for (Track t : all) {
            String k = albumKey(t);
            Album a = m.get(k);
            if (a == null) { a = new Album(); a.key = k; a.name = k.isEmpty() ? Loc.s(R.string.unknown_album) : t.album; a.artist = t.artist; m.put(k, a); }
            else if (!a.artist.equals(t.artist)) a.artist = Loc.s(R.string.various_artists);
            a.tracks.add(t);
        }
        albums.clear();
        albums.addAll(m.values());
        final java.text.Collator col = java.text.Collator.getInstance(java.util.Locale.ROOT);
        col.setStrength(java.text.Collator.SECONDARY);
        java.util.Collections.sort(albums, (x, y) -> {
            if (x.key.isEmpty() != y.key.isEmpty()) return x.key.isEmpty() ? 1 : -1;
            return col.compare(x.name, y.name);
        });
        java.util.LinkedHashMap<String, Album> am = new java.util.LinkedHashMap<>();
        for (Track t : all) {
            String k = artistKey(t);
            Album a = am.get(k);
            if (a == null) { a = new Album(); a.key = k; a.name = t.artist; a.artist = ""; am.put(k, a); }
            a.tracks.add(t);
        }
        artists.clear();
        artists.addAll(am.values());
        final String unk = Loc.s(R.string.unknown_artist);
        java.util.Collections.sort(artists, (x, y) -> {
            boolean ux = x.name.equals(unk), uy = y.name.equals(unk);
            if (ux != uy) return ux ? 1 : -1;
            return col.compare(x.name, y.name);
        });
        if (curAlbum != null) {
            Album f = null;
            for (Album a : (mode == 8 ? artists : albums)) if (a.key.equals(curAlbum.key)) f = a;
            curAlbum = f;
        }
        if (albumAdapter != null) albumAdapter.notifyDataSetChanged();
    }

    private final class AlbumAdapter extends BaseAdapter {
        private List<Album> src() { return mode == 7 ? artists : albums; }
        @Override public int getCount() { return src().size(); }
        @Override public Object getItem(int i) { return src().get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View cv, ViewGroup parent) {
            LinearLayout r = new LinearLayout(ctx);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPaddingRelative(Ui.dp(16), Ui.dp(8), Ui.dp(20), Ui.dp(8));
            r.setBackground(pressBg());
            Album al = src().get(i);
            ArtView a = new ArtView(ctx);
            a.radiusDp = 14;
            Track t0 = al.tracks.get(0);
            a.set(null, t0.albumId);
            loadThumb(t0, a);
            r.addView(a, new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(54)));
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView n = tv(16.5f, Ui.text, true);
            n.setText(al.name);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            TextView c = tv(13, Ui.text2, false);
            c.setText(mode == 7 ? countText(al.tracks.size()) : al.artist + " • " + countText(al.tracks.size()));
            c.setSingleLine(true);
            c.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = Ui.dp(4);
            col.addView(n);
            col.addView(c, cp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginStart(Ui.dp(14));
            r.addView(col, lp);
            return r;
        }
    }

    private final class PlAdapter extends BaseAdapter {
        @Override public int getCount() { return Store.lists.size(); }
        @Override public Object getItem(int i) { return Store.lists.get(i); }
        @Override public long getItemId(int i) { return Store.lists.get(i).id; }
        @Override public View getView(int i, View cv, ViewGroup parent) {
            LinearLayout r = new LinearLayout(ctx);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPaddingRelative(Ui.dp(16), Ui.dp(8), Ui.dp(20), Ui.dp(8));
            r.setBackground(pressBg());
            Store.Playlist p = Store.lists.get(i);
            ArtView a = new ArtView(ctx);
            a.radiusDp = 14;
            a.set(null, p.id);
            r.addView(a, new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(54)));
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView n = tv(16.5f, Ui.text, true);
            n.setText(p.name);
            TextView c = tv(13, Ui.text2, false);
            int cnt = 0;
            java.util.HashSet<Long> have = new java.util.HashSet<>();
            for (Track t : raw) have.add(t.id);
            for (long id : p.ids) if (have.contains(id)) cnt++;
            c.setText(countText(cnt));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = Ui.dp(4);
            col.addView(n);
            col.addView(c, cp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginStart(Ui.dp(14));
            r.addView(col, lp);
            return r;
        }
    }

    private List<Track> sorted(List<Track> src) {
        final int key = Prefs.sortKey(ctx);
        final boolean asc = Prefs.sortAsc(ctx);
        final java.text.Collator col = java.text.Collator.getInstance(java.util.Locale.ROOT);
        col.setStrength(java.text.Collator.SECONDARY);
        ArrayList<Track> out = new ArrayList<>(src);
        java.util.Collections.sort(out, (a, b) -> {
            int r;
            if (key == 3) {
                if (a.year == 0 && b.year != 0) return 1;
                if (b.year == 0 && a.year != 0) return -1;
                r = Integer.compare(a.year, b.year);
            } else {
                String x = key == 0 ? a.title : key == 1 ? a.artist : a.album;
                String y = key == 0 ? b.title : key == 1 ? b.artist : b.album;
                if (x.isEmpty() && !y.isEmpty()) return 1;
                if (y.isEmpty() && !x.isEmpty()) return -1;
                r = col.compare(x, y);
            }
            if (!asc) r = -r;
            return r != 0 ? r : col.compare(a.title, b.title);
        });
        return out;
    }

    void setTracks(List<Track> t) {
        raw = t;
        t = sorted(t);
        all = t;
        buildAlbums();
        if ((mode == 6 || mode == 8) && curAlbum == null) mode = mode - 1;
        countTv.setText(countText(t.size()));
        if (t.isEmpty()) showEmpty(Loc.s(R.string.no_audio_files), null, null);
        else emptyBox.setVisibility(GONE);
        applyFilter();
        refresh();
    }

    void showPermissionNeeded(boolean canAsk) {
        countTv.setText("");
        showEmpty(Loc.s(R.string.permission_needed),
                canAsk ? Loc.s(R.string.allow_access) : Loc.s(R.string.open_app_settings),
                v -> { if (host != null) { if (canAsk) host.askPermission(); else host.openSettings(); } });
    }

    private void showEmpty(String msg, String btn, OnClickListener l) {
        emptyTv.setText(msg);
        if (btn == null) emptyBtn.setVisibility(GONE);
        else { emptyBtn.setVisibility(VISIBLE); emptyBtn.setText(btn); emptyBtn.setOnClickListener(l); }
        emptyBox.setVisibility(VISIBLE);
    }

    private static String countText(int n) {
        return Loc.plural(R.plurals.n_songs, R.string.songs_zero, n);
    }

    // ---------- dialogs ----------
    private android.app.Dialog dialog(View content) {
        if (dlg != null && dlg.isShowing()) dlg.dismiss();
        android.app.Dialog d = new android.app.Dialog(ctx);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        FrameLayout wrap = new FrameLayout(ctx);
        content.setBackground(round(Ui.surface, 26));
        int sw = ctx.getResources().getDisplayMetrics().widthPixels;
        int w = Math.min(sw - Ui.dp(40), Ui.dp(360));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2);
        lp.gravity = Gravity.CENTER;
        wrap.addView(content, lp);
        d.setContentView(wrap);
        android.view.Window win = d.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(0));
        win.setLayout(-1, -2);
        win.setDimAmount(0.45f);
        win.setWindowAnimations(R.style.DialogAnim);
        win.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dlg = d;
        d.show();
        return d;
    }

    private LinearLayout dialogBox(String title) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(Ui.dp(22), Ui.dp(22), Ui.dp(22), Ui.dp(18));
        TextView t = tv(19, Ui.text, true);
        t.setText(title);
        b.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private TextView button(String label, boolean filled) {
        TextView b = tv(15, filled ? 0xFFFFFFFF : Ui.ACCENT, true);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        b.setBackground(filled ? round(Ui.ACCENT, 24) : round(Ui.dark ? 0x26FC4058 : 0x1AFC4058, 24));
        return b;
    }

    private void showSortDialog() {
        int[] loc = new int[2]; sortBtn.getLocationOnScreen(loc);
        lastX = loc[0] + sortBtn.getWidth() / 2f; lastY = loc[1] + sortBtn.getHeight() * 0.8f;
        final android.widget.PopupWindow[] ref = new android.widget.PopupWindow[1];
        showPopup(buildSortBox(ref), Ui.dp(250), Ui.dp(16) + Ui.dp(48) * 4 + Ui.dp(52), ref);
    }

    private LinearLayout buildSortBox(final android.widget.PopupWindow[] ref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        box.setBackground(round(Ui.dark ? Ui.card : Ui.surface, 18));
        String[] names = {Loc.s(R.string.title), Loc.s(R.string.artist), Loc.s(R.string.album), Loc.s(R.string.year)};
        int cur = Prefs.sortKey(ctx);
        boolean asc = Prefs.sortAsc(ctx);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            int sc = k == cur ? Ui.ACCENT : Ui.text;
            LinearLayout row = menuRow(new int[]{Ui.TITLE, Ui.PERSON, Ui.DISC, Ui.CALENDAR}[k], names[i], sc);
            TextView n = (TextView) row.getChildAt(1);
            if (k == cur) n.setTypeface(Typeface.DEFAULT_BOLD);
            if (k == cur) {
                TextView d = tv(13, Ui.ACCENT, false);
                d.setText(asc ? (k == 3 ? Loc.s(R.string.sort_oldest) : Loc.s(R.string.sort_asc)) : (k == 3 ? Loc.s(R.string.sort_newest) : Loc.s(R.string.sort_desc)));
                row.addView(d, new LinearLayout.LayoutParams(-2, -2));
            }
            row.setOnClickListener(v -> {
                android.content.SharedPreferences.Editor e = Prefs.sp(ctx).edit();
                if (k == Prefs.sortKey(ctx)) e.putBoolean("sortAsc", !Prefs.sortAsc(ctx));
                else { e.putInt("sortKey", k); e.putBoolean("sortAsc", k != 3); }
                e.apply();
                if (ref != null && ref[0] != null) ref[0].dismiss();
                resort();
            });
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView hint = tv(12, Ui.text2, false);
        hint.setText(Loc.s(R.string.sort_hint));
        hint.setSingleLine(false);
        hint.setPadding(Ui.dp(20), Ui.dp(4), Ui.dp(20), Ui.dp(6));
        box.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private void resort() {
        all = sorted(raw);
        buildAlbums();
        applyFilter();
    }

    private void showTimerDialog() { dialog(buildTimerBox()); }

    private LinearLayout buildTimerBox() {
        final PlayerService s = PlayerService.inst;
        LinearLayout box = dialogBox(Loc.s(R.string.sleep_timer));
        long rem = PlayerService.sleepRemaining();
        TextView info = tv(14, rem > 0 ? Ui.ACCENT : Ui.text2, false);
        info.setSingleLine(false);
        info.setText(rem > 0 ? Loc.f(R.string.sleep_after, Ui.fmt(rem)) : Loc.s(R.string.sleep_hint));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.topMargin = Ui.dp(8);
        box.addView(info, ip);
        final android.widget.NumberPicker np = new android.widget.NumberPicker(ctx);
        np.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        np.setMinValue(1);
        np.setMaxValue(60);
        np.setValue(15);
        np.setWrapSelectorWheel(false);
        np.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        np.setFormatter(v -> String.valueOf(v));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, Ui.dp(150));
        ep.topMargin = Ui.dp(8);
        box.addView(np, ep);
        LinearLayout chips = new LinearLayout(ctx);
        final int[] q = {15, 30, 45, 60};
        final TextView[] cs = new TextView[q.length];
        final Runnable mark = () -> {
            for (int i = 0; i < q.length; i++) {
                boolean on = np.getValue() == q[i];
                cs[i].setBackground(on ? round(Ui.ACCENT, 18) : round(Ui.card, 18));
                cs[i].setTextColor(on ? 0xFFFFFFFF : Ui.text);
            }
        };
        np.setOnValueChangedListener((p, o, n) -> mark.run());
        for (int i = 0; i < q.length; i++) {
            final int m = q[i];
            TextView c = tv(15, Ui.text, false);
            cs[i] = c;
            c.setText(String.valueOf(m));
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setBackground(round(Ui.card, 18));
            c.setOnClickListener(v -> { np.setValue(m); mark.run(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(40), 1f);
            if (i > 0) cp.setMarginStart(Ui.dp(8));
            chips.addView(c, cp);
        }
        mark.run();
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(-1, -2);
        chp.topMargin = Ui.dp(12);
        box.addView(chips, chp);
        LinearLayout btns = new LinearLayout(ctx);
        TextView start = button(Loc.s(R.string.start_timer), true);
        start.setOnClickListener(v -> {
            np.clearFocus();
            int m = np.getValue();
            PlayerService sv = PlayerService.inst;
            if (sv == null) { android.widget.Toast.makeText(ctx, Loc.s(R.string.play_first), android.widget.Toast.LENGTH_SHORT).show(); return; }
            sv.setSleep(m);
            dlg.dismiss();
            android.widget.Toast.makeText(ctx, Loc.plural(R.plurals.sleep_after_minutes, 0, m), android.widget.Toast.LENGTH_SHORT).show();
        });
        btns.addView(start, new LinearLayout.LayoutParams(0, Ui.dp(48), 1f));
        if (rem > 0) {
            TextView cancel = button(Loc.s(R.string.cancel_timer), false);
            cancel.setOnClickListener(v -> { if (s != null) s.cancelSleep(); dlg.dismiss(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(48), 1f);
            cp.setMarginStart(Ui.dp(10));
            btns.addView(cancel, cp);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(16);
        box.addView(btns, bp);
        return box;
    }

    /** Preview only: dialog content as a plain view. */
    void previewSelect(long id) { for (Track t : shown) if (t.id == id) { enterSelect(t); return; } }

    private FileInfo previewFileInfo() {
        FileInfo f = new FileInfo();
        f.album = "قرآن"; f.duration = "07:40"; f.track = "-"; f.disc = "1"; f.year = "2025"; f.genre = "-";
        f.type = "m4a"; f.size = "7.52 ميغابايت"; f.channels = "2"; f.bitrate = "128 كيلوبت/ث"; f.modified = "2025/10/12 18:30"; f.inLib = Loc.s(R.string.yes);
        f.path = "/storage/emulated/0/Music/آية الكرسي مكررة.m4a";
        return f;
    }

    private TagIo.Info previewInfo(boolean mp3) {
        TagIo.Info i = new TagIo.Info();
        i.mp3 = mp3; i.title = "سورة القيامة"; i.artist = "إسماعيل علي نوري"; i.year = "2020";
        i.lyrics = mp3 ? "اللهم اجعل القرآن ربيع قلوبنا\nونور صدورنا" : "";
        return i;
    }

    View previewBox(int kind) {
        LinearLayout b = kind == 1 ? buildTimerBox() : kind == 2 ? buildAddBox(new ArrayList<>(java.util.Collections.singletonList(1L)), false)
                : kind == 5 ? menuBox(new String[]{Loc.s(R.string.edit_tags), Loc.s(R.string.file_info), Loc.s(R.string.playback_speed), Loc.s(R.string.delete_from_queue), Loc.s(R.string.add_to_playlist), Loc.s(R.string.add_to_favorites)}, new Runnable[]{() -> {}, () -> {}, () -> {}, () -> {}, () -> {}, () -> {}}, null, null)
                : kind == 11 ? menuBox(new String[]{Loc.s(R.string.edit_tags), Loc.s(R.string.file_info), Loc.s(R.string.playback_speed), Loc.s(R.string.delete_from_queue), Loc.s(R.string.add_to_playlist), Loc.s(R.string.add_to_favorites)}, new Runnable[]{() -> {}, () -> {}, () -> {}, () -> {}, () -> {}, () -> {}}, null, null)
                : kind == 9 ? previewEqBox()
                : kind == 10 ? buildSpeedBox()
                : kind == 8 ? buildInfoBox(PlayerService.current(), previewFileInfo(), null)
                : kind == 6 || kind == 7 ? buildEditBox(PlayerService.current(), previewInfo(kind == 6))
                : kind == 4 ? buildFoldersBox() : kind == 3 ? menuBox(new String[]{Loc.s(R.string.select), Loc.s(R.string.add_to_favorites), Loc.s(R.string.add_to_queue), Loc.s(R.string.add_to_playlist), Loc.s(R.string.show_in_folder), Loc.s(R.string.delete_file)}, new Runnable[]{() -> {}, () -> {}, () -> {}, () -> {}, () -> {}, () -> {}}, new boolean[]{false, false, false, false, false, true}, null)
                : buildSortBox(null);
        b.setBackground(round(Ui.surface, 26));
        FrameLayout f = new FrameLayout(ctx);
        f.setBackgroundColor(Ui.dark ? 0xFF050507 : 0xFFB8B4B4);
        f.setPadding(Ui.dp(20), Ui.dp(60), Ui.dp(20), Ui.dp(60));
        if (kind == 11) { b.setBackground(round(Ui.surface, 18)); b.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); f.addView(b, new FrameLayout.LayoutParams(Math.max(Ui.dp(170), Math.min(b.getMeasuredWidth() + Ui.dp(8), menuWidth())), -2, Gravity.TOP | Gravity.START)); }
        else f.addView(b, new FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    // ---------- first-run intro (same structure as the Recorder app) ----------
    private static final int INTRO_PAGES = 4;

    private View introPageView(int icon, String title, String body) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.dp(24), 0, Ui.dp(24), Ui.dp(120));
        FrameLayout tile = new FrameLayout(ctx);
        tile.setBackground(round(Ui.dark ? 0x33FC4058 : 0x1AFC4058, 28));
        IconView iv = new IconView(ctx, icon, Ui.ACCENT);
        iv.pad = 0;
        iv.setClickable(false);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(Ui.dp(84), Ui.dp(84));
        ip.gravity = Gravity.CENTER;
        tile.addView(iv, ip);
        col.addView(tile, new LinearLayout.LayoutParams(Ui.dp(160), Ui.dp(160)));
        TextView t = tv(28, Ui.text, true);
        t.setSingleLine(false);
        t.setText(title);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Ui.dp(40);
        col.addView(t, tp);
        TextView b = tv(16, Ui.text2, false);
        b.setSingleLine(false);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        b.setLineSpacing(0, 1.35f);
        b.setText(body);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(16);
        col.addView(b, bp);
        return col;
    }

    private void buildIntro() {
        introPage = new FrameLayout(ctx);
        introPage.setBackgroundColor(Ui.bg);
        introPage.setClickable(true);
        introPage.setVisibility(GONE);
        introPage.setElevation(Ui.dp(30));
        FrameLayout center = new FrameLayout(ctx);
        int cw = Math.min(ctx.getResources().getDisplayMetrics().widthPixels, Ui.dp(520));
        introW = cw;
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(cw, -1);
        cp.gravity = Gravity.CENTER_HORIZONTAL;
        introPage.addView(center, cp);

        introSv = new HorizontalScrollView(ctx);
        introSv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int[] icons = {Ui.NOTE, Ui.PLAY, Ui.FOLDER, Ui.SELECT};
        int[] titles = {R.string.intro_t1, R.string.intro_t2, R.string.intro_t3, R.string.intro_t4};
        int[] bodies = {R.string.intro_b1, R.string.intro_b2, R.string.intro_b3, R.string.intro_b4};
        for (int i = 0; i < INTRO_PAGES; i++) row.addView(introPageView(icons[i], Loc.s(titles[i]), Loc.s(bodies[i])), new LinearLayout.LayoutParams(cw, -1));
        introSv.addView(row, new FrameLayout.LayoutParams(-2, -1));
        center.addView(introSv, new FrameLayout.LayoutParams(-1, -1));
        // keep the current page in view whenever the pager is laid out (first show, rotation)
        introSv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> scrollIntro(false));
        introSv.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) introSnap.postDelayed(this::snapIntro, 120);
            return false;
        });

        introSkip = tv(15, Ui.ACCENT, true);
        introSkip.setText(Loc.s(R.string.intro_skip));
        introSkip.setPadding(Ui.dp(20), Ui.dp(14), Ui.dp(20), Ui.dp(14));
        introSkip.setOnClickListener(v -> finishIntro(false));
        FrameLayout.LayoutParams sk = new FrameLayout.LayoutParams(-2, -2);
        sk.gravity = Gravity.TOP | Gravity.END;
        center.addView(introSkip, sk);

        LinearLayout bottom = new LinearLayout(ctx);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Ui.dp(24), 0, Ui.dp(24), Ui.dp(18));
        introDots = new LinearLayout(ctx);
        introDots.setGravity(Gravity.CENTER);
        for (int i = 0; i < INTRO_PAGES; i++) {
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(10), Ui.dp(10));
            if (i > 0) dp.setMarginStart(Ui.dp(8));
            introDots.addView(new View(ctx), dp);
        }
        bottom.addView(introDots, new LinearLayout.LayoutParams(-1, -2));
        introGo = button("", true);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, Ui.dp(52));
        gp.topMargin = Ui.dp(18);
        introGo.setOnClickListener(v -> {
            if (introIdx < INTRO_PAGES - 1) { introIdx++; scrollIntro(true); updateIntroChrome(); }
            else finishIntro(true);
        });
        bottom.addView(introGo, gp);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, -2);
        bp.gravity = Gravity.BOTTOM;
        center.addView(bottom, bp);
        addView(introPage, new LayoutParams(-1, -1));
        updateIntroChrome();
    }

    private void scrollIntro(boolean smooth) {
        int w = introW;
        // In an RTL layout the row starts at the right edge: page 0 is at max scroll.
        int x = Loc.rtl() ? (INTRO_PAGES - 1 - introIdx) * w : introIdx * w;
        if (smooth) introSv.smoothScrollTo(x, 0); else introSv.scrollTo(x, 0);
    }

    private void snapIntro() {
        int w = introW;
        int pos = Math.round((float) introSv.getScrollX() / w);
        introIdx = Math.max(0, Math.min(INTRO_PAGES - 1, Loc.rtl() ? INTRO_PAGES - 1 - pos : pos));
        scrollIntro(true);
        updateIntroChrome();
    }

    private void updateIntroChrome() {
        for (int i = 0; i < introDots.getChildCount(); i++) {
            View d = introDots.getChildAt(i);
            boolean cur = i == introIdx;
            d.setBackground(round(cur ? Ui.ACCENT : (Ui.dark ? 0x40FFFFFF : 0x33000000), 5));
            LinearLayout.LayoutParams dp = (LinearLayout.LayoutParams) d.getLayoutParams();
            dp.width = Ui.dp(cur ? 24 : 10);
            d.setLayoutParams(dp);
        }
        introGo.setText(introIdx == INTRO_PAGES - 1 ? Loc.s(R.string.allow_start) : Loc.s(R.string.intro_next));
        introSkip.setVisibility(introIdx == INTRO_PAGES - 1 ? INVISIBLE : VISIBLE);
    }

    void showIntroNow() {
        if (introPage == null) return;
        introIdx = Math.max(0, Math.min(INTRO_PAGES - 1, introStartPage));
        introPage.setVisibility(VISIBLE);
        introPage.setAlpha(1f);
        updateIntroChrome();
        scrollIntro(false);
        introSv.post(() -> scrollIntro(false));
    }

    void setIntroPage(int i) { introStartPage = i; }

    private void finishIntro(boolean askPermission) {
        Prefs.sp(ctx).edit().putBoolean("introDone", true).apply();
        introPage.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            introPage.setVisibility(GONE);
            introPage.setAlpha(1f);
        }).start();
        if (askPermission && host != null) host.askPermission();
    }

    // ---------- settings ----------
    private void buildSettings() {
        settingsPage = new LinearLayout(ctx);
        settingsPage.setOrientation(LinearLayout.VERTICAL);
        settingsPage.setBackgroundColor(Ui.bg);
        settingsPage.setClickable(true);
        settingsPage.setVisibility(INVISIBLE);
        settingsPage.setElevation(Ui.dp(24));
        FrameLayout top = new FrameLayout(ctx);
        IconView back = new IconView(ctx, Ui.BACK, Ui.text);
        back.pad = 0.22f;
        back.setContentDescription(Loc.s(R.string.back));
        back.setOnClickListener(v -> openSettings(false));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(48), Ui.dp(48));
        bl.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        top.addView(back, bl);
        TextView t = tv(19, Ui.text, true);
        t.setText(Loc.s(R.string.settings));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2);
        tl.gravity = Gravity.CENTER;
        top.addView(t, tl);
        settingsPage.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(56)));
        android.widget.ScrollView scr = new android.widget.ScrollView(ctx);
        scr.setVerticalScrollBarEnabled(false);
        LinearLayout sc = new LinearLayout(ctx);
        sc.setOrientation(LinearLayout.VERTICAL);
        scr.addView(sc, new FrameLayout.LayoutParams(-1, -2));
        settingsPage.addView(scr, new LinearLayout.LayoutParams(-1, 0, 1f));

        sc.addView(sectionTitle(Loc.s(R.string.appearance)));
        LinearLayout seg = new LinearLayout(ctx);
        String[] names = {Loc.s(R.string.auto), Loc.s(R.string.light), Loc.s(R.string.dark)};
        int cur = Prefs.theme(ctx);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView c = tv(15, k == cur ? 0xFFFFFFFF : Ui.text, k == cur);
            c.setText(names[i]);
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setBackground(round(k == cur ? Ui.ACCENT : Ui.card, 22));
            c.setOnClickListener(v -> {
                if (Prefs.theme(ctx) == k) return;
                Prefs.sp(ctx).edit().putInt("theme", k).apply();
                if (host != null) host.recreateUi();
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
            if (i > 0) cp.setMarginStart(Ui.dp(8));
            seg.addView(c, cp);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(10);
        sc.addView(seg, sp);
        TextView th = tv(12.5f, Ui.text2, false);
        th.setSingleLine(false);
        th.setText(Loc.s(R.string.theme_hint));
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(-1, -2);
        thp.topMargin = Ui.dp(8);
        sc.addView(th, thp);

        sc.addView(sectionTitle(Loc.s(R.string.language)));
        TextView lh = tv(12.5f, Ui.text2, false);
        lh.setSingleLine(false);
        lh.setText(Loc.s(R.string.language_sub));
        LinearLayout.LayoutParams lhp = new LinearLayout.LayoutParams(-1, -2);
        lhp.topMargin = Ui.dp(8);
        sc.addView(lh, lhp);
        LinearLayout lseg = new LinearLayout(ctx);
        String[] lnames = {Loc.s(R.string.auto), Loc.s(R.string.lang_ar), Loc.s(R.string.lang_en)};
        int lcur = Prefs.lang(ctx);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView c = tv(15, k == lcur ? 0xFFFFFFFF : Ui.text, k == lcur);
            c.setText(lnames[i]);
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setBackground(round(k == lcur ? Ui.ACCENT : Ui.card, 22));
            c.setOnClickListener(v -> {
                if (Prefs.lang(ctx) == k) return;
                Prefs.setLang(ctx, k);
                if (host != null) host.recreateUi();
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
            if (i > 0) cp.setMarginStart(Ui.dp(8));
            lseg.addView(c, cp);
        }
        LinearLayout.LayoutParams lsp = new LinearLayout.LayoutParams(-1, -2);
        lsp.topMargin = Ui.dp(10);
        sc.addView(lseg, lsp);

        sc.addView(sectionTitle(Loc.s(R.string.default_screen)));
        TextView hl0 = tv(16, Ui.text, false);
        hl0.setText(Loc.s(R.string.default_screen_sub));
        LinearLayout.LayoutParams hl0p = new LinearLayout.LayoutParams(-1, -2);
        hl0p.topMargin = Ui.dp(10);
        sc.addView(hl0, hl0p);
        LinearLayout hrow = chipRow(new String[]{Loc.s(R.string.tab_all), Loc.s(R.string.tab_artists), Loc.s(R.string.tab_albums), Loc.s(R.string.tab_playlists)}, Prefs.home(ctx), i -> Prefs.sp(ctx).edit().putInt("home", i).apply());
        LinearLayout.LayoutParams hrp = new LinearLayout.LayoutParams(-1, -2);
        hrp.topMargin = Ui.dp(10);
        sc.addView(hrow, hrp);

        sc.addView(sectionTitle(Loc.s(R.string.song_page)));
        LinearLayout brow = new LinearLayout(ctx);
        brow.setGravity(Gravity.CENTER_VERTICAL);
        brow.setBackground(round(Ui.card, 18));
        brow.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout bcol = new LinearLayout(ctx);
        bcol.setOrientation(LinearLayout.VERTICAL);
        TextView bt = tv(16, Ui.text, false);
        bt.setSingleLine(false);
        bt.setText(Loc.s(R.string.blur_cover));
        TextView bh = tv(12.5f, Ui.text2, false);
        bh.setSingleLine(false);
        bh.setText(Loc.s(R.string.blur_cover_sub));
        LinearLayout.LayoutParams bhp = new LinearLayout.LayoutParams(-1, -2);
        bhp.topMargin = Ui.dp(4);
        bcol.addView(bt);
        bcol.addView(bh, bhp);
        brow.addView(bcol, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Switch bsw = new android.widget.Switch(ctx);
        bsw.setChecked(Prefs.blurCover(ctx));
        int[][] bst = {{android.R.attr.state_checked}, {}};
        bsw.setThumbTintList(new android.content.res.ColorStateList(bst, new int[]{0xFFFFFFFF, Ui.dark ? 0xFFB0B0B8 : 0xFFFFFFFF}));
        bsw.setTrackTintList(new android.content.res.ColorStateList(bst, new int[]{Ui.ACCENT, Ui.dark ? 0xFF4A4A52 : 0xFFC9C5C5}));
        bsw.setOnCheckedChangeListener((v, on) -> { Prefs.sp(ctx).edit().putBoolean("blurCover", on).apply(); applyPlayerBg(); });
        brow.addView(bsw, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(-1, -2);
        brp.topMargin = Ui.dp(12);
        sc.addView(brow, brp);

        settingsContent = sc;
        sc.addView(sectionTitle(Loc.s(R.string.playback)));
        LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(-1, -2);
        s1.topMargin = Ui.dp(12);
        sc.addView(switchRow(Loc.s(R.string.skip_silence), Loc.s(R.string.skip_silence_sub), Prefs.skipSilence(ctx),
                on -> { Prefs.sp(ctx).edit().putBoolean("skipSil", on).apply(); PlayerService.settingsChanged(); }), s1);
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(-1, -2);
        s2.topMargin = Ui.dp(12);
        sc.addView(switchRow(Loc.s(R.string.remember_position), Loc.s(R.string.remember_position_sub), Prefs.resume(ctx),
                on -> Prefs.sp(ctx).edit().putBoolean("resume", on).apply()), s2);
        LinearLayout.LayoutParams s3 = new LinearLayout.LayoutParams(-1, -2);
        s3.topMargin = Ui.dp(12);
        sc.addView(actionRow(Loc.s(R.string.equalizer), Loc.s(R.string.eq_sub), this::showEqDialog), s3);

        sc.addView(sectionTitle(Loc.s(R.string.library)));
        TextView ml = tv(16, Ui.text, false);
        ml.setText(Loc.s(R.string.hide_shorter));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = Ui.dp(10);
        sc.addView(ml, mlp);
        final int[] mv = {0, 5, 15, 30, 60};
        LinearLayout mr = new LinearLayout(ctx);
        minChips = new TextView[mv.length];
        for (int i2 = 0; i2 < mv.length; i2++) {
            final int val = mv[i2];
            TextView c = tv(13.5f, Ui.text, false);
            c.setText(val == 0 ? Loc.s(R.string.off) : Loc.f(R.string.seconds_short, val));
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setOnClickListener(v -> { if (Prefs.minLen(ctx) == val) return; Prefs.sp(ctx).edit().putInt("minLen", val).apply(); styleMin(mv); if (host != null) host.reload(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(40), 1f);
            if (i2 > 0) cp.setMarginStart(Ui.dp(6));
            mr.addView(c, cp);
            minChips[i2] = c;
        }
        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(-1, -2);
        mrp.topMargin = Ui.dp(10);
        sc.addView(mr, mrp);
        styleMin(mv);
        TextView mh = tv(12.5f, Ui.text2, false);
        mh.setSingleLine(false);
        mh.setText(Loc.s(R.string.hide_shorter_sub));
        LinearLayout.LayoutParams mhp = new LinearLayout.LayoutParams(-1, -2);
        mhp.topMargin = Ui.dp(8);
        sc.addView(mh, mhp);

        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(Ui.card, 18));
        row.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView a = tv(16, Ui.text, false);
        a.setText(Loc.s(R.string.include_recordings));
        TextView b = tv(12.5f, Ui.text2, false);
        b.setSingleLine(false);
        b.setText(Loc.s(R.string.include_recordings_sub));
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(-1, -2);
        bp2.topMargin = Ui.dp(4);
        col.addView(a);
        col.addView(b, bp2);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Switch sw = new android.widget.Switch(ctx);
        sw.setChecked(Prefs.showAll(ctx));
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{0xFFFFFFFF, Ui.dark ? 0xFFB0B0B8 : 0xFFFFFFFF}));
        sw.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{Ui.ACCENT, Ui.dark ? 0xFF4A4A52 : 0xFFC9C5C5}));
        sw.setOnCheckedChangeListener((v, on) -> { Prefs.sp(ctx).edit().putBoolean("showAll", on).apply(); if (host != null) host.reload(); });
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = Ui.dp(14);
        sc.addView(row, rp);

        LinearLayout xr = new LinearLayout(ctx);
        xr.setGravity(Gravity.CENTER_VERTICAL);
        xr.setBackground(round(Ui.card, 18));
        xr.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout xc = new LinearLayout(ctx);
        xc.setOrientation(LinearLayout.VERTICAL);
        TextView xt = tv(16, Ui.text, false);
        xt.setText(Loc.s(R.string.excluded_folders));
        excSub = tv(12.5f, Ui.text2, false);
        excSub.setSingleLine(false);
        xc.addView(xt);
        LinearLayout.LayoutParams xsp = new LinearLayout.LayoutParams(-1, -2);
        xsp.topMargin = Ui.dp(4);
        xc.addView(excSub, xsp);
        xr.addView(xc, new LinearLayout.LayoutParams(0, -2, 1f));
        xr.setOnClickListener(v -> showFoldersDialog());
        LinearLayout.LayoutParams xrp = new LinearLayout.LayoutParams(-1, -2);
        xrp.topMargin = Ui.dp(12);
        sc.addView(xr, xrp);
        updateExcSub();

        sc.addView(sectionTitle(Loc.s(R.string.sleep_timer)));
        TextView fl = tv(16, Ui.text, false);
        fl.setText(Loc.s(R.string.fade_out));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.topMargin = Ui.dp(10);
        sc.addView(fl, flp);
        final int[] fv = {0, 3, 5, 10, 15, 30};
        LinearLayout fr = new LinearLayout(ctx);
        fadeChips = new TextView[fv.length];
        for (int i = 0; i < fv.length; i++) {
            final int val = fv[i];
            TextView c = tv(13.5f, Ui.text, false);
            c.setText(val == 0 ? Loc.s(R.string.off) : Loc.f(R.string.seconds_short, val));
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setOnClickListener(v -> { Prefs.sp(ctx).edit().putInt("fade", val).apply(); styleFade(fv); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(40), 1f);
            if (i > 0) cp.setMarginStart(Ui.dp(6));
            fr.addView(c, cp);
            fadeChips[i] = c;
        }
        LinearLayout.LayoutParams frp = new LinearLayout.LayoutParams(-1, -2);
        frp.topMargin = Ui.dp(10);
        sc.addView(fr, frp);
        styleFade(fv);
        TextView fh = tv(12.5f, Ui.text2, false);
        fh.setSingleLine(false);
        fh.setText(Loc.s(R.string.fade_out_sub));
        LinearLayout.LayoutParams fhp = new LinearLayout.LayoutParams(-1, -2);
        fhp.topMargin = Ui.dp(8);
        sc.addView(fh, fhp);

        sc.addView(sectionTitle(Loc.s(R.string.lists_and_favorites)));
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(-1, -2);
        b1.topMargin = Ui.dp(12);
        sc.addView(actionRow(Loc.s(R.string.export_lists), Loc.s(R.string.export_sub), this::doExport), b1);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(-1, -2);
        b2.topMargin = Ui.dp(12);
        sc.addView(actionRow(Loc.s(R.string.import_lists), Loc.s(R.string.import_sub), this::doImport), b2);

        sc.addView(sectionTitle(Loc.s(R.string.about_app)));
        TextView ab = tv(13.5f, Ui.text2, false);
        ab.setSingleLine(false);
        ab.setText(Loc.f(R.string.about_text, versionName()));
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(-1, -2);
        abp.topMargin = Ui.dp(10);
        sc.addView(ab, abp);
        LinearLayout.LayoutParams wsp = new LinearLayout.LayoutParams(-1, -2);
        wsp.topMargin = Ui.dp(12);
        sc.addView(actionRow(Loc.s(R.string.welcome_screen), Loc.s(R.string.welcome_screen_sub), () -> { openSettings(false); showIntroNow(); }), wsp);
        addView(settingsPage, new LayoutParams(contentWidth(), -1, Gravity.CENTER_HORIZONTAL));
        }

    private interface IntPick { void pick(int i); }

    /** A row of equal chips; the picked one is highlighted. */
    private LinearLayout chipRow(String[] labels, int cur0, IntPick cb) {
        LinearLayout row = new LinearLayout(ctx);
        final TextView[] cs = new TextView[labels.length];
        final int[] cur = {cur0};
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView c = tv(13.5f, Ui.text, false);
            c.setText(labels[i]);
            c.setGravity(Gravity.CENTER);
            c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            c.setSingleLine(true);
            c.setOnClickListener(v -> {
                cur[0] = k; cb.pick(k);
                for (int j = 0; j < cs.length; j++) styleChip(cs[j], j == k);
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(40), 1f);
            if (i > 0) cp.setMarginStart(Ui.dp(6));
            row.addView(c, cp);
            cs[i] = c;
            styleChip(c, i == cur0);
        }
        return row;
    }

    private void styleChip(TextView c, boolean on) {
        c.setTextColor(on ? 0xFFFFFFFF : Ui.text);
        c.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        c.setBackground(round(on ? Ui.ACCENT : Ui.card, 20));
    }

    // ---------- blurred cover background on the player page ----------
    private Bitmap playerArt;
    private FrameLayout lyricsBox;
    private ScrollView lyricsSv;
    private TextView lyricsTv;
    private boolean lyricsShown;
    private final java.util.HashMap<Long, String> lyricsCache = new java.util.HashMap<>();
    private LinearLayout settingsContent;

    /** Secondary text and icon color; stronger over the blurred cover. */
    private int sub() { return Ui.blurOn ? (Ui.dark ? 0xFFE2E2EA : 0xFF33333D) : Ui.text2; }
    private boolean forceBlur;

    /** Preview renders only. */
    void previewArt(Bitmap b) { forceBlur = true; bigArt.set(b, 1); playerArt = b; applyPlayerBg(); }

    private void applyPlayerBg() {
        if (player == null) return;
        boolean on = (forceBlur || Prefs.blurCover(ctx)) && playerArt != null;
        Ui.blurOn = on;
        if (on) { playerBlur = new BlurDrawable(playerArt, Ui.bg, 0); player.setBackground(playerBlur); }
        else { playerBlur = null; player.setBackgroundColor(Ui.bg); }
        syncBars();
        if (mini != null) {
            if (on) mini.setBackground(new BlurDrawable(playerArt, Ui.dark ? Ui.card : Ui.surface, Ui.dp(22)));
            else mini.setBackground(round(Ui.dark ? Ui.card : Ui.surface, 22));
            miniArtist.setTextColor(sub());
        }
        if (pArtist != null) { pArtist.setTextColor(sub()); tCur.setTextColor(sub()); tTot.setTextColor(sub()); }
        if (bHeart != null && PlayerService.current() != null) refresh();
        if (seek != null) seek.invalidate();
    }

    private BlurDrawable playerBlur;

    /** The system navigation strip takes the colour of the page behind it, so no white strip shows. */
    void syncBars() {
        if (!(ctx instanceof android.app.Activity)) return;
        int col = Ui.bg;
        if (playerOpen && Ui.blurOn && playerBlur != null) col = playerBlur.bottomColor();
        android.view.Window w = ((android.app.Activity) ctx).getWindow();
        w.setNavigationBarColor(col);
        w.setBackgroundDrawable(new ColorDrawable(col));
    }

    private static final class BlurDrawable extends android.graphics.drawable.Drawable {
        private final Bitmap blur;
        private final int scrim;
        private final int bottom;
        int bottomColor() { return bottom; }
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        private final float rad;
        BlurDrawable(Bitmap src, int bg, float rad) {
            this.rad = rad;
            int n = 40;
            Bitmap sm = Bitmap.createScaledBitmap(src, n, n, true);
            int[] px = new int[n * n];
            sm.getPixels(px, 0, n, 0, 0, n, n);
            for (int pass = 0; pass < 3; pass++) { px = boxBlur(px, n, true); px = boxBlur(px, n, false); }
            blur = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
            scrim = (bg & 0x00FFFFFF) | 0xB0000000;
            int r = 0, g = 0, b = 0;
            int x0 = n * 3 / 10, x1 = n * 7 / 10, cnt = x1 - x0;
            for (int x = x0; x < x1; x++) { int c = px[(n - 1) * n + x]; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; }
            r /= cnt; g /= cnt; b /= cnt;
            float a = 0xB0 / 255f;
            int br = Math.round(((bg >> 16) & 255) * a + r * (1 - a)), bgc = Math.round(((bg >> 8) & 255) * a + g * (1 - a)), bb = Math.round((bg & 255) * a + b * (1 - a));
            bottom = 0xFF000000 | (br << 16) | (bgc << 8) | bb;
        }
        private static int[] boxBlur(int[] in, int n, boolean horiz) {
            int[] out = new int[in.length];
            int rad = 2;
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                int a = 0, r = 0, g = 0, b = 0, cnt = 0;
                for (int d = -rad; d <= rad; d++) {
                    int xx = horiz ? Math.max(0, Math.min(n - 1, x + d)) : x;
                    int yy = horiz ? y : Math.max(0, Math.min(n - 1, y + d));
                    int c = in[yy * n + xx];
                    a += c >>> 24; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; cnt++;
                }
                out[y * n + x] = ((a / cnt) << 24) | ((r / cnt) << 16) | ((g / cnt) << 8) | (b / cnt);
            }
            return out;
        }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float sc = Math.max(b.width() / (float) blur.getWidth(), b.height() / (float) blur.getHeight());
            float w = blur.getWidth() * sc, h = blur.getHeight() * sc;
            float l = b.left + (b.width() - w) / 2f, t = b.top + (b.height() - h) / 2f;
            c.save();
            if (rad > 0) { android.graphics.Path cp = new android.graphics.Path(); cp.addRoundRect(new RectF(b), rad, rad, android.graphics.Path.Direction.CW); c.clipPath(cp); } else c.clipRect(b);
            c.drawBitmap(blur, null, new android.graphics.RectF(l, t, l + w, t + h), p);
            c.drawColor(scrim);
            c.restore();
        }
        @Override public void getOutline(android.graphics.Outline o) { o.setRoundRect(getBounds(), rad); }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    private TextView excSub;

    private void updateExcSub() {
        int n = Prefs.excluded(ctx).size();
        excSub.setText(n == 0 ? Loc.s(R.string.excluded_none) : Loc.f(R.string.excluded_count, n));
    }

    private void showFoldersDialog() { dialog(buildFoldersBox()); }

    private LinearLayout buildFoldersBox() {
        LinearLayout box = dialogBox(Loc.s(R.string.excluded_folders));
        TextView hint = tv(12.5f, Ui.text2, false);
        hint.setSingleLine(false);
        hint.setText(Loc.s(R.string.excluded_hint));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = Ui.dp(6);
        box.addView(hint, hp);
        final java.util.Set<String> sel = Prefs.excluded(ctx);
        java.util.TreeMap<String, Integer> fs = Library.folders(ctx);
        for (String e : sel) if (!fs.containsKey(e)) fs.put(e, 0);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout lst = new LinearLayout(ctx);
        lst.setOrientation(LinearLayout.VERTICAL);
        sv.addView(lst, new LayoutParams(-1, -2));
        if (fs.isEmpty()) {
            TextView em = tv(15, Ui.text2, false);
            em.setText(Loc.s(R.string.no_audio_folders));
            lst.addView(em, new LinearLayout.LayoutParams(-1, Ui.dp(52)));
        }
        for (java.util.Map.Entry<String, Integer> en : fs.entrySet()) {
            final String path = en.getKey();
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(pressBg());
            row.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
            CheckView cv = new CheckView(ctx);
            cv.set(sel.contains(path));
            row.addView(cv, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(28)));
            LinearLayout tc = new LinearLayout(ctx);
            tc.setOrientation(LinearLayout.VERTICAL);
            TextView nm = tv(15, Ui.text, false);
            String disp = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
            nm.setText(disp);
            nm.setSingleLine(false);
            nm.setTextDirection(TEXT_DIRECTION_LTR);
            nm.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
            tc.addView(nm);
            if (en.getValue() > 0) {
                TextView cn = tv(12, Ui.text2, false);
                cn.setText(Loc.plural(R.plurals.n_files, 0, en.getValue()));
                tc.addView(cn);
            }
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
            tp.setMarginStart(Ui.dp(12));
            row.addView(tc, tp);
            row.setOnClickListener(v -> { if (!sel.remove(path)) sel.add(path); cv.set(sel.contains(path)); });
            lst.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        int maxH = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.5f);
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(-1, -2);
        sp2.topMargin = Ui.dp(8);
        box.addView(new MaxHeight(ctx, sv, maxH), sp2);
        TextView ok = button(Loc.s(R.string.save), true);
        ok.setOnClickListener(v -> {
            Prefs.sp(ctx).edit().putStringSet("excluded", new java.util.HashSet<>(sel)).apply();
            dlg.dismiss();
            updateExcSub();
            if (host != null) host.reload();
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, Ui.dp(48));
        op.topMargin = Ui.dp(14);
        box.addView(ok, op);
        return box;
    }

    /** Wraps a view and limits its height. */
    private static final class MaxHeight extends FrameLayout {
        private final int max;
        MaxHeight(Context c, View v, int max) { super(c); this.max = max; addView(v, new LayoutParams(-1, -2)); }
        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    private void styleMin(int[] mv) {
        int cur = Prefs.minLen(ctx);
        for (int i = 0; i < mv.length; i++) {
            boolean on = mv[i] == cur;
            minChips[i].setTextColor(on ? 0xFFFFFFFF : Ui.text);
            minChips[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            minChips[i].setBackground(round(on ? Ui.ACCENT : Ui.card, 20));
        }
    }

    private void styleFade(int[] fv) {
        int cur = Prefs.fade(ctx);
        for (int i = 0; i < fv.length; i++) {
            boolean on = fv[i] == cur;
            fadeChips[i].setTextColor(on ? 0xFFFFFFFF : Ui.text);
            fadeChips[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            fadeChips[i].setBackground(round(on ? Ui.ACCENT : Ui.card, 20));
        }
    }


    private TextView sectionTitle(String s) {
        TextView t = tv(13.5f, Ui.ACCENT, true);
        t.setText(s);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Ui.dp(26);
        t.setLayoutParams(p);
        return t;
    }

    void openSettings(boolean open) {
        if (open == settingsOpen) return;
        settingsOpen = open;
        TimeInterpolator ip = new DecelerateInterpolator(1.6f);
        if (open) {
            hideKeyboard();
            settingsPage.setVisibility(VISIBLE);
            int dir = Loc.rtl() ? -1 : 1;
            settingsPage.setTranslationX(dir * Math.max(getWidth(), Ui.dp(400)));
            settingsPage.animate().translationX(0).setDuration(260).setInterpolator(ip).start();
        } else {
            settingsPage.animate().translationX((Loc.rtl() ? -1 : 1) * getWidth()).setDuration(200).setInterpolator(ip)
                    .withEndAction(() -> { if (!settingsOpen) settingsPage.setVisibility(INVISIBLE); }).start();
        }
    }

    void showSettingsNow() { settingsOpen = true; settingsPage.setVisibility(VISIBLE); settingsPage.setTranslationX(0); }
    boolean settingsOpen() { return settingsOpen; }

    // ---------- thumbnails ----------
    private void loadThumb(Track t, ArtView v) {
        Bitmap b = thumbs.get(t.id);
        if (b != null) { v.set(b == NONE ? null : b, t.id); return; }
        v.set(null, t.id);
        v.setTag(t.id);
        pool.execute(() -> {
            Bitmap r = ArtLoader.load(ctx, t, 160);
            thumbs.put(t.id, r == null ? NONE : r);
            h.post(() -> { if (v.getTag() != null && (Long) v.getTag() == t.id) v.set(r, t.id); });
        });
    }

    // ---------- list adapter ----------
    private final class SongAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return shown.get(i).id; }
        @Override public View getView(int i, View cv, ViewGroup parent) {
            Row r;
            if (cv == null) { r = new Row(ctx); } else r = (Row) cv;
            r.bind(shown.get(i));
            return r;
        }
    }

    private final class Row extends LinearLayout {
        final ArtView art; final TextView title, sub; final IconView playing, heart; final CheckView check;
        Row(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPaddingRelative(Ui.dp(12), Ui.dp(8), Ui.dp(16), Ui.dp(8));
            check = new CheckView(c);
            check.setVisibility(GONE);
            LayoutParams chp = new LayoutParams(Ui.dp(26), Ui.dp(26));
            chp.setMarginEnd(Ui.dp(12));
            addView(check, chp);
            art = new ArtView(c);
            addView(art, new LayoutParams(Ui.dp(54), Ui.dp(54)));
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(VERTICAL);
            title = tv(16, Ui.text, false);
            sub = tv(13, Ui.text2, false);
            LayoutParams sp = new LayoutParams(-1, -2);
            sp.topMargin = Ui.dp(4);
            col.addView(title);
            col.addView(sub, sp);
            LayoutParams cp = new LayoutParams(0, -2, 1f);
            cp.setMarginStart(Ui.dp(14));
            cp.setMarginEnd(Ui.dp(8));
            addView(col, cp);
            heart = new IconView(c, Ui.HEART_FILL, Ui.ACCENT);
            heart.setClickable(false);
            heart.pad = 0.18f;
            addView(heart, new LayoutParams(Ui.dp(24), Ui.dp(24)));
            playing = new IconView(c, Ui.NOTE, Ui.ACCENT);
            playing.setClickable(false);
            addView(playing, new LayoutParams(Ui.dp(26), Ui.dp(26)));
            setBackground(pressBg());
        }
        void bind(Track t) {
            title.setText(t.title);
            sub.setText(t.artist + "  \u2022  " + Ui.fmt(t.duration));
            Track cur = PlayerService.current();
            boolean on = cur != null && (mode == 4 ? cur == t : (cur.id == t.id && cur.uri.equals(t.uri)));
            title.setTextColor(on ? Ui.ACCENT : Ui.text);
            title.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            playing.setVisibility(on ? VISIBLE : GONE);
            heart.setVisibility(Store.isFav(t.id) ? VISIBLE : GONE);
            check.setVisibility(selectMode ? VISIBLE : GONE);
            boolean sel = selectMode && selected.contains(t.id);
            check.set(sel);
            if (sel) setBackground(new ColorDrawable(Ui.dark ? 0x30FC4058 : 0x1CFC4058)); else setBackground(pressBg());
            loadThumb(t, art);
        }
    }

    private android.graphics.drawable.StateListDrawable pressBg() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(Ui.dark ? 0x22FFFFFF : 0x14000000));
        s.addState(new int[]{}, new ColorDrawable(0));
        return s;
    }

    // ---------- mini player ----------
    private void buildMini() {
        mini = new LinearLayout(ctx);
        mini.setOrientation(LinearLayout.HORIZONTAL);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setBackground(round(Ui.dark ? Ui.card : Ui.surface, 22));
        mini.setElevation(Ui.dp(10));
        mini.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        miniArt = new ArtView(ctx);
        miniArt.radiusDp = 14;
        mini.addView(miniArt, new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        miniTitle = tv(15, Ui.text, true);
        miniArtist = tv(12.5f, Ui.text2, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(3);
        col.addView(miniTitle);
        col.addView(miniArtist, sp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.setMarginStart(Ui.dp(12));
        cp.setMarginEnd(Ui.dp(6));
        mini.addView(col, cp);
        miniPrev = new IconView(ctx, Ui.PREV, Ui.text);
        miniPrev.setContentDescription(Loc.s(R.string.previous));
        miniPrev.setOnClickListener(v -> skip(false));
        mini.addView(miniPrev, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(44)));
        miniPlay = new IconView(ctx, Ui.PLAY, 0xFFFFFFFF);
        miniPlay.fillColor = Ui.ACCENT;
        miniPlay.pad = 0.27f;
        miniPlay.setContentDescription(Loc.s(R.string.play_pause));
        miniPlay.setOnClickListener(v -> toggle());
        mini.addView(miniPlay, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        miniNext = new IconView(ctx, Ui.NEXT, Ui.text);
        miniNext.setContentDescription(Loc.s(R.string.next));
        miniNext.setOnClickListener(v -> skip(true));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(44));
        np.setMarginStart(Ui.dp(0));
        mini.addView(miniNext, np);
        mini.setOnClickListener(v -> openPlayer(true));
        mini.setVisibility(GONE);
        LayoutParams lp = new LayoutParams(contentWidth(), Ui.dp(68));
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.leftMargin = lp.rightMargin = Ui.dp(14);
        lp.bottomMargin = Ui.dp(14);
        addView(mini, lp);
    }

    // ---------- full player ----------
    private void buildPlayer() {
        player = new LinearLayout(ctx) {
            float dy0, dx0, startY; boolean drag, skip;
            final int slop = android.view.ViewConfiguration.get(ctx).getScaledTouchSlop();
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX(); dy0 = e.getRawY(); drag = false;
                        int[] loc = new int[2]; seek.getLocationOnScreen(loc);
                        skip = e.getRawY() > loc[1] - Ui.dp(24) && e.getRawY() < loc[1] + seek.getHeight() + Ui.dp(24);
                        if (lyricsShown && lyricsBox != null) {
                            int[] l2 = new int[2]; lyricsBox.getLocationOnScreen(l2);
                            if (e.getRawX() >= l2[0] && e.getRawX() <= l2[0] + lyricsBox.getWidth() && e.getRawY() >= l2[1] && e.getRawY() <= l2[1] + lyricsBox.getHeight()) skip = true;
                        }
                        break;
                    case android.view.MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - dy0, dx = e.getRawX() - dx0;
                        if (!skip && dy > slop && dy > Math.abs(dx) * 1.5f) { drag = true; startY = dy0; return true; }
                        break;
                }
                return false;
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                if (!drag) return super.onTouchEvent(e);
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_MOVE:
                        setTranslationY(Math.max(0, e.getRawY() - startY));
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        drag = false;
                        float t = getTranslationY();
                        if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && t > getHeight() * 0.22f) {
                            playerOpen = true; openPlayer(false); MusicScreen.this.refresh();
                        } else {
                            animate().translationY(0).setDuration(200).setInterpolator(new DecelerateInterpolator(1.6f)).start();
                        }
                        break;
                }
                return true;
            }
        };
        android.content.res.Configuration cfg = ctx.getResources().getConfiguration();
        twoPane = cfg.smallestScreenWidthDp >= 600 && cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        player.setOrientation(LinearLayout.VERTICAL);
        player.setBackgroundColor(Ui.bg);
        player.setClickable(true);
        player.setVisibility(INVISIBLE);
        player.setElevation(Ui.dp(20));

        FrameLayout top = new FrameLayout(ctx);
        IconView down = new IconView(ctx, Ui.DOWN, Ui.text);
        down.pad = 0.2f;
        down.setContentDescription(Loc.s(R.string.close_player));
        down.setOnClickListener(v -> openPlayer(false));
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(48), Ui.dp(48));
        dl.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        top.addView(down, dl);
        IconView queueBtn = new IconView(ctx, Ui.QUEUE, Ui.text);
        queueBtn.pad = 0.22f;
        queueBtn.setContentDescription(Loc.s(R.string.queue));
        queueBtn.setOnClickListener(v -> { openPlayer(false); setMode(4, null); });
        FrameLayout.LayoutParams qbl = new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(48));
        qbl.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        qbl.setMarginEnd(Ui.dp(44));
        top.addView(queueBtn, qbl);
        IconView dotsBtn = new IconView(ctx, Ui.MORE, Ui.text);
        dotsBtn.pad = 0.26f;
        dotsBtn.setContentDescription(Loc.s(R.string.more));
        dotsBtn.setOnClickListener(v -> {
            int[] loc = new int[2]; v.getLocationOnScreen(loc);
            lastX = loc[0] + v.getWidth() / 2f; lastY = loc[1] + v.getHeight() * 0.6f;
            showPlayerMenu();
        });
        FrameLayout.LayoutParams dbl = new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(48));
        dbl.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        top.addView(dotsBtn, dbl);
        timerBtn = new IconView(ctx, Ui.TIMER, Ui.text);
        timerBtn.pad = 0.22f;
        timerBtn.setContentDescription(Loc.s(R.string.sleep_timer));
        timerBtn.setOnClickListener(v -> showTimerDialog());
        FrameLayout.LayoutParams tbl = new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(48));
        tbl.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        tbl.setMarginEnd(Ui.dp(88));
        top.addView(timerBtn, tbl);
        timerTv = tv(13, Ui.ACCENT, true);
        timerTv.setVisibility(GONE);
        FrameLayout.LayoutParams ttl = new FrameLayout.LayoutParams(-2, -2);
        ttl.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        ttl.setMarginEnd(Ui.dp(130));
        top.addView(timerTv, ttl);
        TextView hd = tv(14, Ui.text2, true);
        pHead = hd;
        hd.setText(Loc.s(R.string.now_playing));
        hd.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2);
        hl.gravity = Gravity.CENTER;
        top.addView(hd, hl);
        player.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(52)));

        FrameLayout artHolder = new FrameLayout(ctx);
        bigArt = new ArtView(ctx);
        bigArt.radiusDp = 28;
        bigArt.setElevation(Ui.dp(8));
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(Ui.dp(300), Ui.dp(300));
        al.gravity = Gravity.CENTER;
        artHolder.addView(bigArt, al);
        lyricsSv = new ScrollView(ctx);
        lyricsSv.setVerticalScrollBarEnabled(false);
        lyricsSv.setFillViewport(true);
        lyricsTv = tv(19, Ui.text, false);
        lyricsTv.setSingleLine(false);
        lyricsTv.setLineSpacing(0, 1.4f);
        lyricsTv.setGravity(Gravity.CENTER);
        lyricsTv.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        lyricsTv.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(18));
        lyricsTv.setOnClickListener(v -> toggleLyrics());
        lyricsSv.addView(lyricsTv, new FrameLayout.LayoutParams(-1, -2));
        lyricsBox = new FrameLayout(ctx);
        lyricsBox.setBackground(round(Ui.dark ? 0xFC1C1C21 : 0xFCFFFFFF, 26));
        lyricsBox.setElevation(Ui.dp(14));
        lyricsBox.setVisibility(GONE);
        lyricsBox.setOnClickListener(v -> toggleLyrics());
        lyricsBox.addView(lyricsSv, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams lbp = new FrameLayout.LayoutParams(-1, -1);
        lbp.setMargins(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        artHolder.addView(lyricsBox, lbp);
        bigArt.setOnClickListener(v -> toggleLyrics());
        artHolder.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            int s = Math.min(r - l, b - t) - Ui.dp(16);
            s = Math.max(Ui.dp(120), s);
            if (tablet()) s = Math.min(s, Ui.dp(420));
            if (bigArt.getLayoutParams().width != s) {
                bigArt.getLayoutParams().width = s; bigArt.getLayoutParams().height = s; bigArt.requestLayout();
            }
        });

        LinearLayout controls = new LinearLayout(ctx);
        controls.setOrientation(LinearLayout.VERTICAL);

        pTitle = tv(24, Ui.text, true);
        pTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        pTitle.setMarqueeRepeatLimit(-1);
        pTitle.setSelected(true);
        pArtist = tv(16, sub(), false);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = Ui.dp(8);
        LinearLayout tr = new LinearLayout(ctx);
        tr.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tcol = new LinearLayout(ctx);
        tcol.setOrientation(LinearLayout.VERTICAL);
        tcol.addView(pTitle, new LinearLayout.LayoutParams(-1, -2));
        tcol.addView(pArtist, ap);
        bHeart = new IconView(ctx, Ui.HEART, sub());
        bHeart.pad = 0.2f;
        bHeart.setContentDescription(Loc.s(R.string.tab_favorites));
        bHeart.setOnClickListener(v -> {
            Track ct = PlayerService.current();
            if (ct == null) return;
            Store.toggleFav(ct.id);
            applyFilter();
            refresh();
        });
        LinearLayout.LayoutParams hp2 = new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44));
        hp2.gravity = Gravity.END;
        hp2.setMarginEnd(Ui.dp(-10));
        tr.addView(bHeart, hp2);
        tr.addView(tcol, new LinearLayout.LayoutParams(-1, -2));
        controls.addView(tr, new LinearLayout.LayoutParams(-1, -2));

        seek = new SeekView(ctx);
        seek.cb = f -> {
            PlayerService s = PlayerService.inst;
            if (s != null) s.seekTo((int) (f * s.duration()));
        };
        LinearLayout.LayoutParams sk = new LinearLayout.LayoutParams(-1, Ui.dp(40));
        sk.topMargin = Ui.dp(18);
        controls.addView(seek, sk);
        LinearLayout times = new LinearLayout(ctx);
        times.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        tCur = tv(12.5f, sub(), false);
        tTot = tv(12.5f, sub(), false);
        tTot.setTextAlignment(TEXT_ALIGNMENT_VIEW_END);
        times.setGravity(Gravity.TOP);
        times.addView(tCur, new LinearLayout.LayoutParams(0, -2, 1f));
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            final int d = sgn;
            LinearLayout sk10 = new LinearLayout(ctx);
            sk10.setOrientation(LinearLayout.VERTICAL);
            sk10.setGravity(Gravity.CENTER_HORIZONTAL);
            sk10.setClickable(true);
            sk10.setContentDescription(d < 0 ? Loc.s(R.string.back_10) : Loc.s(R.string.forward_10));
            sk10.setOnClickListener(v -> { PlayerService s = PlayerService.inst; if (s != null) { s.seekBy(d * 10000); updateProgress(); } });
            IconView ic = new IconView(ctx, d < 0 ? Ui.SKIP_BACK : Ui.SKIP_FWD, Ui.text);
            ic.pad = 0.14f;
            ic.setClickable(false);
            sk10.addView(ic, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(36)));
            LinearLayout lb = new LinearLayout(ctx);
            lb.setLayoutDirection(LAYOUT_DIRECTION_LTR);
            lb.setGravity(Gravity.CENTER);
            String[] parts = {d < 0 ? "-" : "+", "10"};
            for (String pt : parts) {
                TextView pv = tv(12, sub(), true);
                pv.setText(pt);
                lb.addView(pv, new LinearLayout.LayoutParams(-2, -2));
            }
            sk10.addView(lb, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams skp = new LinearLayout.LayoutParams(Ui.dp(52), -2);
            if (d > 0) skp.setMarginStart(Ui.dp(10));
            times.addView(sk10, skp);
        }
        times.addView(tTot, new LinearLayout.LayoutParams(0, -2, 1f));
        controls.addView(times, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ctl = new LinearLayout(ctx);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        bShuffle = new IconView(ctx, Ui.SHUFFLE, sub());
        bShuffle.thin = true;
        bShuffle.setContentDescription(Loc.s(R.string.shuffle));
        bShuffle.setOnClickListener(v -> { PlayerService.shuffle = !PlayerService.shuffle; PlayerService.notifyAllListeners(); refresh(); });
        bPrev = new IconView(ctx, Ui.PREV, Ui.text);
        bPrev.thin = true;
        bPrev.setContentDescription(Loc.s(R.string.previous));
        bPrev.pad = 0.18f;
        bPrev.setOnClickListener(v -> skip(false));
        bPlay = new IconView(ctx, Ui.PLAY, 0xFFFFFFFF);
        bPlay.fillColor = Ui.ACCENT;
        bPlay.pad = 0.3f;
        bPlay.setContentDescription(Loc.s(R.string.play_pause));
        bPlay.setOnClickListener(v -> toggle());
        bNext = new IconView(ctx, Ui.NEXT, Ui.text);
        bNext.thin = true;
        bNext.setContentDescription(Loc.s(R.string.next));
        bNext.pad = 0.18f;
        bNext.setOnClickListener(v -> skip(true));
        bRepeat = new IconView(ctx, Ui.REPEAT, sub());
        bRepeat.thin = true;
        bRepeat.setContentDescription(Loc.s(R.string.repeat));
        bRepeat.setOnClickListener(v -> { PlayerService.repeat = (PlayerService.repeat + 1) % 3; refresh(); });
        ctl.addView(bShuffle, new LinearLayout.LayoutParams(0, Ui.dp(52), 1f));
        ctl.addView(bPrev, new LinearLayout.LayoutParams(0, Ui.dp(60), 1f));
        ctl.addView(bPlay, new LinearLayout.LayoutParams(Ui.dp(76), Ui.dp(76)));
        ctl.addView(bNext, new LinearLayout.LayoutParams(0, Ui.dp(60), 1f));
        ctl.addView(bRepeat, new LinearLayout.LayoutParams(0, Ui.dp(52), 1f));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Ui.dp(80));
        cl.topMargin = Ui.dp(14);
        controls.addView(ctl, cl);

        if (twoPane) {
            // Tablet landscape: art pane beside the controls column.
            LinearLayout panes = new LinearLayout(ctx);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout right = new LinearLayout(ctx);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.CENTER_VERTICAL);
            right.setPaddingRelative(Ui.dp(28), 0, 0, 0);
            right.addView(controls, new LinearLayout.LayoutParams(-1, -2));
            panes.addView(artHolder, new LinearLayout.LayoutParams(0, -1, 1f));
            panes.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
            player.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            player.addView(artHolder, new LinearLayout.LayoutParams(-1, 0, 1f));
            player.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        }
        addView(player, new LayoutParams(-1, -1));
    }

    void openPlayer(boolean open) {
        if (open == playerOpen) return;
        if (open && PlayerService.current() == null) return;
        playerOpen = open;
        syncBars();
        if (open) hideKeyboard();
        TimeInterpolator ip = new DecelerateInterpolator(1.6f);
        if (open) {
            player.setVisibility(VISIBLE);
            player.setTranslationY(getHeight() > 0 ? getHeight() : Ui.dp(800));
            player.animate().translationY(0).setDuration(280).setInterpolator(ip).start();
            refresh();
        } else {
            player.animate().translationY(getHeight()).setDuration(220).setInterpolator(ip)
                    .withEndAction(() -> { if (!playerOpen) player.setVisibility(INVISIBLE); }).start();
        }
    }

    /** Preview/testing: show the player instantly without animation. */
    void showPlayerNow() {
        if (PlayerService.current() == null) return;
        playerOpen = true;
        syncBars();
        player.setVisibility(VISIBLE);
        player.setTranslationY(0);
        refresh();
    }

    boolean playerOpen() { return playerOpen; }

    // ---------- control ----------
    private void toggle() {
        PlayerService s = PlayerService.inst;
        if (s == null) { if (PlayerService.current() != null) PlayerService.start(ctx, PlayerService.queue, PlayerService.index); return; }
        if (PlayerService.playing) s.pause(); else s.play();
    }

    private void skip(boolean forward) {
        PlayerService s = PlayerService.inst;
        if (s == null) return;
        if (forward) s.next(true); else s.prev();
    }

    // ---------- state ----------
    @Override public void onChanged() { refresh(); }

    void refresh() {
        Track t = PlayerService.current();
        boolean has = t != null;
        boolean wasShown = mini.getVisibility() == VISIBLE;
        mini.setVisibility(has && !playerOpen ? VISIBLE : (has ? INVISIBLE : GONE));
        if (!wasShown && mini.getVisibility() == VISIBLE) {
            mini.setAlpha(0f);
            mini.setTranslationY(Ui.dp(40));
            mini.animate().alpha(1f).translationY(0).setDuration(240).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
        if (!has) return;
        if (t.id != lastTrackId) {
            lastTrackId = t.id;
            hideLyrics(false);
            miniTitle.setText(t.title);
            miniArtist.setText(t.artist);
            pTitle.setText(t.title);
            pArtist.setText(t.artist);
            tTot.setText(Ui.fmt(t.duration));
            loadThumb(t, miniArt);
            bigArt.set(thumbs.get(t.id) == NONE ? null : thumbs.get(t.id), t.id);
            playerArt = thumbs.get(t.id) == NONE ? null : thumbs.get(t.id);
            applyPlayerBg();
            final long id = t.id;
            pool.execute(() -> {
                Bitmap b = ArtLoader.load(ctx, t, 768);
                h.post(() -> { if (lastTrackId == id) { bigArt.set(b, id); if (b != null) { playerArt = b; applyPlayerBg(); } } });
            });
            adapter.notifyDataSetChanged();
            if (mode == 4) applyFilter();
            bigArt.setAlpha(0.15f);
            bigArt.animate().alpha(1f).setDuration(220).start();
        }
        bigArt.setCircle(!PlayerService.playing);
        int pt = PlayerService.playing ? Ui.PAUSE : Ui.PLAY;
        miniPlay.set(pt, 0xFFFFFFFF);
        bPlay.set(pt, 0xFFFFFFFF);
        boolean fv = Store.isFav(t.id);
        bHeart.set(fv ? Ui.HEART_FILL : Ui.HEART, fv ? Ui.ACCENT : sub());
        bShuffle.set(Ui.SHUFFLE, PlayerService.shuffle ? Ui.ACCENT : sub());
        bRepeat.set(PlayerService.repeat == 2 ? Ui.REPEAT_ONE : Ui.REPEAT, PlayerService.repeat == 0 ? sub() : Ui.ACCENT);
        updateProgress();
    }

    private void updateProgress() {
        PlayerService s = PlayerService.inst;
        Track t = PlayerService.current();
        if (t == null) return;
        int pos = s == null ? 0 : s.position();
        int dur = s == null ? (int) t.duration : s.duration();
        if (!seek.touching) seek.progress = dur > 0 ? Math.min(1f, pos / (float) dur) : 0f;
        seek.invalidate();
        long rem = PlayerService.sleepRemaining();
        timerTv.setVisibility(rem > 0 ? VISIBLE : GONE);
        if (pHead != null) pHead.setVisibility(rem > 0 ? INVISIBLE : VISIBLE);
        if (rem > 0) timerTv.setText(Ui.fmt(rem));
        timerBtn.set(Ui.TIMER, rem > 0 ? Ui.ACCENT : Ui.text);
        tCur.setText(Ui.fmt(pos));
        tTot.setText(Ui.fmt(dur));
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (playerOpen && (PlayerService.playing || PlayerService.sleepRemaining() > 0)) updateProgress();
            h.postDelayed(this, 500);
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        PlayerService.listeners.add(this);
        h.post(ticker);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        PlayerService.listeners.remove(this);
        h.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }
}
