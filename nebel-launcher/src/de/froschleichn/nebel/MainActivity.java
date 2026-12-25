package de.froschleichn.nebel;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Startbildschirm: Uhr, Datum, Favoriten. Wischen nach oben oeffnet alle Apps. */
public final class MainActivity extends Activity {
    static final int MAX_FAVORITES = 7;
    private static final int DARK = 0xFF51474D;
    private static final int LIGHT = 0xFFD3DDE1;

    /** Erste Belegung, soweit installiert. */
    private static final String[] SUGGESTED = {
            "com.whatsapp", "com.instagram.android", "com.facebook.katana",
            "com.google.android.youtube", "com.android.chrome",
            "com.google.android.dialer", "com.samsung.android.dialer",
            "com.google.android.apps.messaging", "com.google.android.apps.photos",
            "com.android.settings"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> icons = new LruCache<>(400);
    private final List<AppEntry> apps = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final List<String> favorites = new ArrayList<>();

    private SharedPreferences prefs;
    private LauncherApps launcherApps;
    private UserManager userManager;
    private Typeface font;
    private boolean lightText;
    private int loadId;

    private ImageView scenery;
    private LinearLayout home;
    private LinearLayout favoriteList;
    private ClockView clock;
    private TextView date;
    private FrameLayout drawer;
    private LinearLayout drawerColumn;
    private EditText search;
    private ListView list;
    private LetterStrip strip;
    private final AppAdapter adapter = new AppAdapter();

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            refreshTime();
        }
    };

    private final LauncherApps.Callback packageCallback = new LauncherApps.Callback() {
        @Override
        public void onPackageRemoved(String p, UserHandle u) {
            loadApps(false);
        }

        @Override
        public void onPackageAdded(String p, UserHandle u) {
            loadApps(false);
        }

        @Override
        public void onPackageChanged(String p, UserHandle u) {
            loadApps(true);
        }

        @Override
        public void onPackagesAvailable(String[] p, UserHandle u, boolean replacing) {
            loadApps(false);
        }

        @Override
        public void onPackagesUnavailable(String[] p, UserHandle u, boolean replacing) {
            loadApps(false);
        }
    };

    // ---------------------------------------------------------------- Lebenszyklus

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("nebel", MODE_PRIVATE);
        launcherApps = getSystemService(LauncherApps.class);
        userManager = getSystemService(UserManager.class);
        font = getResources().getFont(R.font.label);
        lightText = prefs.getBoolean("lightText", false);
        String saved = prefs.getString("favorites", "");
        if (!saved.isEmpty()) favorites.addAll(Arrays.asList(saved.split("\n")));

        setContentView(buildUi());
        applyLook();
        launcherApps.registerCallback(packageCallback, main);
        loadApps(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, f);
        refreshTime();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(timeReceiver);
        closeDrawer(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        launcherApps.unregisterCallback(packageCallback);
        worker.shutdownNow();
        super.onDestroy();
    }

    /** Home-Taste, waehrend der Launcher schon offen ist. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeDrawer(true);
    }

    /** Ein Startbildschirm beendet sich bei "Zurueck" nicht. */
    @Override
    public void onBackPressed() {
        closeDrawer(true);
    }

    // ---------------------------------------------------------------- Oberflaeche

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private View buildUi() {
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        final int side = Math.round(screenW * .125f);

        SwipeLayout root = new SwipeLayout(this, dp(28), new SwipeLayout.Listener() {
            @Override
            public boolean onSwipe(boolean up, float startX) {
                return handleSwipe(up, startX);
            }
        });

        scenery = new ImageView(this);
        scenery.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(scenery, new FrameLayout.LayoutParams(-1, -1));

        home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showSettings();
                return true;
            }
        });

        // Der Freiraum oben und unten schrumpft, wenn viele Favoriten Platz brauchen.
        home.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 17));

        clock = new ClockView(this, Math.min(screenW, dp(480)) * .195f);
        clock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(new Intent(AlarmClock.ACTION_SHOW_ALARMS));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(side);
        home.addView(clock, lp);

        date = text(16);
        date.setPadding(0, dp(9), dp(12), dp(9));
        date.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Uri.Builder b = CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
                ContentUris.appendId(b, System.currentTimeMillis());
                open(new Intent(Intent.ACTION_VIEW, b.build()));
            }
        });
        lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(side);
        home.addView(date, lp);

        favoriteList = new LinearLayout(this);
        favoriteList.setOrientation(LinearLayout.VERTICAL);
        lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMarginStart(side - dp(10));
        lp.setMarginEnd(side);
        home.addView(favoriteList, lp);
        home.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 20));
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));

        drawer = buildDrawer(side);
        drawer.setVisibility(View.GONE);
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            @SuppressWarnings("deprecation")
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int top = in.getSystemWindowInsetTop(), bottom = in.getSystemWindowInsetBottom();
                home.setPadding(0, top, 0, in.getStableInsetBottom());
                drawerColumn.setPadding(0, top, 0, 0);
                list.setPadding(0, dp(8), 0, bottom + dp(16));
                strip.setPadding(0, top + dp(76), 0, bottom + dp(12));
                return in;
            }
        });
        return root;
    }

    private FrameLayout buildDrawer(int side) {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xD92E2B31);
        frame.setClickable(true);

        drawerColumn = new LinearLayout(this);
        drawerColumn.setOrientation(LinearLayout.VERTICAL);

        search = new EditText(this);
        search.setHint("Apps suchen");
        search.setSingleLine(true);
        search.setTypeface(font);
        search.setTextSize(18);
        search.setTextColor(LIGHT);
        search.setHintTextColor(0x99D3DDE1);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        GradientDrawable field = new GradientDrawable();
        field.setColor(0x26D3DDE1);
        field.setCornerRadius(dp(14));
        search.setBackground(field);
        search.setPadding(dp(18), 0, dp(18), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                filter();
                list.setSelection(0);
            }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (!shown.isEmpty() && search.length() > 0) launch(shown.get(0));
                return true;
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.setMargins(side - dp(10), dp(16), side - dp(10), dp(8));
        drawerColumn.addView(search, lp);

        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                launch(shown.get(pos));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                showAppMenu(shown.get(pos));
                return true;
            }
        });
        lp = new LinearLayout.LayoutParams(-1, 0, 1);
        lp.setMargins(side - dp(10), 0, dp(44), 0);
        drawerColumn.addView(list, lp);
        frame.addView(drawerColumn, new FrameLayout.LayoutParams(-1, -1));

        strip = new LetterStrip(this, font, dp(13), new LetterStrip.Listener() {
            @Override
            public void onLetter(char letter) {
                for (int i = 0; i < shown.size(); i++) {
                    if (shown.get(i).letter() == letter) {
                        list.setSelection(i);
                        return;
                    }
                }
            }
        });
        frame.addView(strip, new FrameLayout.LayoutParams(dp(40), -1, Gravity.RIGHT));
        return frame;
    }

    private TextView text(float sp) {
        TextView t = new TextView(this);
        t.setTypeface(font);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Eine Zeile aus Symbol und Name, fuer Favoriten und App-Liste. */
    private LinearLayout row(int color) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(14));
        row.setBackground(new RippleDrawable(
                ColorStateList.valueOf(color & 0xFFFFFF | 0x33000000), null, mask));
        row.addView(new ImageView(this), new LinearLayout.LayoutParams(dp(38), dp(38)));
        TextView t = text(16);
        t.setTextColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(24));
        row.addView(t, lp);
        return row;
    }

    private void bind(LinearLayout row, AppEntry app, boolean light) {
        ((TextView) row.getChildAt(1)).setText(app.label);
        loadIcon((ImageView) row.getChildAt(0), app, light);
    }

    private void loadIcon(final ImageView view, final AppEntry app, boolean light) {
        final String key = app.key + (light ? "|l" : "|d");
        final int plate = light ? LIGHT : DARK, glyph = light ? DARK : LIGHT;
        view.setTag(key);
        Bitmap hit = icons.get(key);
        view.setImageBitmap(hit);
        if (hit != null || worker.isShutdown()) return;
        final int size = dp(38);
        final int density = getResources().getDisplayMetrics().densityDpi;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap made;
                try {
                    made = IconMaker.make(app.info.getIcon(density), size, plate, glyph);
                } catch (RuntimeException e) {      // z. B. gerade deinstalliert
                    made = IconMaker.make(null, size, plate, glyph);
                }
                final Bitmap icon = made;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        icons.put(key, icon);
                        if (key.equals(view.getTag())) view.setImageBitmap(icon);
                    }
                });
            }
        });
    }

    /** Hintergrund, Textfarbe und Systemleisten nach Einstellung. */
    private void applyLook() {
        if (prefs.getBoolean("systemWallpaper", false)) {
            scenery.setImageDrawable(null);
        } else {
            scenery.setImageResource(R.drawable.nebelwald);
        }
        int color = lightText ? LIGHT : DARK;
        clock.setColor(color);
        date.setTextColor(color);
        showFavorites();
        applyBars(drawer.getVisibility() == View.VISIBLE);
    }

    @SuppressWarnings("deprecation")
    private void applyBars(boolean drawerOpen) {
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!drawerOpen && !lightText) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
    }

    private void refreshTime() {
        clock.refresh();
        Locale l = Locale.getDefault();
        String pattern = DateFormat.getBestDateTimePattern(l, "EEEdMMM");
        date.setText(new SimpleDateFormat(pattern, l).format(new Date()));
    }

    // ---------------------------------------------------------------- App-Liste

    private void loadApps(final boolean iconsChanged) {
        if (worker.isShutdown()) return;
        final int id = ++loadId;
        if (iconsChanged) icons.evictAll();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> found = queryApps();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (id != loadId || isDestroyed()) return;
                        apps.clear();
                        apps.addAll(found);
                        if (!prefs.contains("favorites") && !apps.isEmpty()) suggestFavorites();
                        filter();
                        showFavorites();
                    }
                });
            }
        });
    }

    private List<AppEntry> queryApps() {
        List<AppEntry> found = new ArrayList<>();
        for (UserHandle user : userManager.getUserProfiles()) {
            long serial = userManager.getSerialNumberForUser(user);
            try {
                for (LauncherActivityInfo i : launcherApps.getActivityList(null, user)) {
                    if (!i.getComponentName().getPackageName().equals(getPackageName())) {
                        found.add(new AppEntry(i, serial));
                    }
                }
            } catch (RuntimeException e) {
                // Gesperrtes Profil: ohne dessen Apps weitermachen.
            }
        }
        final Collator order = Collator.getInstance();
        Collections.sort(found, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                boolean ha = a.letter() == '#', hb = b.letter() == '#';
                if (ha != hb) return ha ? 1 : -1;
                return order.compare(a.label, b.label);
            }
        });
        return found;
    }

    private void suggestFavorites() {
        for (String pkg : SUGGESTED) {
            for (AppEntry a : apps) {
                if (favorites.size() < 5 && a.component.getPackageName().equals(pkg)) {
                    favorites.add(a.key);
                    break;
                }
            }
        }
        for (AppEntry a : apps) {
            if (favorites.size() >= 5) break;
            if (!favorites.contains(a.key)) favorites.add(a.key);
        }
        saveFavorites();
    }

    private void saveFavorites() {
        prefs.edit().putString("favorites", TextUtils.join("\n", favorites)).apply();
    }

    private AppEntry find(String key) {
        for (AppEntry a : apps) if (a.key.equals(key)) return a;
        return null;
    }

    private void showFavorites() {
        favoriteList.removeAllViews();
        for (String key : favorites) {
            // Nicht gefundene bleiben gespeichert: evtl. nur gerade im Update.
            final AppEntry app = find(key);
            if (app == null) continue;
            LinearLayout row = row(lightText ? LIGHT : DARK);
            bind(row, app, lightText);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launch(app);
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showAppMenu(app);
                    return true;
                }
            });
            favoriteList.addView(row, new LinearLayout.LayoutParams(-1, dp(59)));
        }
    }

    private void filter() {
        String q = AppEntry.plain(search.getText().toString());
        shown.clear();
        List<AppEntry> later = new ArrayList<>();
        for (AppEntry a : apps) {
            if (a.plain.startsWith(q)) shown.add(a);
            else if (a.plain.contains(q)) later.add(a);
        }
        shown.addAll(later);
        adapter.notifyDataSetChanged();

        StringBuilder letters = new StringBuilder();
        Set<Character> seen = new HashSet<>();
        for (AppEntry a : shown) if (seen.add(a.letter())) letters.append(a.letter());
        strip.setLetters(letters.toString());
        strip.setVisibility(q.isEmpty() ? View.VISIBLE : View.INVISIBLE);
    }

    private final class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int i) {
            return shown.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout row = (LinearLayout) old;
            if (row == null) {
                row = row(LIGHT);
                row.setLayoutParams(new ListView.LayoutParams(-1, dp(56)));
            }
            bind(row, shown.get(i), false);
            return row;
        }
    }

    // ---------------------------------------------------------------- Gesten

    private boolean handleSwipe(boolean up, float startX) {
        boolean open = drawer.getVisibility() == View.VISIBLE;
        if (!open && up) {
            openDrawer();
            return true;
        }
        if (open && !up && startX < strip.getLeft() && !list.canScrollVertically(-1)) {
            closeDrawer(true);
            return true;
        }
        return false;
    }

    private void openDrawer() {
        list.setSelection(0);
        drawer.animate().cancel();
        drawer.setVisibility(View.VISIBLE);
        drawer.setAlpha(0);
        drawer.setTranslationY(dp(60));
        drawer.animate().alpha(1).translationY(0).setDuration(180).withEndAction(null);
        home.animate().alpha(0).setDuration(120);
        applyBars(true);
    }

    private void closeDrawer(boolean animate) {
        if (drawer.getVisibility() != View.VISIBLE) return;
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(drawer.getWindowToken(), 0);
        search.setText("");
        search.clearFocus();
        drawer.animate().cancel();
        home.animate().cancel();
        applyBars(false);
        if (!animate) {
            drawer.setVisibility(View.GONE);
            home.setAlpha(1);
            return;
        }
        home.animate().alpha(1).setDuration(160);
        drawer.animate().alpha(0).translationY(dp(60)).setDuration(160)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        drawer.setVisibility(View.GONE);
                    }
                });
    }

    // ---------------------------------------------------------------- Aktionen

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void open(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("Dafür ist keine passende App installiert");
        }
    }

    private void launch(AppEntry app) {
        try {
            launcherApps.startMainActivity(app.component, app.user, null, null);
        } catch (RuntimeException e) {
            toast(app.label + " lässt sich nicht öffnen");
        }
    }

    private void showAppMenu(final AppEntry app) {
        final int pos = favorites.indexOf(app.key);
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (pos < 0) {
            items.add("Zum Startbildschirm hinzufügen");
            actions.add(new Runnable() {
                @Override
                public void run() {
                    addFavorite(app);
                }
            });
        } else {
            if (neighbour(pos, -1) >= 0) {
                items.add("Nach oben");
                actions.add(move(pos, neighbour(pos, -1)));
            }
            if (neighbour(pos, 1) >= 0) {
                items.add("Nach unten");
                actions.add(move(pos, neighbour(pos, 1)));
            }
            items.add("Vom Startbildschirm entfernen");
            actions.add(new Runnable() {
                @Override
                public void run() {
                    favorites.remove(app.key);
                    saveFavorites();
                    showFavorites();
                }
            });
        }
        items.add("App-Info");
        actions.add(new Runnable() {
            @Override
            public void run() {
                try {
                    launcherApps.startAppDetailsActivity(app.component, app.user, null, null);
                } catch (RuntimeException e) {
                    toast("App-Info ist nicht verfügbar");
                }
            }
        });
        items.add("Deinstallieren");
        actions.add(new Runnable() {
            @Override
            public void run() {
                open(new Intent(Intent.ACTION_DELETE,
                        Uri.fromParts("package", app.component.getPackageName(), null))
                        .putExtra(Intent.EXTRA_USER, app.user));
            }
        });
        menu(app.label, items, actions);
    }

    private void addFavorite(AppEntry app) {
        int visible = 0;
        for (String k : favorites) if (find(k) != null) visible++;
        if (visible >= MAX_FAVORITES) {
            toast("Es passen höchstens " + MAX_FAVORITES + " Apps auf den Startbildschirm");
            return;
        }
        favorites.add(app.key);
        saveFavorites();
        showFavorites();
        toast(app.label + " ist jetzt auf dem Startbildschirm");
    }

    /** Naechster sichtbarer Favorit in Richtung step, sonst -1. */
    private int neighbour(int pos, int step) {
        for (int i = pos + step; i >= 0 && i < favorites.size(); i += step) {
            if (find(favorites.get(i)) != null) return i;
        }
        return -1;
    }

    private Runnable move(final int from, final int to) {
        return new Runnable() {
            @Override
            public void run() {
                Collections.swap(favorites, from, to);
                saveFavorites();
                showFavorites();
            }
        };
    }

    private void showSettings() {
        final boolean system = prefs.getBoolean("systemWallpaper", false);
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        items.add("Als Standard-Launcher festlegen");
        actions.add(new Runnable() {
            @Override
            public void run() {
                chooseDefaultLauncher();
            }
        });
        items.add(system ? "Nebelwald als Hintergrund" : "Eigenes Hintergrundbild verwenden");
        actions.add(new Runnable() {
            @Override
            public void run() {
                prefs.edit().putBoolean("systemWallpaper", !system).apply();
                applyLook();
                if (!system) {
                    open(Intent.createChooser(
                            new Intent(Intent.ACTION_SET_WALLPAPER), "Hintergrundbild wählen"));
                }
            }
        });
        items.add("Nebelwald auf den Sperrbildschirm");
        actions.add(new Runnable() {
            @Override
            public void run() {
                setLockScreen();
            }
        });
        items.add(lightText ? "Dunkle Schrift und Symbole" : "Helle Schrift und Symbole");
        actions.add(new Runnable() {
            @Override
            public void run() {
                lightText = !lightText;
                prefs.edit().putBoolean("lightText", lightText).apply();
                applyLook();
            }
        });
        menu("Nebel Launcher", items, actions);
    }

    private void menu(String title, List<String> items, final List<Runnable> actions) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        actions.get(which).run();
                    }
                })
                .show();
    }

    private void chooseDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                    toast("Nebel ist schon dein Standard-Launcher");
                } else {
                    startActivityForResult(
                            roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1);
                }
                return;
            }
        }
        open(new Intent(Settings.ACTION_HOME_SETTINGS));
    }

    private void setLockScreen() {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok;
                try (InputStream in = getResources().openRawResource(R.drawable.nebelwald)) {
                    WallpaperManager.getInstance(MainActivity.this)
                            .setStream(in, null, true, WallpaperManager.FLAG_LOCK);
                    ok = true;
                } catch (Exception e) {
                    ok = false;
                }
                final boolean done = ok;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        toast(done ? "Sperrbildschirm geändert"
                                : "Der Sperrbildschirm ließ sich nicht ändern");
                    }
                });
            }
        });
    }
}
