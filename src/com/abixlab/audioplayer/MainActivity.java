package com.abixlab.audioplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    // themes: {background, glass surface, accent, primary text, muted text}
    // Existing theme indexes are preserved so saved user preferences remain valid.
    private static final int[][] THEMES = {
        {0xFFF3F0E9, 0xFFFFFCF6, 0xFFB8793D, 0xFF27231E, 0xFF777168}, // Pearl
        {0xFF111310, 0xFF1B1F1A, 0xFFB8CF8A, 0xFFF3F4EE, 0xFFA3AA9B}, // Olive Glass
        {0xFF111214, 0xFF1C1E21, 0xFFD8B779, 0xFFF2F0EA, 0xFFA7A39A}, // Graphite
        {0xFF10191B, 0xFF1A2729, 0xFF77C6B5, 0xFFEAF4F1, 0xFF9EB5B0}, // Deep Teal
        {0xFF111A16, 0xFF1A2820, 0xFF95C6A3, 0xFFEAF4EC, 0xFF9FB6A5}, // Sage
        {0xFF1A1311, 0xFF2A1D19, 0xFFE99670, 0xFFFFF1EA, 0xFFC0A59B}, // Ember
        {0xFF000000, 0xFF0C0D0E, 0xFFE4C58A, 0xFFF6F3EC, 0xFF93918B}, // AMOLED
    };
    private static final String[] THEME_NAMES = {"Pearl", "Olive Glass", "Graphite", "Deep Teal", "Sage", "Ember", "AMOLED"};
    private static final String[] FONT_NAMES = {"Modern", "Serif", "Mono", "Compact", "Casual"};

    // Warm metallic and botanical gradients keep the interface away from a generic blue look.
    private static final int[] GRAD_BLUE = {0xFFE8C58A, 0xFFB8793D};
    private static final int[] GRAD_TEAL = {0xFFA5CFAE, 0xFF547D65};
    private static final int[] GRAD_VIOLET = {0xFFF0B38F, 0xFFB86547};
    private static final int[] GRAD_BAR = {0xFFF2D3A0, 0xFFC28A52, 0xFF6F8D74};

    private SharedPreferences sp;
    private int themeIdx = 0;
    private int currentPage = 0;

    private LinearLayout root;
    private final LinearLayout[] pages = new LinearLayout[5];
    private final ImageView[] navIcons = new ImageView[5];
    private final TextView[] navLabels = new TextView[5];
    private static final int[] NAV_ICON_RES = {R.drawable.ic_home, R.drawable.ic_disc, R.drawable.ic_video, R.drawable.ic_list, R.drawable.ic_tune};
    private static final String[] NAV_NAMES = {"Home", "Decks", "Video", "Lists", "Settings"};

    private final List<View> cardViews = new ArrayList<>();
    private final List<TextView> textViews = new ArrayList<>();
    private final List<TextView> mutedViews = new ArrayList<>();
    private final List<TextView> headingViews = new ArrayList<>();
    private final List<Button> accentBtns = new ArrayList<>();
    private final List<Button> plainBtns = new ArrayList<>();
    private final List<SeekBar> seekBars = new ArrayList<>();
    private final Map<ImageButton, int[]> tintMap = new HashMap<>(); // btn -> {resId, role 0 text / 1 muted / 2 accent}
    private final List<View> dividerViews = new ArrayList<>();
    private final Map<ImageView, int[]> accentTileMap = new HashMap<>(); // view -> {resId, radiusDp}
    private final List<Switch> switches = new ArrayList<>();
    private final List<ListView> listViews = new ArrayList<>();
    private LinearLayout navBar;
    private final View[] navPills = new View[5];
    private ScrollView scrollView;
    private Button autoBtn;

    // decks UI
    private final TextView[] deckTitle = new TextView[2];
    private final TextView[] deckArtist = new TextView[2];
    private final TextView[] deckStatus = new TextView[2];
    private final ImageButton[] deckPlay = new ImageButton[2];
    private final ImageButton[] deckShuffle = new ImageButton[2];
    private final ImageButton[] deckRepeat = new ImageButton[2];
    private final SeekBar[] deckSeek = new SeekBar[2];
    private final TextView[] deckTimeCur = new TextView[2];
    private final TextView[] deckTimeTot = new TextView[2];
    private final ImageView[] deckArt = new ImageView[2];
    private final String[] lastArtUri = new String[2];
    private final Map<String, Bitmap> artCache = new HashMap<>();
    private final boolean[] dragging = new boolean[2];
    private int libraryTarget = 0;
    private Button targetBtn;
    private TextView sleepStatus;
    private TextView libraryCountLabel;
    private EditText searchBox;

    // home UI
    private final TextView[] homeDeckTitle = new TextView[2];
    private final TextView[] homeDeckArtist = new TextView[2];
    private final ImageButton[] homeDeckPlay = new ImageButton[2];
    private final List<String> homeRecentLine1 = new ArrayList<>();
    private final List<String> homeRecentLine2 = new ArrayList<>();
    private final List<String> homeRecentFull = new ArrayList<>();
    private final List<Uri> homeRecentUris = new ArrayList<>();
    private ArrayAdapter<String> homeRecentAdapter;
    private final List<String> homeFavLine1 = new ArrayList<>();
    private final List<String> homeFavLine2 = new ArrayList<>();
    private final List<String> homeFavFull = new ArrayList<>();
    private final List<Uri> homeFavUris = new ArrayList<>();
    private ArrayAdapter<String> homeFavAdapter;

    // library
    private final List<String> allTitles = new ArrayList<>();
    private final List<String> allArtists = new ArrayList<>();
    private final List<String> allDurations = new ArrayList<>();
    private final List<Uri> allUris = new ArrayList<>();
    private final List<String> shownTitles = new ArrayList<>();
    private final List<String> shownArtists = new ArrayList<>();
    private final List<String> shownDurations = new ArrayList<>();
    private final List<Uri> shownUris = new ArrayList<>();
    private ArrayAdapter<String> songAdapter;

    // lists page
    private final List<String> favLine1 = new ArrayList<>();
    private final List<String> favLine2 = new ArrayList<>();
    private final List<String> favFull = new ArrayList<>();
    private final List<Uri> favUris = new ArrayList<>();
    private ArrayAdapter<String> favAdapter;
    private final List<String> recentLine1 = new ArrayList<>();
    private final List<String> recentLine2 = new ArrayList<>();
    private final List<String> recentFull = new ArrayList<>();
    private final List<Uri> recentUris = new ArrayList<>();
    private ArrayAdapter<String> recentAdapter;
    private final List<String> playlistNames = new ArrayList<>();
    private ArrayAdapter<String> playlistAdapter;
    private final List<String> plSongLine1 = new ArrayList<>();
    private final List<String> plSongLine2 = new ArrayList<>();
    private final List<String> plSongFull = new ArrayList<>();
    private final List<Uri> plSongUris = new ArrayList<>();
    private ArrayAdapter<String> plSongAdapter;
    private String selectedPlaylist = null;
    private TextView plSongsHeader;

    // video
    private VideoView videoView;
    private Uri videoUri;
    private String videoName = "";
    private TextView videoTitleLabel;
    private ImageButton videoPlayBtn;
    private SeekBar videoSeek;
    private TextView videoTimeCur, videoTimeTot;
    private boolean videoDragging = false;
    private boolean videoPlaying = false;

    // settings
    private final List<View> swatchViews = new ArrayList<>();
    private final List<Button> fontChips = new ArrayList<>();
    private TextView bassValue, eqBassValue, eqMidValue, eqTrebleValue;

    private final Handler poller = new Handler();
    private boolean pushedStateToService = false;

    // ---------- helpers ----------

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private int[] theme() { return THEMES[themeIdx]; }

    private int alpha(int color, int a) {
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    private int blend(int a, int b, float ratio) {
        return Color.rgb(
            (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * ratio),
            (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * ratio),
            (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * ratio));
    }

    private double luma(int c) {
        return 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c);
    }

    private boolean isLight() { return luma(theme()[0]) > 150; }

    private int fontIdx() { return sp == null ? 0 : sp.getInt("font", 0); }

    // font families: 0 Modern, 1 Serif, 2 Mono, 3 Compact, 4 Casual
    private Typeface bodyFace(int f) {
        switch (f) {
            case 1: return Typeface.SERIF;
            case 2: return Typeface.MONOSPACE;
            case 3: return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
            case 4: return Typeface.create("casual", Typeface.NORMAL);
            default: return Typeface.create("sans-serif", Typeface.NORMAL);
        }
    }

    private Typeface mediumFace(int f) {
        return f == 0 ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : bodyFace(f);
    }

    private Typeface headFace(int f) {
        switch (f) {
            case 1: return Typeface.create(Typeface.SERIF, Typeface.BOLD);
            case 2: return Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            case 3: return Typeface.create("sans-serif-condensed", Typeface.BOLD);
            case 4: return Typeface.create("casual", Typeface.BOLD);
            default: return Typeface.create("sans-serif-medium", Typeface.BOLD);
        }
    }

    private TextView makeText(String s, float size, boolean muted) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setLineSpacing(0f, 1.1f);
        (muted ? mutedViews : textViews).add(t);
        return t;
    }

    private TextView makeLabel(String s) {
        TextView t = makeText(s, 10.5f, true);
        t.setLetterSpacing(0.12f);
        return t;
    }

    private TextView makeHeading(String s, float size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        headingViews.add(t);
        textViews.add(t);
        return t;
    }

    private Button baseBtn(String s, float size) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(size);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        return b;
    }

    private Button makeBtn(String s, boolean accent) {
        Button b = baseBtn(s, 13);
        b.setMinHeight(dp(44));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        (accent ? accentBtns : plainBtns).add(b);
        textViews.add(b);
        return b;
    }

    private Button makeChip(String s) {
        Button b = baseBtn(s, 12);
        b.setMinHeight(dp(38));
        b.setPadding(dp(6), dp(6), dp(6), dp(6));
        plainBtns.add(b);
        textViews.add(b);
        return b;
    }

    private ImageButton iconBtn(int res, int sizeDp, int role) {
        ImageButton b = new ImageButton(this);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setPadding(dp(9), dp(9), dp(9), dp(9));
        b.setBackground(new RippleDrawable(
            ColorStateList.valueOf(alpha(theme()[2], 55)),
            roundedBg(alpha(theme()[2], 20), 15), null));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription("Player control");
        tintMap.put(b, new int[]{res, role});
        return b;
    }

    // icon on a soft rounded accent tile (re-tinted on every theme change)
    private ImageView accentTile(int res, int sizeDp, int padDp) {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        iv.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable d = getDrawable(res).mutate();
        d.setTint(theme()[2]);
        iv.setImageDrawable(d);
        accentTileMap.put(iv, new int[]{res, Math.max(8, sizeDp / 3)});
        return iv;
    }

    private ImageButton circlePlayBtn(int[] gradColors, int sizeDp) {
        ImageButton b = new ImageButton(this);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setPadding(dp(sizeDp / 4), dp(sizeDp / 4), dp(sizeDp / 4), dp(sizeDp / 4));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, gradColors);
        g.setShape(GradientDrawable.OVAL);
        b.setBackground(g);
        b.setImageResource(R.drawable.ic_play);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setElevation(dp(6));
        return b;
    }

    private GradientDrawable roundedBg(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable cardBg(int color, int radiusDp) {
        boolean light = isLight();
        int top = blend(color, Color.WHITE, light ? 0.17f : 0.085f);
        int bottom = blend(color, theme()[0], light ? 0.035f : 0.18f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{alpha(top, light ? 246 : 228), alpha(bottom, light ? 238 : 216)});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), alpha(Color.WHITE, light ? 185 : 58));
        return g;
    }

    private void stylePill(TextView tv, int color) {
        tv.setTextColor(color);
        tv.setBackground(roundedBg(alpha(color, 36), 20));
        tv.setPadding(dp(12), dp(4), dp(12), dp(4));
    }

    private String greetingText() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 5) return "Good night";
        if (h < 12) return "Good morning";
        if (h < 17) return "Good afternoon";
        if (h < 22) return "Good evening";
        return "Good night";
    }

    private AlertDialog.Builder dlg() {
        return new AlertDialog.Builder(this,
            isLight() ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK);
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        c.setLayoutParams(lp);
        cardViews.add(c);
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout sectionHeader(int iconRes, String title) {
        LinearLayout r = row();
        r.addView(accentTile(iconRes, 32, 7));
        TextView t = makeHeading(title, 16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(10), 0, 0, 0);
        r.addView(t, lp);
        r.setPadding(0, 0, 0, dp(8));
        return r;
    }

    private LinearLayout pageHeader(int iconRes, String title) {
        LinearLayout h = sectionHeader(iconRes, title);
        h.setPadding(dp(4), dp(14), dp(4), dp(2));
        return h;
    }

    private View divider() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        dividerViews.add(v);
        return v;
    }

    private SeekBar makeSeek(int max, int progress) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        seekBars.add(sb);
        return sb;
    }

    private boolean isPlaceholder(String s) {
        return s == null || s.startsWith("(") || s.startsWith("No music found") || s.startsWith("No songs match");
    }

    private ArrayAdapter<String> makeAdapter2(final List<String> line1, final List<String> line2) {
        return makeRowAdapter(line1, line2, R.drawable.ic_music);
    }

    private ArrayAdapter<String> makeAdapter1(List<String> items) {
        return makeRowAdapter(items, null, R.drawable.ic_list);
    }

    // modern list row: rounded icon tile + title + subtitle
    private ArrayAdapter<String> makeRowAdapter(final List<String> line1, final List<String> line2, final int iconRes) {
        return new ArrayAdapter<String>(this, 0, line1) {
            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                LinearLayout r;
                if (cv != null && cv.getTag() instanceof View[]) {
                    r = (LinearLayout) cv;
                } else {
                    r = row();
                    r.setPadding(dp(4), dp(8), dp(4), dp(8));
                    ImageView tile = new ImageView(MainActivity.this);
                    tile.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
                    tile.setPadding(dp(11), dp(11), dp(11), dp(11));
                    tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    r.addView(tile);
                    LinearLayout col = new LinearLayout(MainActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                    clp.setMargins(dp(12), 0, dp(4), 0);
                    TextView a = new TextView(MainActivity.this);
                    a.setSingleLine(true);
                    a.setEllipsize(TextUtils.TruncateAt.END);
                    a.setTextSize(15);
                    TextView b = new TextView(MainActivity.this);
                    b.setSingleLine(true);
                    b.setEllipsize(TextUtils.TruncateAt.END);
                    b.setTextSize(12);
                    col.addView(a);
                    col.addView(b);
                    r.addView(col, clp);
                    r.setTag(new View[]{tile, a, b});
                }
                View[] h = (View[]) r.getTag();
                ImageView tile = (ImageView) h[0];
                TextView a = (TextView) h[1];
                TextView b = (TextView) h[2];
                int[] t = theme();
                int f = fontIdx();
                String s1 = pos < line1.size() ? line1.get(pos) : "";
                String s2 = (line2 != null && pos < line2.size()) ? line2.get(pos) : "";
                boolean ph = isPlaceholder(s1);
                a.setText(s1);
                a.setTextColor(ph ? t[4] : t[3]);
                a.setTypeface(ph ? bodyFace(f) : headFace(f));
                b.setText(s2);
                b.setTextColor(t[4]);
                b.setTypeface(bodyFace(f));
                b.setVisibility(s2 == null || s2.isEmpty() ? View.GONE : View.VISIBLE);
                tile.setVisibility(ph ? View.GONE : View.VISIBLE);
                if (!ph) {
                    Drawable d = getDrawable(iconRes).mutate();
                    d.setTint(t[2]);
                    tile.setImageDrawable(d);
                    tile.setBackground(roundedBg(alpha(t[2], 34), 12));
                }
                return r;
            }
        };
    }

    private ListView makeList(int heightDp) {
        ListView lv = new ListView(this);
        lv.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)));
        lv.setBackgroundColor(Color.TRANSPARENT);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lv.setVerticalScrollBarEnabled(false);
        listViews.add(lv);
        return lv;
    }

    private String[] splitTitle(String combined) {
        if (combined == null) return new String[]{"", ""};
        int i = combined.indexOf(" — ");
        if (i < 0) return new String[]{combined, ""};
        return new String[]{combined.substring(0, i), combined.substring(i + 3)};
    }

    // ---------- lifecycle ----------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences(PlayerService.PREFS, MODE_PRIVATE);
        themeIdx = resolveTheme();
        buildUi();
        applyTheme();
        applyFont();
        requestNeededPermissions();
        startPlayerService();
        loadLibrary();
        refreshFavs();
        refreshPlaylists();
        refreshHomeLists();
        poller.post(pollTask);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sp != null && !sp.getBoolean("bgPlay", true)) {
            PlayerService s = PlayerService.instance;
            if (s != null) { s.pauseDeck(s.deckA); s.pauseDeck(s.deckB); }
        }
    }

    @Override
    protected void onDestroy() {
        poller.removeCallbacks(pollTask);
        super.onDestroy();
    }

    private int resolveTheme() {
        int t = sp.getInt("theme", 0);
        if (t == -1) {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES ? 1 : 0;
        }
        return t >= 0 && t < THEMES.length ? t : 0;
    }

    private void startPlayerService() {
        Intent i = new Intent(this, PlayerService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void requestNeededPermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED)
                need.add(Manifest.permission.READ_MEDIA_AUDIO);
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED)
                need.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                need.add(Manifest.permission.POST_NOTIFICATIONS);
        } else if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 7);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 7) loadLibrary();
    }

    // ---------- UI build ----------

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // keep content clear of system bars when the window is edge-to-edge (Android 15+)
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            v.setPadding(0, ins.getSystemWindowInsetTop(), 0, ins.getSystemWindowInsetBottom());
            return ins;
        });

        // header
        LinearLayout header = row();
        header.setPadding(dp(20), dp(14), dp(20), dp(8));
        ImageView logo = new ImageView(this);
        logo.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        GradientDrawable lg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, GRAD_BAR);
        lg.setShape(GradientDrawable.OVAL);
        logo.setBackground(lg);
        logo.setImageResource(R.drawable.ic_music);
        logo.setPadding(dp(11), dp(11), dp(11), dp(11));
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setElevation(dp(4));
        header.addView(logo);
        LinearLayout hTexts = new LinearLayout(this);
        hTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(dp(12), 0, 0, 0);
        TextView appName = makeHeading("ABIX Player", 23);
        hTexts.addView(appName);
        TextView brandLine = makeText("TWO DECKS  •  ONE LISTENING SPACE", 10, true);
        brandLine.setLetterSpacing(0.10f);
        hTexts.addView(brandLine);
        header.addView(hTexts, hlp);
        root.addView(header);

        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout pagesBox = new LinearLayout(this);
        pagesBox.setOrientation(LinearLayout.VERTICAL);
        pagesBox.setPadding(dp(14), dp(4), dp(14), dp(24));
        scrollView.addView(pagesBox);
        root.addView(scrollView, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        for (int i = 0; i < 5; i++) {
            pages[i] = new LinearLayout(this);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pagesBox.addView(pages[i]);
        }

        buildHomePage();
        buildPlayerPage();
        buildVideoPage();
        buildListsPage();
        buildSettingsPage();

        // bottom navigation with a pill indicator behind the active icon
        navBar = row();
        navBar.setPadding(dp(8), dp(10), dp(8), dp(10));
        navBar.setElevation(dp(12));
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(2), dp(2), dp(2), dp(2));
            LinearLayout pill = new LinearLayout(this);
            pill.setGravity(Gravity.CENTER);
            pill.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(32)));
            navPills[i] = pill;
            navIcons[i] = new ImageView(this);
            navIcons[i].setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
            navIcons[i].setImageResource(NAV_ICON_RES[i]);
            pill.addView(navIcons[i]);
            item.addView(pill);
            navLabels[i] = new TextView(this);
            navLabels[i].setText(NAV_NAMES[i]);
            navLabels[i].setTextSize(11);
            navLabels[i].setGravity(Gravity.CENTER);
            navLabels[i].setPadding(0, dp(3), 0, 0);
            item.addView(navLabels[i]);
            item.setOnClickListener(v -> showPage(idx));
            nav_add(item);
        }
        root.addView(navBar);

        showPage(0);
        setContentView(root);
    }

    private void nav_add(View item) {
        navBar.addView(item, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    }

    private void showPage(int which) {
        boolean changed = which != currentPage;
        currentPage = which;
        int f = fontIdx();
        for (int i = 0; i < 5; i++) pages[i].setVisibility(i == which ? View.VISIBLE : View.GONE);
        if (changed) {
            scrollView.scrollTo(0, 0);
            pages[which].setAlpha(0f);
            pages[which].animate().alpha(1f).setDuration(200).start();
        }
        for (int i = 0; i < 5; i++) {
            boolean sel = i == which;
            int color = sel ? theme()[2] : theme()[4];
            Drawable d = getDrawable(NAV_ICON_RES[i]).mutate();
            d.setTint(color);
            navIcons[i].setImageDrawable(d);
            navLabels[i].setTextColor(color);
            navLabels[i].setTypeface(sel ? headFace(f) : bodyFace(f));
            navPills[i].setBackground(sel ? roundedBg(alpha(theme()[2], 44), 16) : null);
        }
        if (which == 0) refreshHomeLists();
        if (which == 3) { refreshRecent(); refreshFavs(); }
    }

    // ---------- home page ----------

    private void buildHomePage() {
        LinearLayout page = pages[0];
        TextView greet = makeHeading(greetingText(), 30);
        greet.setPadding(dp(4), dp(6), dp(4), 0);
        page.addView(greet);
        TextView sub = makeText("Your music, shaped around the way you listen.", 14, true);
        sub.setPadding(dp(4), dp(2), dp(4), dp(6));
        page.addView(sub);

        LinearLayout libraryMeta = row();
        libraryMeta.setPadding(dp(4), dp(4), dp(4), dp(10));
        TextView localLabel = makeLabel("ON-DEVICE LIBRARY");
        libraryMeta.addView(localLabel);
        libraryCountLabel = makeLabel("0 TRACKS");
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        countLp.setMargins(dp(12), 0, 0, 0);
        libraryMeta.addView(libraryCountLabel, countLp);
        page.addView(libraryMeta);

        page.addView(pageHeader(R.drawable.ic_disc, "Now on decks"));
        for (int d = 0; d < 2; d++) {
            final int deck = d;
            LinearLayout card = makeCard();
            LinearLayout r = row();
            homeDeckPlay[d] = circlePlayBtn(d == 0 ? GRAD_BLUE : GRAD_TEAL, 54);
            homeDeckPlay[d].setOnClickListener(v -> {
                PlayerService s = PlayerService.instance;
                if (s != null) s.toggleDeck(deck);
            });
            r.addView(homeDeckPlay[d]);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            tlp.setMargins(dp(14), 0, dp(8), 0);
            texts.addView(makeLabel(d == 0 ? "DECK A" : "DECK B"));
            homeDeckTitle[d] = makeHeading("No track loaded", 16);
            homeDeckTitle[d].setSingleLine(true);
            homeDeckTitle[d].setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(homeDeckTitle[d]);
            homeDeckArtist[d] = makeText("Pick a song from the Decks tab", 12, true);
            homeDeckArtist[d].setSingleLine(true);
            homeDeckArtist[d].setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(homeDeckArtist[d]);
            r.addView(texts, tlp);
            Button open = makeBtn("Open", false);
            open.setOnClickListener(v -> showPage(1));
            r.addView(open);
            card.addView(r);
            page.addView(card);
        }

        page.addView(pageHeader(R.drawable.ic_star, "Quick actions"));
        LinearLayout qa = row();
        String[] actionNames = {"Library", "Sleep", "Video", "Themes"};
        int[] actionIcons = {R.drawable.ic_music, R.drawable.ic_timer, R.drawable.ic_video, R.drawable.ic_tune};
        int[] actionPages = {1, 1, 2, 4};
        for (int i = 0; i < 4; i++) {
            final int target = actionPages[i];
            LinearLayout mini = new LinearLayout(this);
            mini.setOrientation(LinearLayout.VERTICAL);
            mini.setGravity(Gravity.CENTER);
            mini.setPadding(dp(4), dp(14), dp(4), dp(12));
            cardViews.add(mini);
            mini.addView(accentTile(actionIcons[i], 44, 11));
            TextView a = makeHeading(actionNames[i], 12);
            a.setGravity(Gravity.CENTER);
            a.setPadding(0, dp(8), 0, 0);
            mini.addView(a);
            mini.setOnClickListener(v -> showPage(target));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            mlp.setMargins(dp(3), dp(6), dp(3), dp(6));
            qa.addView(mini, mlp);
        }
        page.addView(qa);

        LinearLayout rc = makeCard();
        rc.addView(sectionHeader(R.drawable.ic_clock, "Recently played"));
        ListView recLv = makeList(170);
        homeRecentAdapter = makeAdapter2(homeRecentLine1, homeRecentLine2);
        recLv.setAdapter(homeRecentAdapter);
        recLv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < homeRecentUris.size()) {
                loadFromList(0, homeRecentUris, homeRecentFull, pos);
                showPage(1);
            }
        });
        rc.addView(recLv);
        page.addView(rc);

        LinearLayout fcard = makeCard();
        fcard.addView(sectionHeader(R.drawable.ic_heart, "Favorites"));
        ListView favLv = makeList(170);
        homeFavAdapter = makeAdapter2(homeFavLine1, homeFavLine2);
        favLv.setAdapter(homeFavAdapter);
        favLv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < homeFavUris.size()) {
                loadFromList(0, homeFavUris, homeFavFull, pos);
                showPage(1);
            }
        });
        fcard.addView(favLv);
        page.addView(fcard);
    }

    private void refreshHomeLists() {
        fillSplitLists(readLines("recent"), homeRecentLine1, homeRecentLine2, homeRecentFull, homeRecentUris, "(Nothing played yet)");
        if (homeRecentAdapter != null) homeRecentAdapter.notifyDataSetChanged();
        fillSplitLists(readLines("favs"), homeFavLine1, homeFavLine2, homeFavFull, homeFavUris, "(No favorites yet)");
        if (homeFavAdapter != null) homeFavAdapter.notifyDataSetChanged();
    }

    private void fillSplitLists(List<String[]> lines, List<String> l1, List<String> l2,
                                 List<String> full, List<Uri> uris, String emptyText) {
        l1.clear(); l2.clear(); full.clear(); uris.clear();
        for (String[] p : lines) {
            String[] parts = splitTitle(p[1]);
            l1.add(parts[0]);
            l2.add(parts[1]);
            full.add(p[1]);
            uris.add(Uri.parse(p[0]));
        }
        if (l1.isEmpty()) { l1.add(emptyText); l2.add(""); }
    }

    // ---------- player page ----------

    private void buildPlayerPage() {
        LinearLayout page = pages[1];

        LinearLayout splitCard = makeCard();
        LinearLayout sr = row();
        ImageView hsIcon = accentTile(R.drawable.ic_headset, 40, 9);
        sr.addView(hsIcon);
        LinearLayout st = new LinearLayout(this);
        st.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        stlp.setMargins(dp(8), 0, 0, 0);
        st.addView(makeHeading("Split-ear mode", 15));
        st.addView(makeText("Deck A plays in the LEFT ear, Deck B in the RIGHT ear", 12, true));
        sr.addView(st, stlp);
        Switch splitSwitch = new Switch(this);
        switches.add(splitSwitch);
        splitSwitch.setChecked(sp.getBoolean("split", false));
        splitSwitch.setOnCheckedChangeListener((bv, on) -> {
            sp.edit().putBoolean("split", on).apply();
            PlayerService s = PlayerService.instance;
            if (s != null) { s.splitMode = on; s.applyVolumes(); }
            toast(on ? "Split-ear mode ON" : "Split-ear mode OFF");
        });
        sr.addView(splitSwitch);
        splitCard.addView(sr);
        page.addView(splitCard);

        buildDeckCard(0);
        buildDeckCard(1);

        LinearLayout sleepCard = makeCard();
        sleepCard.addView(sectionHeader(R.drawable.ic_timer, "Sleep timer"));
        LinearLayout srow = row();
        int[] mins = {5, 10, 15, 30, 60};
        for (final int m : mins) {
            Button b = makeChip(m + "m");
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            bl.setMargins(dp(2), dp(6), dp(2), dp(4));
            b.setOnClickListener(v -> {
                PlayerService s = PlayerService.instance;
                if (s != null) s.setSleepTimer(m);
            });
            srow.addView(b, bl);
        }
        Button off = makeChip("Off");
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        ol.setMargins(dp(2), dp(6), dp(2), dp(4));
        off.setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s != null) { s.cancelSleepTimer(); toast("Sleep timer off"); }
        });
        srow.addView(off, ol);
        sleepCard.addView(srow);
        sleepStatus = makeText("Sleep timer is off", 12, true);
        sleepCard.addView(sleepStatus);
        page.addView(sleepCard);

        LinearLayout libCard = makeCard();
        LinearLayout lr = row();
        LinearLayout lh = sectionHeader(R.drawable.ic_music, "Your music");
        lr.addView(lh, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        targetBtn = makeBtn("Deck A", false);
        targetBtn.setOnClickListener(v -> {
            libraryTarget = libraryTarget == 0 ? 1 : 0;
            targetBtn.setText(libraryTarget == 0 ? "Deck A" : "Deck B");
            toast("Songs will load into Deck " + (libraryTarget == 0 ? "A" : "B"));
        });
        lr.addView(targetBtn);
        libCard.addView(lr);
        libCard.addView(makeText("Tap a song to load it. Long-press for favorites and playlist options.", 11, true));

        searchBox = new EditText(this);
        searchBox.setHint("Search songs or artists");
        searchBox.setSingleLine(true);
        searchBox.setTextSize(14);
        LinearLayout.LayoutParams selp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        selp.setMargins(0, dp(8), 0, dp(4));
        searchBox.setLayoutParams(selp);
        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(s.toString()); }
            public void afterTextChanged(Editable e) {}
        });
        textViews.add(searchBox);
        libCard.addView(searchBox);

        ListView lv = makeList(320);
        songAdapter = makeAdapter2(shownTitles, displayLine2);
        lv.setAdapter(songAdapter);
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos < shownUris.size()) {
                List<String> combined = new ArrayList<>();
                for (int i = 0; i < shownTitles.size(); i++) combined.add(combineTitle(shownTitles.get(i), shownArtists.get(i)));
                loadFromList(libraryTarget, shownUris, combined, pos);
            }
        });
        lv.setOnItemLongClickListener((parent, view, pos, id) -> {
            if (pos < shownUris.size()) {
                showSongOptions(shownUris.get(pos), combineTitle(shownTitles.get(pos), shownArtists.get(pos)));
                return true;
            }
            return false;
        });
        libCard.addView(lv);
        page.addView(libCard);
    }

    private String combineTitle(String title, String artist) {
        return artist == null || artist.isEmpty() ? title : title + " — " + artist;
    }

    private void buildDeckCard(final int deck) {
        LinearLayout card = makeCard();

        LinearLayout hr = row();
        ImageView disc = new ImageView(this);
        disc.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        GradientDrawable dg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            deck == 0 ? GRAD_BLUE : GRAD_TEAL);
        dg.setShape(GradientDrawable.OVAL);
        disc.setBackground(dg);
        disc.setImageResource(R.drawable.ic_disc);
        disc.setPadding(dp(7), dp(7), dp(7), dp(7));
        hr.addView(disc);
        TextView name = makeHeading(deck == 0 ? "Deck A" : "Deck B", 15);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        nlp.setMargins(dp(10), 0, 0, 0);
        hr.addView(name, nlp);
        deckStatus[deck] = makeText("No track", 12, true);
        stylePill(deckStatus[deck], theme()[4]);
        hr.addView(deckStatus[deck]);
        card.addView(hr);

        deckArt[deck] = new ImageView(this);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(200));
        al.setMargins(0, dp(10), 0, dp(8));
        deckArt[deck].setLayoutParams(al);
        deckArt[deck].setScaleType(ImageView.ScaleType.CENTER_CROP);
        deckArt[deck].setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            deck == 0 ? GRAD_BLUE : GRAD_TEAL));
        showArt(deck, null);
        deckArt[deck].setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        deckArt[deck].setClipToOutline(true);
        card.addView(deckArt[deck]);

        deckTitle[deck] = makeHeading("No track loaded", 20);
        deckTitle[deck].setSingleLine(true);
        deckTitle[deck].setEllipsize(TextUtils.TruncateAt.END);
        card.addView(deckTitle[deck]);
        deckArtist[deck] = makeText("Load a song to start listening", 13, true);
        deckArtist[deck].setSingleLine(true);
        deckArtist[deck].setEllipsize(TextUtils.TruncateAt.END);
        card.addView(deckArtist[deck]);

        deckSeek[deck] = makeSeek(100, 0);
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sklp.setMargins(0, dp(6), 0, 0);
        deckSeek[deck].setLayoutParams(sklp);
        card.addView(deckSeek[deck]);
        LinearLayout times = row();
        deckTimeCur[deck] = makeText("0:00", 11, true);
        times.addView(deckTimeCur[deck], new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        deckTimeTot[deck] = makeText("0:00", 11, true);
        deckTimeTot[deck].setGravity(Gravity.END);
        times.addView(deckTimeTot[deck]);
        card.addView(times);

        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER);
        deckShuffle[deck] = iconBtn(R.drawable.ic_shuffle, 44, 1);
        controls.addView(deckShuffle[deck]);
        ImageButton prev = iconBtn(R.drawable.ic_prev, 48, 0);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(dp(48), dp(48));
        p1.setMargins(dp(6), 0, dp(6), 0);
        controls.addView(prev, p1);
        deckPlay[deck] = circlePlayBtn(deck == 0 ? GRAD_BLUE : GRAD_TEAL, 66);
        controls.addView(deckPlay[deck]);
        ImageButton next = iconBtn(R.drawable.ic_next, 48, 0);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(dp(48), dp(48));
        p2.setMargins(dp(6), 0, dp(6), 0);
        controls.addView(next, p2);
        deckRepeat[deck] = iconBtn(R.drawable.ic_repeat, 44, 1);
        controls.addView(deckRepeat[deck]);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(8), 0, dp(4));
        controls.setLayoutParams(clp);
        card.addView(controls);

        View div = divider();
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dlp.setMargins(0, dp(6), 0, dp(8));
        div.setLayoutParams(dlp);
        card.addView(div);

        LinearLayout vr = row();
        ImageButton volIcon = iconBtn(R.drawable.ic_volume, 32, 1);
        vr.addView(volIcon);
        SeekBar vol = makeSeek(100, (int) (sp.getFloat(deck == 0 ? "volA" : "volB", 1f) * 100));
        vr.addView(vol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        card.addView(vr);

        LinearLayout br = row();
        TextView lLab = makeText("L", 12, true);
        br.addView(lLab);
        SeekBar bal = makeSeek(100, (int) (sp.getFloat(deck == 0 ? "balA" : "balB", 0f) * 50) + 50);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        blp2.setMargins(dp(6), 0, dp(6), 0);
        br.addView(bal, blp2);
        br.addView(makeText("R", 12, true));
        card.addView(br);
        TextView balNote = makeText("Balance (normal mode)", 11, true);
        card.addView(balNote);

        Button pick = makeBtn("Load a file", false);
        LinearLayout.LayoutParams pk = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pk.setMargins(0, dp(8), 0, 0);
        pick.setLayoutParams(pk);
        card.addView(pick);

        deckPlay[deck].setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s != null) s.toggleDeck(deck);
        });
        prev.setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s != null) s.prev(deck);
        });
        next.setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s != null) s.next(deck, false);
        });
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, deck == 0 ? 1001 : 1002);
        });
        deckShuffle[deck].setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s == null) return;
            if (deck == 0) s.shuffleA = !s.shuffleA; else s.shuffleB = !s.shuffleB;
            toast("Shuffle " + ((deck == 0 ? s.shuffleA : s.shuffleB) ? "ON" : "OFF") + " — Deck " + (deck == 0 ? "A" : "B"));
        });
        deckRepeat[deck].setOnClickListener(v -> {
            PlayerService s = PlayerService.instance;
            if (s == null) return;
            int r = (deck == 0 ? s.repeatA : s.repeatB);
            r = (r + 1) % 3;
            if (deck == 0) s.repeatA = r; else s.repeatB = r;
            toast("Repeat: " + (r == 0 ? "Off" : (r == 1 ? "All" : "One")) + " — Deck " + (deck == 0 ? "A" : "B"));
        });
        deckSeek[deck].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {}
            public void onStartTrackingTouch(SeekBar sb) { dragging[deck] = true; }
            public void onStopTrackingTouch(SeekBar sb) {
                dragging[deck] = false;
                PlayerService s = PlayerService.instance;
                if (s != null) {
                    android.media.MediaPlayer mp = deck == 0 ? s.deckA : s.deckB;
                    try { if (mp != null && mp.getDuration() > 0) mp.seekTo(sb.getProgress()); } catch (Exception ignored) {}
                }
            }
        });
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                sp.edit().putFloat(deck == 0 ? "volA" : "volB", p / 100f).apply();
                PlayerService s = PlayerService.instance;
                if (s != null) {
                    if (deck == 0) s.volA = p / 100f; else s.volB = p / 100f;
                    s.applyVolumes();
                }
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        bal.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                float b = (p - 50) / 50f;
                sp.edit().putFloat(deck == 0 ? "balA" : "balB", b).apply();
                PlayerService s = PlayerService.instance;
                if (s != null) {
                    if (deck == 0) s.balA = b; else s.balB = b;
                    s.applyVolumes();
                }
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        pages[1].addView(card);
    }

    private void loadFromList(int deck, List<Uri> uris, List<String> combinedTitles, int pos) {
        PlayerService s = PlayerService.instance;
        if (s == null || pos < 0 || pos >= uris.size()) return;
        List<Uri> u = new ArrayList<>(uris);
        List<String> t = new ArrayList<>(combinedTitles);
        s.setQueue(deck, u, t, pos);
        s.loadDeck(deck, u.get(pos), t.get(pos));
        toast("Loaded into Deck " + (deck == 0 ? "A" : "B"));
    }

    // ---------- video page ----------

    private void buildVideoPage() {
        LinearLayout page = pages[2];
        LinearLayout card = makeCard();
        card.addView(sectionHeader(R.drawable.ic_video, "Video player"));
        videoTitleLabel = makeHeading("No video selected", 16);
        videoTitleLabel.setSingleLine(true);
        videoTitleLabel.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vtl = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vtl.setMargins(0, dp(8), 0, 0);
        videoTitleLabel.setLayoutParams(vtl);
        card.addView(videoTitleLabel);
        card.addView(makeText("Pick a video file, watch it here, or float it over other apps while its audio keeps playing.", 12, true));

        videoView = new VideoView(this);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(230));
        vl.setMargins(0, dp(10), 0, dp(6));
        videoView.setLayoutParams(vl);
        videoView.setBackgroundColor(Color.BLACK);
        videoView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        videoView.setClipToOutline(true);
        videoView.setOnPreparedListener(mp -> {
            try {
                int dur = videoView.getDuration();
                if (dur > 0) videoSeek.setMax(dur);
            } catch (Exception ignored) {}
        });
        videoView.setOnCompletionListener(mp -> {
            videoPlaying = false;
            videoPlayBtn.setImageResource(R.drawable.ic_play);
        });
        card.addView(videoView);

        videoSeek = makeSeek(100, 0);
        card.addView(videoSeek);
        LinearLayout times = row();
        videoTimeCur = makeText("0:00", 11, true);
        times.addView(videoTimeCur, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        videoTimeTot = makeText("0:00", 11, true);
        videoTimeTot.setGravity(Gravity.END);
        times.addView(videoTimeTot);
        card.addView(times);

        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER);
        ImageButton restart = iconBtn(R.drawable.ic_prev, 48, 0);
        controls.addView(restart);
        videoPlayBtn = circlePlayBtn(GRAD_VIOLET, 62);
        LinearLayout.LayoutParams vpl = new LinearLayout.LayoutParams(dp(62), dp(62));
        vpl.setMargins(dp(10), dp(6), dp(10), dp(6));
        controls.addView(videoPlayBtn, vpl);
        ImageButton fwd = iconBtn(R.drawable.ic_next, 48, 0);
        controls.addView(fwd);
        card.addView(controls);

        LinearLayout r = row();
        Button pick = makeBtn("Pick video", true);
        Button floatBtn = makeBtn("Float overlay", false);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        bl.setMargins(dp(3), dp(4), dp(3), 0);
        r.addView(pick, bl);
        r.addView(floatBtn, bl);
        card.addView(r);
        page.addView(card);

        restart.setOnClickListener(v -> {
            if (videoUri != null) { videoView.seekTo(0); }
        });
        fwd.setOnClickListener(v -> {
            if (videoUri != null) {
                try { videoView.seekTo(Math.min(videoView.getCurrentPosition() + 10000, videoView.getDuration())); } catch (Exception ignored) {}
            }
        });
        videoPlayBtn.setOnClickListener(v -> {
            if (videoUri == null) { toast("Pick a video first"); return; }
            if (videoView.isPlaying()) {
                videoView.pause();
                videoPlaying = false;
                videoPlayBtn.setImageResource(R.drawable.ic_play);
            } else {
                videoView.start();
                videoPlaying = true;
                videoPlayBtn.setImageResource(R.drawable.ic_pause);
            }
        });
        videoSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {}
            public void onStartTrackingTouch(SeekBar sb) { videoDragging = true; }
            public void onStopTrackingTouch(SeekBar sb) {
                videoDragging = false;
                if (videoUri != null) videoView.seekTo(sb.getProgress());
            }
        });
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, 1003);
        });
        floatBtn.setOnClickListener(v -> {
            if (videoUri == null) { toast("Pick a video first"); return; }
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
                toast("Allow 'Display over other apps' first");
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                return;
            }
            videoView.pause();
            videoPlaying = false;
            videoPlayBtn.setImageResource(R.drawable.ic_play);
            Intent svc = new Intent(this, OverlayService.class);
            svc.putExtra("uri", videoUri.toString());
            startService(svc);
            toast("Floating video started — drag to move, Size to resize");
        });
    }

    // ---------- lists page ----------

    private void buildListsPage() {
        LinearLayout page = pages[3];

        LinearLayout fc = makeCard();
        fc.addView(sectionHeader(R.drawable.ic_heart, "Favorites"));
        ListView favLv = makeList(180);
        favAdapter = makeAdapter2(favLine1, favLine2);
        favLv.setAdapter(favAdapter);
        favLv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < favUris.size()) loadFromList(libraryTarget, favUris, favFull, pos);
        });
        favLv.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < favUris.size()) {
                final Uri u = favUris.get(pos);
                dlg()
                    .setTitle(favLine1.get(pos))
                    .setItems(new String[]{"Remove from favorites"}, (d, w) -> { removeFav(u); refreshFavs(); refreshHomeLists(); })
                    .show();
                return true;
            }
            return false;
        });
        fc.addView(favLv);
        page.addView(fc);

        LinearLayout rc = makeCard();
        rc.addView(sectionHeader(R.drawable.ic_clock, "Recently played"));
        ListView recLv = makeList(180);
        recentAdapter = makeAdapter2(recentLine1, recentLine2);
        recLv.setAdapter(recentAdapter);
        recLv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < recentUris.size()) loadFromList(libraryTarget, recentUris, recentFull, pos);
        });
        rc.addView(recLv);
        page.addView(rc);

        LinearLayout pc = makeCard();
        LinearLayout pr = row();
        LinearLayout ph = sectionHeader(R.drawable.ic_list, "Playlists");
        pr.addView(ph, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button newPl = makeBtn("New", false);
        newPl.setOnClickListener(v -> showNewPlaylistDialog());
        pr.addView(newPl);
        pc.addView(pr);
        ListView plLv = makeList(140);
        playlistAdapter = makeAdapter1(playlistNames);
        plLv.setAdapter(playlistAdapter);
        plLv.setOnItemClickListener((p, v, pos, id) -> {
            selectedPlaylist = playlistNames.get(pos);
            refreshPlaylistSongs();
        });
        plLv.setOnItemLongClickListener((p, v, pos, id) -> {
            final String name = playlistNames.get(pos);
            dlg()
                .setTitle(name)
                .setItems(new String[]{"Delete playlist"}, (d, w) -> {
                    sp.edit().remove("pl_" + name).apply();
                    removePlaylistName(name);
                    if (name.equals(selectedPlaylist)) { selectedPlaylist = null; refreshPlaylistSongs(); }
                    refreshPlaylists();
                })
                .show();
            return true;
        });
        pc.addView(plLv);
        plSongsHeader = makeText("Tap a playlist to see its songs", 13, true);
        LinearLayout.LayoutParams phl = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        phl.setMargins(0, dp(8), 0, dp(2));
        plSongsHeader.setLayoutParams(phl);
        pc.addView(plSongsHeader);
        ListView plSongsLv = makeList(200);
        plSongAdapter = makeAdapter2(plSongLine1, plSongLine2);
        plSongsLv.setAdapter(plSongAdapter);
        plSongsLv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < plSongUris.size()) loadFromList(libraryTarget, plSongUris, plSongFull, pos);
        });
        plSongsLv.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < plSongUris.size() && selectedPlaylist != null) {
                final Uri u = plSongUris.get(pos);
                dlg()
                    .setTitle(plSongLine1.get(pos))
                    .setItems(new String[]{"Remove from playlist"}, (d, w) -> {
                        removeFromPlaylist(selectedPlaylist, u);
                        refreshPlaylistSongs();
                    })
                    .show();
                return true;
            }
            return false;
        });
        pc.addView(plSongsLv);
        page.addView(pc);
    }

    private void showSongOptions(final Uri uri, final String title) {
        dlg()
            .setTitle(title)
            .setItems(new String[]{"Load in Deck A", "Load in Deck B", "Add to favorites", "Add to playlist…"},
                (d, w) -> {
                    if (w == 0 || w == 1) {
                        PlayerService s = PlayerService.instance;
                        if (s != null) s.loadDeck(w, uri, title);
                    } else if (w == 2) {
                        addFav(uri, title);
                        refreshHomeLists();
                        toast("Added to favorites");
                    } else {
                        showAddToPlaylistDialog(uri, title);
                    }
                })
            .show();
    }

    private void showAddToPlaylistDialog(final Uri uri, final String title) {
        if (playlistNames.isEmpty()) { showNewPlaylistDialog(uri, title); return; }
        List<String> opts = new ArrayList<>(playlistNames);
        opts.add("New playlist…");
        dlg()
            .setTitle("Add to playlist")
            .setItems(opts.toArray(new String[0]), (d, w) -> {
                if (w < playlistNames.size()) {
                    addToPlaylist(playlistNames.get(w), uri, title);
                    toast("Added to " + playlistNames.get(w));
                } else showNewPlaylistDialog(uri, title);
            })
            .show();
    }

    private void showNewPlaylistDialog() { showNewPlaylistDialog(null, null); }

    private void showNewPlaylistDialog(final Uri uri, final String title) {
        final EditText input = new EditText(this);
        input.setHint("Playlist name");
        input.setSingleLine(true);
        dlg()
            .setTitle("New playlist")
            .setView(input)
            .setPositiveButton("Create", (d, w) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) { toast("Name is empty"); return; }
                addPlaylistName(name);
                refreshPlaylists();
                if (uri != null) { addToPlaylist(name, uri, title); toast("Added to " + name); }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    // ---------- settings page ----------

    private void buildSettingsPage() {
        LinearLayout page = pages[4];

        LinearLayout pc = makeCard();
        pc.addView(sectionHeader(R.drawable.ic_play, "Playback"));
        pc.addView(settingRow(R.drawable.ic_headset, "Headphone auto play/pause",
            "Pause when headphones disconnect, resume when they reconnect", "headsetAuto", true, null));
        pc.addView(divider());
        pc.addView(settingRow(R.drawable.ic_music, "Background play",
            "Keep music playing when the app is minimized or closed", "bgPlay", true, null));
        page.addView(pc);

        LinearLayout ec = makeCard();
        ec.addView(sectionHeader(R.drawable.ic_volume, "Bass boost and equalizer"));
        bassValue = makeText(sp.getInt("bass", 0) + "%", 12, true);
        ec.addView(sliderRow("Bass boost", bassValue));
        SeekBar bass = makeSeek(100, sp.getInt("bass", 0));
        bass.setOnSeekBarChangeListener(fxListener("bass", 0, bassValue, "%"));
        ec.addView(bass);
        eqBassValue = makeText(sp.getInt("eqBass", 0) + "", 12, true);
        ec.addView(sliderRow("EQ — Bass", eqBassValue));
        SeekBar eqb = makeSeek(200, sp.getInt("eqBass", 0) + 100);
        eqb.setOnSeekBarChangeListener(fxListener("eqBass", -100, eqBassValue, ""));
        ec.addView(eqb);
        eqMidValue = makeText(sp.getInt("eqMid", 0) + "", 12, true);
        ec.addView(sliderRow("EQ — Mid", eqMidValue));
        SeekBar eqm = makeSeek(200, sp.getInt("eqMid", 0) + 100);
        eqm.setOnSeekBarChangeListener(fxListener("eqMid", -100, eqMidValue, ""));
        ec.addView(eqm);
        eqTrebleValue = makeText(sp.getInt("eqTreble", 0) + "", 12, true);
        ec.addView(sliderRow("EQ — Treble", eqTrebleValue));
        SeekBar eqt = makeSeek(200, sp.getInt("eqTreble", 0) + 100);
        eqt.setOnSeekBarChangeListener(fxListener("eqTreble", -100, eqTrebleValue, ""));
        ec.addView(eqt);
        page.addView(ec);

        LinearLayout tc = makeCard();
        tc.addView(sectionHeader(R.drawable.ic_star, "Theme"));
        tc.addView(makeText("Daylight is the clean light design. Spotify, Graphite and the rest are dark designs.", 12, true));
        LinearLayout swRow = row();
        swRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swlp.setMargins(0, dp(10), 0, dp(2));
        swRow.setLayoutParams(swlp);
        for (int i = 0; i < THEME_NAMES.length; i++) {
            final int idx = i;
            LinearLayout sw = new LinearLayout(this);
            sw.setOrientation(LinearLayout.VERTICAL);
            sw.setGravity(Gravity.CENTER);
            View circle = new View(this);
            circle.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
            sw.addView(circle);
            swatchViews.add(circle);
            TextView nm = makeText(THEME_NAMES[i], 10, true);
            nm.setGravity(Gravity.CENTER);
            sw.addView(nm);
            sw.setOnClickListener(v -> {
                sp.edit().putInt("theme", idx).apply();
                themeIdx = idx;
                applyTheme();
                notifyAllAdapters();
                showPage(currentPage);
            });
            swRow.addView(sw, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        tc.addView(swRow);
        autoBtn = makeBtn("Follow system day / night", false);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.setMargins(0, dp(10), 0, 0);
        autoBtn.setLayoutParams(alp);
        autoBtn.setOnClickListener(v -> {
            sp.edit().putInt("theme", -1).apply();
            themeIdx = resolveTheme();
            applyTheme();
            notifyAllAdapters();
            showPage(currentPage);
            toast("Theme: Auto");
        });
        tc.addView(autoBtn);
        page.addView(tc);

        LinearLayout fc = makeCard();
        fc.addView(sectionHeader(R.drawable.ic_tune, "Font"));
        LinearLayout fr = row();
        for (int i = 0; i < FONT_NAMES.length; i++) {
            final int idx = i;
            Button b = makeChip("Ag " + FONT_NAMES[i]);
            fontChips.add(b);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            bl.setMargins(dp(2), dp(6), dp(2), dp(2));
            b.setOnClickListener(v -> {
                sp.edit().putInt("font", idx).apply();
                applyFont();
                refreshFontChips();
            });
            if (i == 3) { fc.addView(fr); fr = row(); }
            fr.addView(b, bl);
        }
        fr.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        fc.addView(fr);
        page.addView(fc);

        LinearLayout gc = makeCard();
        gc.addView(sectionHeader(R.drawable.ic_tune, "General"));
        Button clearCache = makeBtn("Clear cache", false);
        clearCache.setOnClickListener(v -> {
            File[] cachedFiles = getCacheDir().listFiles();
            if (cachedFiles != null) for (File cached : cachedFiles) deleteRecursive(cached);
            synchronized (artCache) { artCache.clear(); }
            toast("Cache cleared");
        });
        LinearLayout.LayoutParams g1 = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        g1.setMargins(0, dp(8), 0, dp(4));
        clearCache.setLayoutParams(g1);
        gc.addView(clearCache);
        Button reset = makeBtn("Reset all settings", false);
        reset.setLayoutParams(g1);
        reset.setOnClickListener(v -> {
            sp.edit().clear().apply();
            toast("Settings reset — reopen the app");
            recreate();
        });
        gc.addView(reset);
        gc.addView(makeText("\nABIX Player 4.3\nA dual-deck audio and video player with split-ear playback, bass boost with a three-band equalizer, background play with notification controls, headphone auto play/pause, floating overlay video, playlists, favorites and a sleep timer.", 12, true));
        page.addView(gc);
        refreshFontChips();
    }

    private LinearLayout settingRow(int iconRes, String title, String desc, final String prefKey, boolean def, Object unused) {
        LinearLayout r = row();
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(8), 0, dp(8));
        r.setLayoutParams(rlp);
        ImageView ib = accentTile(iconRes, 40, 9);
        r.addView(ib);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMargins(dp(8), 0, 0, 0);
        texts.addView(makeHeading(title, 14));
        texts.addView(makeText(desc, 12, true));
        r.addView(texts, tlp);
        Switch sw = new Switch(this);
        switches.add(sw);
        sw.setChecked(sp.getBoolean(prefKey, def));
        sw.setOnCheckedChangeListener((bv, on) -> {
            sp.edit().putBoolean(prefKey, on).apply();
            toast(title + (on ? " ON" : " OFF"));
        });
        r.addView(sw);
        return r;
    }

    private LinearLayout sliderRow(String label, TextView valueView) {
        LinearLayout r = row();
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(8), 0, 0);
        r.setLayoutParams(rlp);
        TextView l = makeText(label, 13, false);
        r.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        r.addView(valueView);
        return r;
    }

    private void refreshFontChips() {
        int f = sp.getInt("font", 0);
        for (int i = 0; i < fontChips.size(); i++) {
            Button b = fontChips.get(i);
            Typeface tf = bodyFace(i);
            b.setTypeface(tf);
            styleBtn(b, i == f ? theme()[2] : plainBg(), i == f ? onAccentColor() : theme()[3]);
        }
    }

    private int plainBg() {
        return isLight() ? blend(theme()[1], theme()[4], 0.12f) : blend(theme()[1], Color.WHITE, 0.09f);
    }

    private int onAccentColor() {
        return luma(theme()[2]) > 150 ? 0xFF0B0B0B : Color.WHITE;
    }

    private void styleBtn(Button b, int bg, int fg) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(14));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(fg, 50)), g, null));
        b.setTextColor(fg);
    }

    private void deleteRecursive(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        try { f.delete(); } catch (Exception ignored) {}
    }

    private SeekBar.OnSeekBarChangeListener fxListener(final String key, final int offset, final TextView valueView, final String suffix) {
        return new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int val = p + offset;
                if (valueView != null) valueView.setText(val + suffix);
                if (!fromUser) return;
                sp.edit().putInt(key, val).apply();
                PlayerService s = PlayerService.instance;
                if (s != null) s.applyFx();
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        };
    }

    // ---------- storage helpers ----------

    private List<String[]> readLines(String key) {
        List<String[]> out = new ArrayList<>();
        String raw = sp.getString(key, "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                String[] parts = line.split("\t", 2);
                if (parts.length == 2) out.add(parts);
            }
        }
        return out;
    }

    private void writeLines(String key, List<String[]> lines) {
        StringBuilder sb = new StringBuilder();
        for (String[] p : lines) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(p[0]).append("\t").append(p[1]);
        }
        sp.edit().putString(key, sb.toString()).apply();
    }

    private void addFav(Uri uri, String title) {
        List<String[]> lines = readLines("favs");
        for (String[] p : lines) if (p[0].equals(uri.toString())) return;
        lines.add(new String[]{uri.toString(), title});
        writeLines("favs", lines);
        refreshFavs();
    }

    private void removeFav(Uri uri) {
        List<String[]> lines = readLines("favs");
        List<String[]> kept = new ArrayList<>();
        for (String[] p : lines) if (!p[0].equals(uri.toString())) kept.add(p);
        writeLines("favs", kept);
    }

    private void refreshFavs() {
        fillSplitLists(readLines("favs"), favLine1, favLine2, favFull, favUris, "(No favorites yet — long-press a song in the library)");
        if (favAdapter != null) favAdapter.notifyDataSetChanged();
    }

    private void refreshRecent() {
        fillSplitLists(readLines("recent"), recentLine1, recentLine2, recentFull, recentUris, "(Nothing played yet)");
        if (recentAdapter != null) recentAdapter.notifyDataSetChanged();
    }

    private void addPlaylistName(String name) {
        String raw = sp.getString("plnames", "");
        List<String> names = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) for (String n : raw.split("\n")) if (!n.isEmpty()) names.add(n);
        if (!names.contains(name)) names.add(name);
        StringBuilder sb = new StringBuilder();
        for (String n : names) { if (sb.length() > 0) sb.append("\n"); sb.append(n); }
        sp.edit().putString("plnames", sb.toString()).apply();
    }

    private void removePlaylistName(String name) {
        String raw = sp.getString("plnames", "");
        List<String> names = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) for (String n : raw.split("\n")) if (!n.isEmpty() && !n.equals(name)) names.add(n);
        StringBuilder sb = new StringBuilder();
        for (String n : names) { if (sb.length() > 0) sb.append("\n"); sb.append(n); }
        sp.edit().putString("plnames", sb.toString()).apply();
    }

    private void refreshPlaylists() {
        playlistNames.clear();
        String raw = sp.getString("plnames", "");
        if (raw != null && !raw.isEmpty()) for (String n : raw.split("\n")) if (!n.isEmpty()) playlistNames.add(n);
        if (playlistAdapter != null) playlistAdapter.notifyDataSetChanged();
    }

    private void addToPlaylist(String name, Uri uri, String title) {
        List<String[]> lines = readLines("pl_" + name);
        for (String[] p : lines) if (p[0].equals(uri.toString())) return;
        lines.add(new String[]{uri.toString(), title});
        writeLines("pl_" + name, lines);
        if (name.equals(selectedPlaylist)) refreshPlaylistSongs();
    }

    private void removeFromPlaylist(String name, Uri uri) {
        List<String[]> lines = readLines("pl_" + name);
        List<String[]> kept = new ArrayList<>();
        for (String[] p : lines) if (!p[0].equals(uri.toString())) kept.add(p);
        writeLines("pl_" + name, kept);
    }

    private void refreshPlaylistSongs() {
        plSongLine1.clear(); plSongLine2.clear(); plSongFull.clear(); plSongUris.clear();
        if (selectedPlaylist == null) {
            plSongsHeader.setText("Tap a playlist to see its songs");
            plSongLine1.add("(No playlist selected)");
            plSongLine2.add("");
        } else {
            plSongsHeader.setText("Songs in “" + selectedPlaylist + "” — tap to load, long-press to remove");
            fillSplitLists(readLines("pl_" + selectedPlaylist), plSongLine1, plSongLine2, plSongFull, plSongUris,
                "(Empty — long-press a song in the library to add it)");
        }
        if (plSongAdapter != null) plSongAdapter.notifyDataSetChanged();
    }

    // ---------- library ----------

    private void loadLibrary() {
        allTitles.clear();
        allArtists.clear();
        allDurations.clear();
        allUris.clear();
        try {
            Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] proj = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION};
            try (Cursor c = getContentResolver().query(uri, proj,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                    MediaStore.Audio.Media.TITLE + " ASC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String title = c.getString(1);
                        String artist = c.getString(2);
                        long dur = 0;
                        try { dur = c.getLong(3); } catch (Exception ignored) {}
                        allTitles.add(title != null ? title : "Unknown title");
                        allArtists.add(artist != null ? artist : "");
                        allDurations.add(fmt((int) Math.min(dur, Integer.MAX_VALUE)));
                        allUris.add(ContentUris.withAppendedId(uri, id));
                    }
                }
            }
        } catch (Exception ignored) {}
        if (libraryCountLabel != null) libraryCountLabel.setText(allTitles.size() + " TRACKS");
        applyFilter(searchBox == null ? "" : searchBox.getText().toString());
    }

    private void applyFilter(String q) {
        shownTitles.clear();
        shownArtists.clear();
        shownDurations.clear();
        shownUris.clear();
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < allTitles.size(); i++) {
            String a = allArtists.get(i);
            if (needle.isEmpty() || allTitles.get(i).toLowerCase(Locale.ROOT).contains(needle)
                || (a != null && a.toLowerCase(Locale.ROOT).contains(needle))) {
                shownTitles.add(allTitles.get(i));
                shownArtists.add(a);
                shownDurations.add(allDurations.get(i));
                shownUris.add(allUris.get(i));
            }
        }
        // line2 for the adapter: "Artist • 3:24"
        // shownArtists doubles as line2 source; rebuild a display list:
        displayLine2.clear();
        for (int i = 0; i < shownTitles.size(); i++) {
            String a = shownArtists.get(i);
            String d = shownDurations.get(i);
            displayLine2.add((a == null || a.isEmpty()) ? d : a + "  •  " + d);
        }
        if (shownTitles.isEmpty()) {
            shownTitles.add(allTitles.isEmpty() ? "No music found" : "No songs match your search");
            displayLine2.add(allTitles.isEmpty() ? "Grant permission or use Load a file on a deck" : "");
        }
        if (songAdapter != null) songAdapter.notifyDataSetChanged();
    }

    private final List<String> displayLine2 = new ArrayList<>();

    // ---------- file pickers ----------

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
        PlayerService s = PlayerService.instance;
        if (requestCode == 1001 && s != null) { s.setQueue(0, new ArrayList<>(), new ArrayList<>(), -1); s.loadDeck(0, uri, nameFromUri(uri)); }
        if (requestCode == 1002 && s != null) { s.setQueue(1, new ArrayList<>(), new ArrayList<>(), -1); s.loadDeck(1, uri, nameFromUri(uri)); }
        if (requestCode == 1003) {
            videoUri = uri;
            videoName = nameFromUri(uri);
            videoTitleLabel.setText(videoName);
            videoView.setVideoURI(uri);
            videoView.start();
            videoPlaying = true;
            videoPlayBtn.setImageResource(R.drawable.ic_pause);
        }
    }

    private String nameFromUri(Uri uri) {
        String n = null;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && c.moveToFirst()) n = c.getString(idx);
            }
        } catch (Exception ignored) {}
        return n != null ? n : "Picked file";
    }

    // ---------- theme / font ----------

    private void applyTheme() {
        int[] t = theme();
        boolean light = isLight();
        GradientDrawable ambient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{t[0], blend(t[0], t[2], light ? 0.035f : 0.12f), t[0]});
        root.setBackground(ambient);
        getWindow().setStatusBarColor(t[0]);
        getWindow().setNavigationBarColor(t[0]);
        View decor = getWindow().getDecorView();
        int fl = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 23) {
            fl = light ? (fl | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) : (fl & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            fl = light ? (fl | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : (fl & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        decor.setSystemUiVisibility(fl);

        for (View c : cardViews) {
            c.setBackground(cardBg(t[1], 24));
            c.setElevation(dp(light ? 3 : 6));
        }
        GradientDrawable nb = new GradientDrawable();
        nb.setColor(alpha(t[1], light ? 246 : 232));
        nb.setStroke(dp(1), alpha(Color.WHITE, light ? 190 : 58));
        float rad = dp(26);
        nb.setCornerRadii(new float[]{rad, rad, rad, rad, 0, 0, 0, 0});
        navBar.setBackground(nb);
        navBar.setElevation(dp(12));

        for (TextView tv : textViews) tv.setTextColor(t[3]);
        for (TextView tv : mutedViews) tv.setTextColor(t[4]);
        for (Button b : accentBtns) styleBtn(b, t[2], onAccentColor());
        for (Button b : plainBtns) styleBtn(b, plainBg(), t[3]);
        if (autoBtn != null) {
            boolean auto = sp.getInt("theme", 0) == -1;
            styleBtn(autoBtn, auto ? t[2] : plainBg(), auto ? onAccentColor() : t[3]);
        }
        for (SeekBar sb : seekBars) {
            sb.setProgressTintList(ColorStateList.valueOf(t[2]));
            sb.setThumbTintList(ColorStateList.valueOf(t[2]));
            sb.setProgressBackgroundTintList(ColorStateList.valueOf(alpha(t[4], 90)));
        }
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] st = {{android.R.attr.state_checked}, {}};
            for (Switch sw : switches) {
                sw.setThumbTintList(new ColorStateList(st, new int[]{t[2], light ? 0xFFFFFFFF : t[4]}));
                sw.setTrackTintList(new ColorStateList(st, new int[]{alpha(t[2], 110), alpha(t[4], 80)}));
            }
        }
        for (Map.Entry<ImageView, int[]> e : accentTileMap.entrySet()) {
            int[] spec = e.getValue();
            ImageView iv = e.getKey();
            Drawable d = getDrawable(spec[0]).mutate();
            d.setTint(t[2]);
            iv.setImageDrawable(d);
            iv.setBackground(roundedBg(alpha(t[2], 38), spec[1]));
        }
        for (View dv : dividerViews) dv.setBackgroundColor(alpha(t[4], 45));
        for (Map.Entry<ImageButton, int[]> e : tintMap.entrySet()) {
            int[] spec = e.getValue();
            if (spec == null) continue;
            int color = spec[1] == 0 ? t[3] : (spec[1] == 1 ? t[4] : t[2]);
            Drawable d = getDrawable(spec[0]).mutate();
            d.setTint(color);
            e.getKey().setImageDrawable(d);
            e.getKey().setBackground(new RippleDrawable(
                ColorStateList.valueOf(alpha(t[2], 55)),
                roundedBg(alpha(t[2], 20), 15), null));
        }
        for (ListView lv : listViews) {
            lv.setSelector(new RippleDrawable(ColorStateList.valueOf(alpha(t[2], 45)), null, new ColorDrawable(Color.WHITE)));
        }
        if (libraryCountLabel != null) stylePill(libraryCountLabel, t[2]);
        if (searchBox != null) {
            Drawable sd = getDrawable(R.drawable.ic_search).mutate();
            sd.setTint(t[4]);
            int sz = dp(20);
            sd.setBounds(0, 0, sz, sz);
            searchBox.setCompoundDrawables(sd, null, null, null);
            searchBox.setCompoundDrawablePadding(dp(10));
            searchBox.setHintTextColor(t[4]);
            searchBox.setBackground(roundedBg(plainBg(), 24));
            searchBox.setPadding(dp(16), dp(10), dp(16), dp(10));
        }
        // theme swatches: background colour with an accent dot
        for (int i = 0; i < swatchViews.size() && i < THEMES.length; i++) {
            int[] th = THEMES[i];
            GradientDrawable outer = new GradientDrawable();
            outer.setShape(GradientDrawable.OVAL);
            outer.setColor(th[0]);
            outer.setStroke(i == themeIdx ? dp(3) : dp(1), i == themeIdx ? th[2] : alpha(t[4], 120));
            GradientDrawable inner = new GradientDrawable();
            inner.setShape(GradientDrawable.OVAL);
            inner.setColor(th[2]);
            LayerDrawable ld = new LayerDrawable(new Drawable[]{outer, inner});
            ld.setLayerInset(1, dp(11), dp(11), dp(11), dp(11));
            swatchViews.get(i).setBackground(ld);
        }
        refreshFontChips();
        showPage(currentPage);
    }

    private void applyFont() {
        int f = fontIdx();
        Typeface body = bodyFace(f);
        Typeface head = headFace(f);
        Typeface btn = mediumFace(f);
        for (TextView tv : textViews) tv.setTypeface(body);
        for (TextView tv : mutedViews) tv.setTypeface(body);
        for (TextView tv : headingViews) tv.setTypeface(head);
        for (Button b : accentBtns) b.setTypeface(btn);
        for (Button b : plainBtns) b.setTypeface(btn);
        if (autoBtn != null) autoBtn.setTypeface(btn);
        refreshFontChips();
        notifyAllAdapters();
        showPage(currentPage);
    }

    private void notifyAllAdapters() {
        if (songAdapter != null) songAdapter.notifyDataSetChanged();
        if (favAdapter != null) favAdapter.notifyDataSetChanged();
        if (recentAdapter != null) recentAdapter.notifyDataSetChanged();
        if (playlistAdapter != null) playlistAdapter.notifyDataSetChanged();
        if (plSongAdapter != null) plSongAdapter.notifyDataSetChanged();
        if (homeRecentAdapter != null) homeRecentAdapter.notifyDataSetChanged();
        if (homeFavAdapter != null) homeFavAdapter.notifyDataSetChanged();
    }

    // ---------- polling UI refresh ----------

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            PlayerService s = PlayerService.instance;
            if (s != null) {
                if (!pushedStateToService) {
                    pushedStateToService = true;
                    s.splitMode = sp.getBoolean("split", false);
                    s.volA = sp.getFloat("volA", 1f);
                    s.volB = sp.getFloat("volB", 1f);
                    s.balA = sp.getFloat("balA", 0f);
                    s.balB = sp.getFloat("balB", 0f);
                    s.applyVolumes();
                    s.applyFx();
                }
                refreshDeck(0, s);
                refreshDeck(1, s);
                if (sleepStatus != null) {
                    if (s.sleepAtMs > 0) {
                        long remain = (s.sleepAtMs - System.currentTimeMillis()) / 60000;
                        sleepStatus.setText("Sleep timer: music stops in about " + Math.max(remain, 0) + " min");
                    } else sleepStatus.setText("Sleep timer is off");
                }
            }
            // video progress
            if (videoView != null && videoUri != null && !videoDragging) {
                try {
                    int dur = videoView.getDuration();
                    int pos = videoView.getCurrentPosition();
                    if (dur > 0) {
                        videoSeek.setMax(dur);
                        videoSeek.setProgress(pos);
                        videoTimeCur.setText(fmt(pos));
                        videoTimeTot.setText(fmt(dur));
                    }
                    boolean playing = videoView.isPlaying();
                    if (playing != videoPlaying) {
                        videoPlaying = playing;
                        videoPlayBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                    }
                } catch (Exception ignored) {}
            }
            poller.postDelayed(this, 500);
        }
    };

    private void refreshDeck(int deck, PlayerService s) {
        android.media.MediaPlayer mp = deck == 0 ? s.deckA : s.deckB;
        boolean loaded = deck == 0 ? s.loadedA : s.loadedB;
        String title = deck == 0 ? s.titleA : s.titleB;
        Uri uri = deck == 0 ? s.uriA : s.uriB;
        boolean playing = s.isPlaying(mp);

        if (loaded && title != null && !title.isEmpty()) {
            String[] parts = splitTitle(title);
            deckTitle[deck].setText(parts[0]);
            deckArtist[deck].setText(parts[1].isEmpty() ? "Unknown artist" : parts[1]);
            deckStatus[deck].setText(playing ? "Playing" : "Paused");
            stylePill(deckStatus[deck], playing ? theme()[2] : theme()[4]);
            homeDeckTitle[deck].setText(parts[0]);
            homeDeckArtist[deck].setText(parts[1].isEmpty() ? "Unknown artist" : parts[1]);
        } else {
            deckTitle[deck].setText("No track loaded");
            deckArtist[deck].setText("Load a song to start listening");
            homeDeckTitle[deck].setText("No track loaded");
            homeDeckArtist[deck].setText("Pick a song from the Decks tab");
            deckStatus[deck].setText("No track");
            stylePill(deckStatus[deck], theme()[4]);
        }
        int icon = playing ? R.drawable.ic_pause : R.drawable.ic_play;
        deckPlay[deck].setImageResource(icon);
        homeDeckPlay[deck].setImageResource(icon);

        // shuffle / repeat tints by state
        boolean sh = deck == 0 ? s.shuffleA : s.shuffleB;
        int rp = deck == 0 ? s.repeatA : s.repeatB;
        setIconTint(deckShuffle[deck], R.drawable.ic_shuffle, sh ? theme()[2] : theme()[4]);
        setIconTint(deckRepeat[deck], rp == 2 ? R.drawable.ic_repeat_one : R.drawable.ic_repeat, rp != 0 ? theme()[2] : theme()[4]);

        if (uri != null) {
            String key = uri.toString();
            if (!key.equals(lastArtUri[deck])) {
                lastArtUri[deck] = key;
                loadArt(deck, uri);
            }
        }
        if (mp != null && loaded && !dragging[deck]) {
            try {
                int dur = mp.getDuration();
                int pos = mp.getCurrentPosition();
                if (dur > 0) {
                    deckSeek[deck].setMax(dur);
                    deckSeek[deck].setProgress(pos);
                    deckTimeCur[deck].setText(fmt(pos));
                    deckTimeTot[deck].setText(fmt(dur));
                }
            } catch (Exception ignored) {}
        }
    }

    private void showArt(int deck, Bitmap bmp) {
        ImageView iv = deckArt[deck];
        if (iv == null) return;
        if (bmp != null) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(bmp);
        } else {
            iv.setScaleType(ImageView.ScaleType.CENTER);
            iv.setImageResource(R.drawable.ic_art_placeholder);
        }
    }

    private void setIconTint(ImageButton b, int res, int color) {
        if (b == null) return;
        Drawable d = getDrawable(res).mutate();
        d.setTint(color);
        b.setImageDrawable(d);
    }

    private void loadArt(final int deck, final Uri uri) {
        final String key = uri.toString();
        Bitmap cached;
        synchronized (artCache) { cached = artCache.get(key); }
        if (cached != null) { showArt(deck, cached); return; }
        showArt(deck, null);
        new Thread(() -> {
            Bitmap bmp = null;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(MainActivity.this, uri);
                byte[] data = r.getEmbeddedPicture();
                if (data != null && data.length > 0) {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, bounds);

                    int sample = 1;
                    while (bounds.outWidth / sample > 768 || bounds.outHeight / sample > 768) {
                        sample *= 2;
                    }
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = sample;
                    options.inPreferredConfig = Bitmap.Config.RGB_565;
                    bmp = BitmapFactory.decodeByteArray(data, 0, data.length, options);
                }
            } catch (Exception ignored) {}
            try { r.release(); } catch (Exception ignored) {}
            final Bitmap result = bmp;
            if (result != null) {
                synchronized (artCache) {
                    if (artCache.size() >= 8) artCache.clear();
                    artCache.put(key, result);
                }
            }
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && key.equals(lastArtUri[deck])) {
                    showArt(deck, result);
                }
            });
        }).start();
    }

    private String fmt(int ms) {
        int sec = Math.max(0, ms) / 1000;
        return (sec / 60) + ":" + String.format(Locale.ROOT, "%02d", sec % 60);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
