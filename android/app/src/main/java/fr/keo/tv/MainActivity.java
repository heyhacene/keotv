package fr.keo.tv;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    static final String TAG = "KeoTV";
    final ExecutorService bgExecutor = Executors.newFixedThreadPool(4);
    KeoDatabase db;
    final XtreamClient xtreamClient = new XtreamClient();
    final Handler mainHandler = new Handler(Looper.getMainLooper());

    // UI elements - Header & Sidebar
    private TextView tvSectionTitle;
    TextView tvStatusBadge;
    TextView tvHeaderSyncInfo;
    private TextView tvBouquetsHeader;
    private TextView tvChannelsHeader;
    private EditText etSearch;

    // Sidebar navigation buttons (v1.3 Layout)
    private Button btnNavLive;
    private Button btnNavReplay;
    private Button btnNavVod;
    private Button btnNavSeries;
    private Button btnNavFavs;
    private Button btnNavSearch;
    private Button btnNavSettings;
    private Button btnNavSync;

    // Mobile Portrait tabs compatibility
    private Button tabLive;
    private Button tabReplay;
    private Button tabVod;
    private Button tabSeries;
    private Button tabFavs;
    private Button tabSearch;

    // Content containers
    private View layoutContentSplit;
    private View panelSearch;

    // Global Search UI
    EditText etGlobalSearch;
    private Button btnSearchBackspace;
    private Button btnSearchClear;
    Button btnSearchFilterAll;
    Button btnSearchFilterLive;
    Button btnSearchFilterVod;
    Button btnSearchFilterSeries;
    TextView tvSearchResultsCount;
    RecyclerView recyclerSearchResults;
    ChannelsAdapter searchResultsAdapter;
    String globalSearchFilter = "all";
    private boolean isProgrammaticSearch = false;
    Runnable pendingInputSearchRunnable = null;
    Runnable pendingTmdbSearchRunnable = null;
    private Runnable backspaceRepeatRunnable = null;
    private EditText activeBackspaceTarget = null;
    final java.util.concurrent.atomic.AtomicInteger globalSearchGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    final Handler searchHandler = new Handler(Looper.getMainLooper());

    // Recyclers
    RecyclerView recyclerCategories;
    RecyclerView recyclerChannels;

    // Detail Panel compatibility (if present)
    private TextView tvDetailName;
    private TextView tvDetailGroup;
    private TextView tvDetailResolution;
    private TextView tvDetailEpg;
    private Button btnWatchFullscreen;
    private Button btnToggleFav;
    private Button btnReplay;

    final Map<String, String> epgCurrentTitleCache = new ConcurrentHashMap<>();
    final Map<String, String> epgNextTitleCache = new ConcurrentHashMap<>();
    final Map<String, String> epgPastTitleCache = new ConcurrentHashMap<>();
    final Map<String, List<XtreamClient.EpgProgram>> epgProgramsCache = new ConcurrentHashMap<>();
    final Map<String, XtreamClient.EpgProgram> epgCurrentProgramCache = new ConcurrentHashMap<>();
    final Set<String> pendingEpgRequests = Collections.synchronizedSet(new HashSet<>());
    private Runnable epgDebounceRunnable;

    CategoriesAdapter categoriesAdapter;
    ChannelsAdapter channelsAdapter;

    // TiviMate Live EPG Hero views
    ImageView ivLiveHeroLogo;
    private TextView tvLiveHeroRes;
    private TextView tvLiveHeroBadge;
    private TextView tvLiveHeroTitle;
    private TextView tvLiveHeroTime;
    private ProgressBar pbLiveHeroProgress;
    private TextView tvLiveHeroDesc;

    // TiviMate VOD Hero & Grid views
    private View layoutVodHero;
    private View layoutLiveHeader;
    private View panelBouquets;
    private View sidebar;
    private View headerBar;
    ImageView ivVodHeroBackdrop;
    private TextView tvVodHeroTitle;
    private TextView tvVodHeroQuality;
    private TextView tvVodHeroYear;
    private TextView tvVodHeroDuration;
    private TextView tvVodHeroGenre;
    private TextView tvVodHeroRating;
    private TextView tvVodHeroCast;
    private TextView tvVodHeroDirector;
    private TextView tvVodHeroPlot;
    private TextView tvVodCategoryTitle;
    private TextView tvVodCounter;
    private Button btnVodSearch;
    private Button btnVodBack;

    boolean isVodGridMode = false;
    private long lastBottomReachedTime = 0;
    private long lastTopReachedTime = 0;
    private long lastCategoryBottomTime = 0;
    private long lastCategoryTopTime = 0;
    static final long CAROUSEL_PAUSE_MS = 1000;
    final Handler vodHeroHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingVodHeroRunnable = null;
    final Map<String, JsonObject> vodDetailsCache = new ConcurrentHashMap<>();

    String currentType = "live"; // "live", "replay", "vod", "series", "favs", "search"
    String selectedPlaylistFilterId = null; // null = Toutes les offres actives
    final Map<String, KeoDatabase.PlaylistItem> playlistLookup = new HashMap<>();
    int enabledPlaylistsCount = 0;
    private View layoutPlaylistFilterBar;
    private LinearLayout containerPlaylistPills;
    KeoDatabase.CategoryItem selectedCategory = null;
    KeoDatabase.ChannelItem activeChannel = null;
    final TmdbSearchHelper tmdbSearchHelper = new TmdbSearchHelper(this);
    final VodDetailDialogs vodDetailDialogs = new VodDetailDialogs(this);
    final EpgReplayDialogs epgReplayDialogs = new EpgReplayDialogs(this);
    final CloudSyncController cloudSyncController = new CloudSyncController(this);
    final SettingsDialogs settingsDialogs = new SettingsDialogs(this);
    final PlaylistDialogs playlistDialogs = new PlaylistDialogs(this);
    private boolean isSearching = false;
    String restoredCategoryId = null;
    String restoredChannelId = null;
    private String restoredSearchQuery = null;
    String pendingPostLoadFocusZone = null;

    // Deterministic Focus Tracking & Back-Navigation Snapshots
    String lastValidFocusZone = "categories";
    private long lastIntentionalSidebarFocusMs = 0L;
    private boolean isRestoringFocusGuard = false;
    FocusSnapshot preSettingsSnapshot = null;
    FocusSnapshot prePlayerSnapshot = null;
    FocusSnapshot preSearchSnapshot = null;
    boolean suppressNextDialogDismissRestore = false;

    static class FocusSnapshot {
        final String section;
        final String categoryId;
        final int categoryPos;
        final String channelId;
        final int channelPos;
        final int searchResultPos;
        final String focusZone;
        final int focusedViewId;

        FocusSnapshot(String section, String categoryId, int categoryPos, String channelId, int channelPos,
                      int searchResultPos, String focusZone, int focusedViewId) {
            this.section = section;
            this.categoryId = categoryId;
            this.categoryPos = categoryPos;
            this.channelId = channelId;
            this.channelPos = channelPos;
            this.searchResultPos = searchResultPos;
            this.focusZone = focusZone;
            this.focusedViewId = focusedViewId;
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TlsTrust.init(getApplicationContext());

        if (savedInstanceState != null) {
            String savedType = savedInstanceState.getString("saved_current_type");
            if (savedType != null && !savedType.isEmpty()) {
                currentType = savedType;
            }
            restoredCategoryId = savedInstanceState.getString("saved_category_id");
            restoredChannelId = savedInstanceState.getString("saved_channel_id");
            restoredSearchQuery = savedInstanceState.getString("saved_search_query");
            pendingPostLoadFocusZone = savedInstanceState.getString("saved_focus_zone");
        }

        // Global crash protector to avoid silent exits on Android TV & phone
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            LogSafe.e(TAG, "FATAL CRASH on thread " + thread.getName(), throwable);
            try {
                File crashLog = new File(getFilesDir(), "crash.log");
                try (FileWriter fw = new FileWriter(crashLog, false);
                     PrintWriter pw = new PrintWriter(fw)) {
                    pw.print(LogSafe.formatThrowable(throwable, true));
                    pw.flush();
                }
            } catch (Exception ignored) { LogSafe.w(TAG, "Non-fatal error caught", ignored); }
        });

        try {
            setContentView(R.layout.activity_main);
            View rootMain = findViewById(R.id.root_main);
            if (rootMain != null) {
                ViewCompat.setOnApplyWindowInsetsListener(rootMain, (v, insets) -> {
                    Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return insets;
                });
                ViewCompat.requestApplyInsets(rootMain);
            }
            db = KeoDatabase.getInstance(this);

            initViews();
            setupGlobalFocusGuard();
            if (restoredSearchQuery != null && !restoredSearchQuery.isEmpty()) {
                if (etSearch != null) etSearch.setText(restoredSearchQuery);
                if (etGlobalSearch != null) etGlobalSearch.setText(restoredSearchQuery);
            }
            setupAdapters();
            loadLocalData();
            if (db != null) {
                db.warmUpSearchIndexAsync();
            }

            // Post-launch: check playlist only after window is attached to avoid BadTokenException
            getWindow().getDecorView().post(() -> {
                if (isFinishing() || isDestroyed()) return;
                try {
                    refreshPlaylistCacheAndPills();
                    KeoDatabase.PlaylistItem pl = (db != null) ? db.getActivePlaylist() : null;
                    if (pl != null && ((pl.serverUrl != null && !pl.serverUrl.isEmpty()) || (pl.m3uUrl != null && !pl.m3uUrl.isEmpty()))) {
                        updateHeaderPlaylistInfo(pl);
                        syncCloudSilently();
                        maybeAutoSync(pl);
                    } else {
                        showCloudSyncDialog();
                    }
                } catch (Throwable t) {
                    LogSafe.e(TAG, "Error in post-launch playlist check", t);
                }
            });

            // Delayed silent OTA update check (after 3.5s)
            mainHandler.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                try {
                    UpdateManager.checkForUpdates(MainActivity.this, false);
                } catch (Throwable t) {
                    LogSafe.e(TAG, "Error in background update check", t);
                }
            }, 3500);

        } catch (Throwable t) {
            LogSafe.e(TAG, "Fatal error during MainActivity onCreate", t);
            Toast.makeText(this, "Démarrage KeoTV : " + LogSafe.redact(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void initViews() {
        tvSectionTitle = findViewById(R.id.tv_section_title);
        tvStatusBadge = findViewById(R.id.tv_status_badge);
        tvHeaderSyncInfo = findViewById(R.id.tv_header_sync_info);
        tvBouquetsHeader = findViewById(R.id.tv_bouquets_header);
        tvChannelsHeader = findViewById(R.id.tv_channels_header);
        etSearch = findViewById(R.id.et_search);

        layoutContentSplit = findViewById(R.id.layout_content_split);
        panelSearch = findViewById(R.id.panel_search);

        // Sidebar buttons
        btnNavLive = findViewById(R.id.btn_nav_live);
        btnNavReplay = findViewById(R.id.btn_nav_replay);
        btnNavVod = findViewById(R.id.btn_nav_vod);
        btnNavSeries = findViewById(R.id.btn_nav_series);
        btnNavFavs = findViewById(R.id.btn_nav_favs);
        btnNavSearch = findViewById(R.id.btn_nav_search);
        btnNavSettings = findViewById(R.id.btn_nav_settings);
        btnNavSync = findViewById(R.id.btn_nav_sync);

        // Mobile portrait tabs
        tabLive = findViewById(R.id.tab_live);
        tabReplay = findViewById(R.id.tab_replay);
        tabVod = findViewById(R.id.tab_vod);
        tabSeries = findViewById(R.id.tab_series);
        tabFavs = findViewById(R.id.tab_favs);
        tabSearch = findViewById(R.id.tab_search);

        // Recyclers
        recyclerCategories = findViewById(R.id.recycler_categories);
        recyclerChannels = findViewById(R.id.recycler_channels);

        // Detail panel (if present in layout)
        tvDetailName = findViewById(R.id.tv_detail_name);
        tvDetailGroup = findViewById(R.id.tv_detail_group);
        tvDetailResolution = findViewById(R.id.tv_detail_resolution);
        tvDetailEpg = findViewById(R.id.tv_detail_epg);
        btnWatchFullscreen = findViewById(R.id.btn_watch_fullscreen);
        btnToggleFav = findViewById(R.id.btn_toggle_fav);
        btnReplay = findViewById(R.id.btn_replay);
        if (btnReplay != null) {
            btnReplay.setOnClickListener(v -> showCatchupDialog(activeChannel));
        }

        // Global search panel views
        etGlobalSearch = findViewById(R.id.et_global_search);
        btnSearchBackspace = findViewById(R.id.btn_search_backspace);
        btnSearchClear = findViewById(R.id.btn_search_clear);
        btnSearchFilterAll = findViewById(R.id.btn_search_filter_all);
        btnSearchFilterLive = findViewById(R.id.btn_search_filter_live);
        btnSearchFilterVod = findViewById(R.id.btn_search_filter_vod);
        btnSearchFilterSeries = findViewById(R.id.btn_search_filter_series);
        tvSearchResultsCount = findViewById(R.id.tv_search_results_count);
        recyclerSearchResults = findViewById(R.id.recycler_search_results);

        // TiviMate VOD Hero & Bouquet views
        layoutVodHero = findViewById(R.id.layout_vod_hero);
        layoutLiveHeader = findViewById(R.id.layout_live_header);
        layoutPlaylistFilterBar = findViewById(R.id.layout_playlist_filter_bar);
        containerPlaylistPills = findViewById(R.id.container_playlist_pills);
        panelBouquets = findViewById(R.id.panel_bouquets);
        sidebar = findViewById(R.id.sidebar);
        headerBar = findViewById(R.id.header_bar);

        // TiviMate Live EPG Hero Header views
        ivLiveHeroLogo = findViewById(R.id.iv_live_hero_logo);
        tvLiveHeroRes = findViewById(R.id.tv_live_hero_res);
        tvLiveHeroBadge = findViewById(R.id.tv_live_hero_badge);
        tvLiveHeroTitle = findViewById(R.id.tv_live_hero_title);
        tvLiveHeroTime = findViewById(R.id.tv_live_hero_time);
        pbLiveHeroProgress = findViewById(R.id.pb_live_hero_progress);
        tvLiveHeroDesc = findViewById(R.id.tv_live_hero_desc);

        ivVodHeroBackdrop = findViewById(R.id.iv_vod_hero_backdrop);
        tvVodHeroTitle = findViewById(R.id.tv_vod_hero_title);
        tvVodHeroQuality = findViewById(R.id.tv_vod_hero_quality);
        tvVodHeroYear = findViewById(R.id.tv_vod_hero_year);
        tvVodHeroDuration = findViewById(R.id.tv_vod_hero_duration);
        tvVodHeroGenre = findViewById(R.id.tv_vod_hero_genre);
        tvVodHeroRating = findViewById(R.id.tv_vod_hero_rating);
        tvVodHeroCast = findViewById(R.id.tv_vod_hero_cast);
        tvVodHeroDirector = findViewById(R.id.tv_vod_hero_director);
        tvVodHeroPlot = findViewById(R.id.tv_vod_hero_plot);
        tvVodCategoryTitle = findViewById(R.id.tv_vod_category_title);
        tvVodCounter = findViewById(R.id.tv_vod_counter);
        btnVodSearch = findViewById(R.id.btn_vod_search);
        btnVodBack = findViewById(R.id.btn_vod_back);

        if (btnVodSearch != null) {
            btnVodSearch.setOnClickListener(v -> switchToSearch(""));
        }
        if (btnVodBack != null) {
            btnVodBack.setOnClickListener(v -> exitVodBouquetGrid());
        }

        View.OnKeyListener heroActionKeyListener = (v, keyCode, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    focusChannelsList();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && v == btnVodSearch) {
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && v == btnVodBack) {
                    return true;
                }
            }
            return false;
        };
        if (btnVodSearch != null) btnVodSearch.setOnKeyListener(heroActionKeyListener);
        if (btnVodBack != null) btnVodBack.setOnKeyListener(heroActionKeyListener);

        // Top bar buttons click listeners
        View btnCloud = findViewById(R.id.btn_header_cloud);
        if (btnCloud != null) btnCloud.setOnClickListener(v -> showCloudSyncDialog());

        View btnUpdate = findViewById(R.id.btn_header_update);
        if (btnUpdate != null) btnUpdate.setOnClickListener(v -> UpdateManager.checkForUpdates(this, true));

        View btnSync = findViewById(R.id.btn_header_sync);
        if (btnSync != null) btnSync.setOnClickListener(v -> triggerSync());

        View btnDiagnostic = findViewById(R.id.btn_header_diagnostic);
        if (btnDiagnostic != null) btnDiagnostic.setOnClickListener(v -> showSettingsDialog());

        View btnLogin = findViewById(R.id.btn_header_login);
        if (btnLogin != null) btnLogin.setOnClickListener(v -> showPlaylistsManagerDialog());

        View.OnKeyListener headerBtnKeyListener = (v, keyCode, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (focusPlaylistFilterBar()) {
                        return true;
                    }
                    if ("search".equals(currentType) && etGlobalSearch != null && etGlobalSearch.getVisibility() == View.VISIBLE) {
                        etGlobalSearch.requestFocus();
                    } else if (layoutLiveHeader != null && layoutLiveHeader.getVisibility() == View.VISIBLE && etSearch != null && etSearch.getVisibility() == View.VISIBLE) {
                        etSearch.requestFocus();
                    } else if (channelsAdapter != null && channelsAdapter.getItemCount() > 0 && recyclerChannels != null && recyclerChannels.getVisibility() == View.VISIBLE) {
                        focusChannelsList();
                    } else {
                        focusCategoriesList();
                    }
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && v == btnSync) {
                    focusActiveSidebarButton();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && v == btnLogin) {
                    return true;
                }
            }
            return false;
        };
        if (btnSync != null) btnSync.setOnKeyListener(headerBtnKeyListener);
        if (btnUpdate != null) btnUpdate.setOnKeyListener(headerBtnKeyListener);
        if (btnLogin != null) btnLogin.setOnKeyListener(headerBtnKeyListener);

        // Sidebar Navigation click listeners
        if (btnNavLive != null) btnNavLive.setOnClickListener(v -> switchSection("live"));
        if (btnNavReplay != null) btnNavReplay.setOnClickListener(v -> switchSection("replay"));
        if (btnNavVod != null) btnNavVod.setOnClickListener(v -> switchSection("vod"));
        if (btnNavSeries != null) btnNavSeries.setOnClickListener(v -> switchSection("series"));
        if (btnNavFavs != null) btnNavFavs.setOnClickListener(v -> switchSection("favs"));
        if (btnNavSearch != null) btnNavSearch.setOnClickListener(v -> switchSection("search"));
        if (btnNavSettings != null) btnNavSettings.setOnClickListener(v -> showSettingsDialog());
        if (btnNavSync != null) btnNavSync.setOnClickListener(v -> showCloudSyncDialog());

        // Sidebar D-Pad handler: navigates from sidebar into categories or search; blocks leaking left
        View.OnKeyListener navRightListener = (v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if ("search".equals(currentType) && etGlobalSearch != null) {
                        etGlobalSearch.requestFocus();
                    } else {
                        focusCategoriesList();
                    }
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    return true; // Block escaping left from sidebar
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP && v == btnNavLive) {
                    if (focusHeaderBar()) return true;
                }
            }
            return false;
        };

        if (btnNavLive != null) btnNavLive.setOnKeyListener(navRightListener);
        if (btnNavReplay != null) btnNavReplay.setOnKeyListener(navRightListener);
        if (btnNavVod != null) btnNavVod.setOnKeyListener(navRightListener);
        if (btnNavSeries != null) btnNavSeries.setOnKeyListener(navRightListener);
        if (btnNavFavs != null) btnNavFavs.setOnKeyListener(navRightListener);
        if (btnNavSearch != null) btnNavSearch.setOnKeyListener(navRightListener);
        if (btnNavSettings != null) btnNavSettings.setOnKeyListener(navRightListener);
        if (btnNavSync != null) btnNavSync.setOnKeyListener(navRightListener);

        // Mobile portrait tabs click listeners
        if (tabLive != null) tabLive.setOnClickListener(v -> switchSection("live"));
        if (tabReplay != null) tabReplay.setOnClickListener(v -> switchSection("replay"));
        if (tabVod != null) tabVod.setOnClickListener(v -> switchSection("vod"));
        if (tabSeries != null) tabSeries.setOnClickListener(v -> switchSection("series"));
        if (tabFavs != null) tabFavs.setOnClickListener(v -> switchSection("favs"));
        if (tabSearch != null) tabSearch.setOnClickListener(v -> switchSection("search"));

        // Global Search setup
        if (etGlobalSearch != null) {
            etGlobalSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | android.text.InputType.TYPE_TEXT_VARIATION_FILTER);

            etGlobalSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (!isProgrammaticSearch) {
                        final String text = s != null ? s.toString().trim() : "";
                        final boolean isDeletion = before > count;
                        if (pendingInputSearchRunnable != null) {
                            searchHandler.removeCallbacks(pendingInputSearchRunnable);
                            pendingInputSearchRunnable = null;
                        }
                        if (pendingTmdbSearchRunnable != null) {
                            searchHandler.removeCallbacks(pendingTmdbSearchRunnable);
                            pendingTmdbSearchRunnable = null;
                        }
                        globalSearchGeneration.incrementAndGet();
                        if (text.length() < 2) {
                            // Defer UI update slightly so IME continuous key-repeat on backspace is never interrupted by a layout pass
                            pendingInputSearchRunnable = () -> {
                                if (tvSearchResultsCount != null) {
                                    tvSearchResultsCount.setText(text.isEmpty()
                                            ? "Saisissez un texte pour rechercher dans tous les catalogues."
                                            : "Saisissez au moins 2 caractères pour lancer la recherche.");
                                }
                                if (searchResultsAdapter != null) {
                                    searchResultsAdapter.setItems(new ArrayList<>());
                                }
                            };
                            searchHandler.postDelayed(pendingInputSearchRunnable, isDeletion ? 250 : 80);
                            return;
                        }
                        // Use 850ms debounce on deletion (so holding backspace never triggers intermediate searches)
                        // and 300ms on typing for snappy responsiveness.
                        final long delayMs = isDeletion ? 850L : 300L;
                        final boolean allowPersonEnrichment = !isDeletion;
                        pendingInputSearchRunnable = () -> performGlobalSearch(text, globalSearchFilter, null, false, allowPersonEnrichment);
                        searchHandler.postDelayed(pendingInputSearchRunnable, delayMs);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etGlobalSearch.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                    String q = etGlobalSearch.getText() != null ? etGlobalSearch.getText().toString().trim() : "";
                    performGlobalSearch(q, globalSearchFilter, null, false, true);
                    return true;
                }
                return false;
            });

            etGlobalSearch.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DEL || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) {
                            startContinuousBackspace(etGlobalSearch, 340L);
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP) {
                        stopContinuousBackspace();
                    }
                    return false;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    stopContinuousBackspace();
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        focusSearchFilterOrInput();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (focusHeaderBar()) return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int selEnd = etGlobalSearch.getSelectionEnd();
                        int len = etGlobalSearch.getText() != null ? etGlobalSearch.getText().length() : 0;
                        if (selEnd >= len) {
                            if (btnSearchBackspace != null && btnSearchBackspace.getVisibility() == View.VISIBLE) {
                                btnSearchBackspace.requestFocus();
                                return true;
                            } else if (btnSearchClear != null) {
                                btnSearchClear.requestFocus();
                                return true;
                            }
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        int selStart = etGlobalSearch.getSelectionStart();
                        if (selStart <= 0) {
                            focusActiveSidebarButton();
                            return true;
                        }
                    }
                }
                return false;
            });
        }

        if (btnSearchBackspace != null) {
            btnSearchBackspace.setOnClickListener(v -> {
                deleteOneCharFromEditText(etGlobalSearch);
            });

            btnSearchBackspace.setOnTouchListener((v, event) -> {
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    deleteOneCharFromEditText(etGlobalSearch);
                    startContinuousBackspace(etGlobalSearch, 280L);
                    return true;
                } else if (event.getAction() == android.view.MotionEvent.ACTION_UP
                        || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    stopContinuousBackspace();
                    return true;
                }
                return false;
            });

            btnSearchBackspace.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) stopContinuousBackspace();
            });

            btnSearchBackspace.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) {
                            deleteOneCharFromEditText(etGlobalSearch);
                            startContinuousBackspace(etGlobalSearch, 280L);
                        }
                        return true;
                    } else if (event.getAction() == KeyEvent.ACTION_UP) {
                        stopContinuousBackspace();
                        return true;
                    }
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    stopContinuousBackspace();
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        if (etGlobalSearch != null) {
                            etGlobalSearch.requestFocus();
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (btnSearchClear != null) {
                            btnSearchClear.requestFocus();
                            return true;
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (focusHeaderBar()) return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        focusSearchFilterOrInput();
                        return true;
                    }
                }
                return false;
            });
        }

        if (btnSearchClear != null) {
            btnSearchClear.setOnClickListener(v -> {
                stopContinuousBackspace();
                isProgrammaticSearch = true;
                if (etGlobalSearch != null) etGlobalSearch.setText("");
                isProgrammaticSearch = false;
                performGlobalSearch("", globalSearchFilter);
                if (etGlobalSearch != null) etGlobalSearch.requestFocus();
            });

            btnSearchClear.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        if (btnSearchBackspace != null && btnSearchBackspace.getVisibility() == View.VISIBLE) {
                            btnSearchBackspace.requestFocus();
                            return true;
                        } else if (etGlobalSearch != null) {
                            etGlobalSearch.requestFocus();
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (focusHeaderBar()) return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        focusSearchFilterOrInput();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return true;
                    }
                }
                return false;
            });
        }

        View.OnClickListener filterListener = v -> {
            int id = v.getId();
            if (id == R.id.btn_search_filter_all) globalSearchFilter = "all";
            else if (id == R.id.btn_search_filter_live) globalSearchFilter = "live";
            else if (id == R.id.btn_search_filter_vod) globalSearchFilter = "vod";
            else if (id == R.id.btn_search_filter_series) globalSearchFilter = "series";

            updateSearchFilterTabs();
            String q = (etGlobalSearch != null) ? etGlobalSearch.getText().toString() : "";
            performGlobalSearch(q, globalSearchFilter);
        };

        View.OnKeyListener searchFilterKeyListener = (v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (etGlobalSearch != null) {
                        etGlobalSearch.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (searchResultsAdapter != null && searchResultsAdapter.getItemCount() > 0 && recyclerSearchResults != null) {
                        focusRecyclerViewItem(recyclerSearchResults, 0);
                        return true;
                    }
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (v.getId() == R.id.btn_search_filter_all) {
                        focusActiveSidebarButton();
                        return true;
                    }
                }
            }
            return false;
        };

        if (btnSearchFilterAll != null) {
            btnSearchFilterAll.setOnClickListener(filterListener);
            btnSearchFilterAll.setOnKeyListener(searchFilterKeyListener);
        }
        if (btnSearchFilterLive != null) {
            btnSearchFilterLive.setOnClickListener(filterListener);
            btnSearchFilterLive.setOnKeyListener(searchFilterKeyListener);
        }
        if (btnSearchFilterVod != null) {
            btnSearchFilterVod.setOnClickListener(filterListener);
            btnSearchFilterVod.setOnKeyListener(searchFilterKeyListener);
        }
        if (btnSearchFilterSeries != null) {
            btnSearchFilterSeries.setOnClickListener(filterListener);
            btnSearchFilterSeries.setOnKeyListener(searchFilterKeyListener);
        }

        // Quick in-bouquet search
        if (etSearch != null) {
            etSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | android.text.InputType.TYPE_TEXT_VARIATION_FILTER);

            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    performSearch(s != null ? s.toString() : "");
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etSearch.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DEL || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) {
                            startContinuousBackspace(etSearch, 340L);
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP) {
                        stopContinuousBackspace();
                    }
                    return false;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    stopContinuousBackspace();
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        focusChannelsList();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        int selStart = etSearch.getSelectionStart();
                        if (selStart <= 0) {
                            focusCategoriesList();
                            return true;
                        }
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                            focusRecyclerViewItem(recyclerChannels, channelsAdapter.getItemCount() - 1);
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int selEnd = etSearch.getSelectionEnd();
                        int len = etSearch.getText() != null ? etSearch.getText().length() : 0;
                        if (selEnd >= len) {
                            return true;
                        }
                    }
                }
                return false;
            });
        }

        // Compatibility buttons
        if (btnWatchFullscreen != null) {
            btnWatchFullscreen.setOnClickListener(v -> launchPlayerFullscreen());
        }
        if (btnToggleFav != null) {
            btnToggleFav.setOnClickListener(v -> {
                if (activeChannel != null) {
                    db.toggleFavorite(activeChannel.id);
                    activeChannel.isFav = !activeChannel.isFav;
                    updateFavButtonLabel(activeChannel.isFav);
                    channelsAdapter.notifyDataSetChanged();
                    pushAccountsToCloud(false);
                }
            });
        }

        updateSidebarHighlights();
    }

    private void deleteOneCharFromEditText(EditText target) {
        if (target == null) return;
        Editable editable = target.getText();
        if (editable == null || editable.length() == 0) return;
        int selStart = target.getSelectionStart();
        int selEnd = target.getSelectionEnd();
        if (selStart < 0 || selEnd < 0) {
            int len = editable.length();
            editable.delete(len - 1, len);
            target.setSelection(editable.length());
        } else if (selStart != selEnd) {
            int min = Math.min(selStart, selEnd);
            int max = Math.max(selStart, selEnd);
            editable.delete(min, max);
            target.setSelection(min);
        } else if (selStart > 0) {
            editable.delete(selStart - 1, selStart);
            target.setSelection(selStart - 1);
        } else if (editable.length() > 0) {
            int len = editable.length();
            editable.delete(len - 1, len);
            target.setSelection(editable.length());
        }
    }

    private void startContinuousBackspace(final EditText target, long initialDelayMs) {
        stopContinuousBackspace();
        if (target == null) return;
        activeBackspaceTarget = target;
        backspaceRepeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (activeBackspaceTarget == null || isFinishing() || isDestroyed()) return;
                Editable ed = activeBackspaceTarget.getText();
                if (ed == null || ed.length() == 0) {
                    stopContinuousBackspace();
                    return;
                }
                deleteOneCharFromEditText(activeBackspaceTarget);
                searchHandler.postDelayed(this, 60L);
            }
        };
        searchHandler.postDelayed(backspaceRepeatRunnable, initialDelayMs);
    }

    private void stopContinuousBackspace() {
        if (backspaceRepeatRunnable != null) {
            searchHandler.removeCallbacks(backspaceRepeatRunnable);
            backspaceRepeatRunnable = null;
        }
        activeBackspaceTarget = null;
    }

    int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    private final java.util.concurrent.atomic.AtomicInteger sectionLoadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final java.util.concurrent.atomic.AtomicInteger categoryLoadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    volatile boolean wantFocusChannelsOnCategoryLoad = false;

    public void switchSection(String section) {
        stopContinuousBackspace();
        if ("search".equals(section) && !"search".equals(currentType)) {
            if (preSearchSnapshot == null) {
                preSearchSnapshot = captureCurrentFocusSnapshot();
            }
        } else if (!"search".equals(section)) {
            preSearchSnapshot = null;
        }
        currentType = section;
        if ("favs".equals(section)) {
            selectedPlaylistFilterId = null;
        }
        refreshPlaylistCacheAndPills();
        updateSidebarHighlights();
        sectionLoadGeneration.incrementAndGet();
        categoryLoadGeneration.incrementAndGet();
        mainHandler.removeCallbacks(categoryDebounceRunnable);
        pendingCategoryToLoad = null;
        wantFocusChannelsOnCategoryLoad = false;

        if ("search".equals(section)) {
            exitVodBouquetGrid();
            if (panelSearch != null) panelSearch.setVisibility(View.VISIBLE);
            if (layoutContentSplit != null) layoutContentSplit.setVisibility(View.GONE);
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_search));
            updateSearchFilterTabs();
            if (etGlobalSearch != null) {
                etGlobalSearch.requestFocus();
            }
            return;
        }

        if (panelSearch != null) panelSearch.setVisibility(View.GONE);
        if (layoutContentSplit != null) layoutContentSplit.setVisibility(View.VISIBLE);
        if (pendingInputSearchRunnable != null) {
            searchHandler.removeCallbacks(pendingInputSearchRunnable);
            pendingInputSearchRunnable = null;
        }
        if (pendingTmdbSearchRunnable != null) {
            searchHandler.removeCallbacks(pendingTmdbSearchRunnable);
            pendingTmdbSearchRunnable = null;
        }
        globalSearchGeneration.incrementAndGet();

        boolean isLandscapeSplit = findViewById(R.id.sidebar) != null;
        boolean isVod = "vod".equals(section) || "series".equals(section);
        int spanCount = isLandscapeSplit ? 5 : 3;

        isVodGridMode = false;
        if (isLandscapeSplit) {
            if (sidebar != null) sidebar.setVisibility(View.VISIBLE);
            if (panelBouquets != null) panelBouquets.setVisibility(View.VISIBLE);
            if (headerBar != null) headerBar.setVisibility(View.VISIBLE);
        }

        // Clear existing items BEFORE changing grid/list mode so Live TV channel logos never flash inside VOD cards
        if (channelsAdapter != null) {
            channelsAdapter.setItems(new ArrayList<>());
        }
        if (categoriesAdapter != null) {
            categoriesAdapter.setItems(new ArrayList<>());
        }

        if (recyclerChannels != null && channelsAdapter != null) {
            channelsAdapter.setVodGridMode(isVod, spanCount);
            if (isVod) {
                recyclerChannels.setLayoutManager(new GridLayoutManager(this, spanCount));
                if (layoutLiveHeader != null) layoutLiveHeader.setVisibility(View.GONE);
                if (layoutVodHero != null) layoutVodHero.setVisibility(View.VISIBLE);
            } else {
                recyclerChannels.setLayoutManager(new LinearLayoutManager(this));
                if (layoutVodHero != null) layoutVodHero.setVisibility(View.GONE);
                if (layoutLiveHeader != null) layoutLiveHeader.setVisibility(View.VISIBLE);
            }
        }

        if ("replay".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_replay));
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText(getString(R.string.header_bouquets_replay));
            if (tvChannelsHeader != null) tvChannelsHeader.setText(getString(R.string.header_channels_replay));
        } else if ("vod".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_vod));
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText(getString(R.string.header_bouquets_vod));
            if (tvChannelsHeader != null) tvChannelsHeader.setText(getString(R.string.header_channels_vod));
        } else if ("series".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_series));
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText(getString(R.string.header_bouquets_series));
            if (tvChannelsHeader != null) tvChannelsHeader.setText(getString(R.string.header_channels_series));
        } else if ("favs".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_favs));
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText(getString(R.string.header_bouquets_favs));
            if (tvChannelsHeader != null) tvChannelsHeader.setText(getString(R.string.header_channels_favs));
        } else {
            if (tvSectionTitle != null) tvSectionTitle.setText(getString(R.string.section_live));
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText(getString(R.string.header_bouquets_tv));
            if (tvChannelsHeader != null) tvChannelsHeader.setText(getString(R.string.header_channels_tv));
        }

        loadLocalData();
    }

    void switchToSearch(String query) {
        switchToSearch(query, null);
    }

    void switchToSearch(String query, KeoDatabase.ChannelItem sourceItemToIndex) {
        if (!"search".equals(currentType)) {
            preSearchSnapshot = new FocusSnapshot(
                    currentType,
                    selectedCategory != null ? selectedCategory.id : null,
                    categoriesAdapter != null ? categoriesAdapter.getSelectedPos() : 0,
                    activeChannel != null ? activeChannel.id : (sourceItemToIndex != null ? sourceItemToIndex.id : null),
                    channelsAdapter != null ? channelsAdapter.getSelectedPos() : 0,
                    0,
                    "channels",
                    View.NO_ID
            );
        }
        switchSection("search");
        globalSearchFilter = "all";
        updateSearchFilterTabs();
        isProgrammaticSearch = true;
        if (etGlobalSearch != null) {
            etGlobalSearch.setText(query != null ? query : "");
            if (query != null && !query.isEmpty()) {
                etGlobalSearch.setSelection(query.length());
            }
        }
        isProgrammaticSearch = false;
        boolean isPersonChipClick = (sourceItemToIndex != null) || (query != null && !query.trim().isEmpty());
        performGlobalSearch(query != null ? query : "", "all", sourceItemToIndex, isPersonChipClick, true);
    }

    private void updateSidebarHighlights() {
        if (btnNavLive != null) btnNavLive.setSelected("live".equals(currentType));
        if (btnNavReplay != null) btnNavReplay.setSelected("replay".equals(currentType));
        if (btnNavVod != null) btnNavVod.setSelected("vod".equals(currentType));
        if (btnNavSeries != null) btnNavSeries.setSelected("series".equals(currentType));
        if (btnNavFavs != null) btnNavFavs.setSelected("favs".equals(currentType));
        if (btnNavSearch != null) btnNavSearch.setSelected("search".equals(currentType));

        // Mobile tabs highlight
        if (tabLive != null) tabLive.setSelected("live".equals(currentType));
        if (tabReplay != null) tabReplay.setSelected("replay".equals(currentType));
        if (tabVod != null) tabVod.setSelected("vod".equals(currentType));
        if (tabSeries != null) tabSeries.setSelected("series".equals(currentType));
        if (tabFavs != null) tabFavs.setSelected("favs".equals(currentType));
        if (tabSearch != null) tabSearch.setSelected("search".equals(currentType));
    }

    private void updateSearchFilterTabs() {
        if (btnSearchFilterAll != null) btnSearchFilterAll.setSelected("all".equals(globalSearchFilter));
        if (btnSearchFilterLive != null) btnSearchFilterLive.setSelected("live".equals(globalSearchFilter));
        if (btnSearchFilterVod != null) btnSearchFilterVod.setSelected("vod".equals(globalSearchFilter));
        if (btnSearchFilterSeries != null) btnSearchFilterSeries.setSelected("series".equals(globalSearchFilter));
    }


    void performGlobalSearch(String query, String filter) {
        tmdbSearchHelper.performGlobalSearch(query, filter);
    }

    void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex) {
        tmdbSearchHelper.performGlobalSearch(query, filter, sourceItemToIndex);
    }

    void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex,
                             final boolean forcePersonSearch, final boolean allowTmdbPersonEnrichment) {
        tmdbSearchHelper.performGlobalSearch(query, filter, sourceItemToIndex, forcePersonSearch, allowTmdbPersonEnrichment);
    }

    private void updateFavButtonLabel(boolean isFav) {
        if (btnToggleFav == null) return;
        boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) {
            btnToggleFav.setText(isFav ? "★ Retirer des favoris" : "⭐ Ajouter aux favoris");
        } else {
            btnToggleFav.setText(isFav ? "★" : "⭐");
        }
    }

    private void performSearch(String query) {
        String q = query.trim();
        if (q.isEmpty()) {
            isSearching = false;
            if (tvChannelsHeader != null) {
                tvChannelsHeader.setText(selectedCategory != null ? selectedCategory.name.toUpperCase() : "CHAÎNES DU BOUQUET");
            }
            if (selectedCategory != null) {
                selectCategory(selectedCategory);
            }
        } else {
            isSearching = true;
            bgExecutor.execute(() -> {
                final List<KeoDatabase.ChannelItem> results = db.searchChannels(q, "replay".equals(currentType) ? "live" : currentType, selectedPlaylistFilterId);
                runOnUiThread(() -> {
                    if (tvChannelsHeader != null) {
                        tvChannelsHeader.setText("RÉSULTATS (" + results.size() + ")");
                    }
                    channelsAdapter.setItems(results);
                    if (!results.isEmpty()) {
                        activeChannel = results.get(0);
                    }
                });
            });
        }
    }

    private void setupAdapters() {
        boolean isLandscapeSplit = findViewById(R.id.sidebar) != null;
        if (isLandscapeSplit) {
            // Vertical bouquet list on Android TV and mobile landscape split view
            recyclerCategories.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));
        } else {
            // Horizontal bouquet chips on mobile phones in portrait
            recyclerCategories.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        }
        recyclerCategories.setNestedScrollingEnabled(true);
        recyclerCategories.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        recyclerCategories.setItemAnimator(null);
        recyclerCategories.setFocusable(true);
        recyclerCategories.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        recyclerCategories.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && recyclerCategories.getFocusedChild() == null && categoriesAdapter != null && categoriesAdapter.getItemCount() > 0) {
                focusCategoriesList();
            }
        });

        categoriesAdapter = new CategoriesAdapter(this);
        recyclerCategories.setAdapter(categoriesAdapter);

        boolean isVod = "vod".equals(currentType) || "series".equals(currentType);
        int spanCount = isLandscapeSplit ? 5 : 3;
        if (isVod) {
            recyclerChannels.setLayoutManager(new GridLayoutManager(this, spanCount));
        } else {
            recyclerChannels.setLayoutManager(new LinearLayoutManager(this));
        }
        recyclerChannels.setNestedScrollingEnabled(true);
        recyclerChannels.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        recyclerChannels.setItemAnimator(null);
        recyclerChannels.setFocusable(true);
        recyclerChannels.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        recyclerChannels.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && recyclerChannels.getFocusedChild() == null && channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                focusChannelsList();
            }
        });
        channelsAdapter = new ChannelsAdapter(this);
        channelsAdapter.setVodGridMode(isVod, spanCount);
        recyclerChannels.setAdapter(channelsAdapter);

        if (recyclerSearchResults != null) {
            recyclerSearchResults.setLayoutManager(new LinearLayoutManager(this));
            recyclerSearchResults.setNestedScrollingEnabled(true);
            recyclerSearchResults.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
            recyclerSearchResults.setItemAnimator(null);
            recyclerSearchResults.setFocusable(true);
            recyclerSearchResults.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            recyclerSearchResults.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && recyclerSearchResults.getFocusedChild() == null && searchResultsAdapter != null && searchResultsAdapter.getItemCount() > 0) {
                    int target = Math.max(0, Math.min(searchResultsAdapter.getSelectedPos(), searchResultsAdapter.getItemCount() - 1));
                    focusRecyclerViewItem(recyclerSearchResults, target);
                }
            });
            searchResultsAdapter = new ChannelsAdapter(this);
            recyclerSearchResults.setAdapter(searchResultsAdapter);
        }
    }

    private boolean isDescendantOf(View child, View parent) {
        if (child == null || parent == null) return false;
        if (child == parent) return true;
        android.view.ViewParent p = child.getParent();
        while (p instanceof View) {
            if (p == parent) return true;
            p = p.getParent();
        }
        return false;
    }

    private String detectFocusZone(View v) {
        if (v == null) return null;
        if (isDescendantOf(v, recyclerChannels)) return "channels";
        if (isDescendantOf(v, recyclerCategories)) return "categories";
        if (isDescendantOf(v, recyclerSearchResults)) return "search_results";
        if (v == etGlobalSearch || v == btnSearchBackspace || v == btnSearchClear) return "search_input";
        if (v == btnSearchFilterAll || v == btnSearchFilterLive || v == btnSearchFilterVod || v == btnSearchFilterSeries) return "search_filters";
        if (v == etSearch) return "live_search";
        if (isDescendantOf(v, headerBar)) return "header";
        if (isDescendantOf(v, sidebar)) return "sidebar";
        return null;
    }

    private void setupGlobalFocusGuard() {
        try {
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
                if (isRestoringFocusGuard || isFinishing() || isDestroyed() || newFocus == null) return;
                String newZone = detectFocusZone(newFocus);
                String oldZone = detectFocusZone(oldFocus);

                if (newFocus == btnNavLive) {
                    long now = System.currentTimeMillis();
                    boolean intentional = (now - lastIntentionalSidebarFocusMs < 350L)
                            || "sidebar".equals(oldZone)
                            || "header".equals(oldZone);
                    if (!intentional && !"sidebar".equals(lastValidFocusZone)) {
                        isRestoringFocusGuard = true;
                        try {
                            restoreFocusToZone(lastValidFocusZone);
                        } finally {
                            isRestoringFocusGuard = false;
                        }
                        return;
                    }
                }

                if (newZone != null) {
                    lastValidFocusZone = newZone;
                }
            });
        } catch (Exception ignored) { LogSafe.w(TAG, "Non-fatal error caught", ignored); }
    }

    private void restoreFocusToZone(String zone) {
        if ("search".equals(currentType)) {
            if ("search_results".equals(zone) && searchResultsAdapter != null && searchResultsAdapter.getItemCount() > 0) {
                focusRecyclerViewItem(recyclerSearchResults, searchResultsAdapter.getSelectedPos());
            } else if ("search_filters".equals(zone)) {
                focusSearchFilterOrInput();
            } else if (etGlobalSearch != null) {
                etGlobalSearch.requestFocus();
            }
            return;
        }
        if ("channels".equals(zone) && channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
            focusChannelsList();
        } else if ("live_search".equals(zone) && etSearch != null && etSearch.getVisibility() == View.VISIBLE) {
            etSearch.requestFocus();
        } else if (categoriesAdapter != null && categoriesAdapter.getItemCount() > 0) {
            focusCategoriesList();
        } else {
            focusActiveSidebarButton();
        }
    }

    FocusSnapshot captureCurrentFocusSnapshot() {
        View cur = getCurrentFocus();
        String zone = detectFocusZone(cur);
        if (zone == null) {
            zone = lastValidFocusZone != null ? lastValidFocusZone : ("search".equals(currentType) ? "search_results" : "categories");
        }
        int viewId = cur != null ? cur.getId() : View.NO_ID;
        return new FocusSnapshot(
                currentType,
                selectedCategory != null ? selectedCategory.id : null,
                categoriesAdapter != null ? categoriesAdapter.getSelectedPos() : 0,
                activeChannel != null ? activeChannel.id : null,
                channelsAdapter != null ? channelsAdapter.getSelectedPos() : 0,
                searchResultsAdapter != null ? searchResultsAdapter.getSelectedPos() : 0,
                zone,
                viewId
        );
    }

    void restoreFocusSnapshot(final FocusSnapshot snap) {
        if (snap == null || isFinishing() || isDestroyed()) {
            restoreFocusToZone(lastValidFocusZone);
            return;
        }
        if (categoriesAdapter != null && categoriesAdapter.getItemCount() > 0) {
            int catIdx = Math.max(0, Math.min(snap.categoryPos, categoriesAdapter.getItemCount() - 1));
            if (snap.categoryId != null) {
                for (int i = 0; i < categoriesAdapter.items.size(); i++) {
                    KeoDatabase.CategoryItem c = categoriesAdapter.items.get(i);
                    if (c != null && snap.categoryId.equals(c.id)) {
                        catIdx = i;
                        break;
                    }
                }
            }
            categoriesAdapter.setSelectedPos(catIdx);
        }
        if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
            int chIdx = Math.max(0, Math.min(snap.channelPos, channelsAdapter.getItemCount() - 1));
            if (snap.channelId != null) {
                int found = channelsAdapter.getPositionForId(snap.channelId);
                if (found != -1) chIdx = found;
            }
            channelsAdapter.setSelectedPos(chIdx);
        }
        if (searchResultsAdapter != null && searchResultsAdapter.getItemCount() > 0) {
            int srIdx = Math.max(0, Math.min(snap.searchResultPos, searchResultsAdapter.getItemCount() - 1));
            if (snap.channelId != null && "search".equals(snap.section)) {
                int found = searchResultsAdapter.getPositionForId(snap.channelId);
                if (found != -1) srIdx = found;
            }
            searchResultsAdapter.setSelectedPos(srIdx);
        }

        final Runnable applyFocus = () -> {
            if (isFinishing() || isDestroyed()) return;
            lastValidFocusZone = snap.focusZone;
            if ("search".equals(currentType)) {
                if ("search_results".equals(snap.focusZone) && searchResultsAdapter != null && searchResultsAdapter.getItemCount() > 0) {
                    focusRecyclerViewItem(recyclerSearchResults, searchResultsAdapter.getSelectedPos());
                } else if ("search_filters".equals(snap.focusZone)) {
                    focusSearchFilterOrInput();
                } else if ("sidebar".equals(snap.focusZone)) {
                    focusActiveSidebarButton();
                } else if (snap.focusedViewId != View.NO_ID && findViewById(snap.focusedViewId) != null) {
                    findViewById(snap.focusedViewId).requestFocus();
                } else if (etGlobalSearch != null) {
                    etGlobalSearch.requestFocus();
                }
                return;
            }

            if ("channels".equals(snap.focusZone) && channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                focusChannelsList();
            } else if ("categories".equals(snap.focusZone) && categoriesAdapter != null && categoriesAdapter.getItemCount() > 0) {
                focusCategoriesList();
            } else if ("live_search".equals(snap.focusZone) && etSearch != null && etSearch.getVisibility() == View.VISIBLE) {
                etSearch.requestFocus();
            } else if ("header".equals(snap.focusZone)) {
                if (snap.focusedViewId != View.NO_ID && findViewById(snap.focusedViewId) != null) {
                    findViewById(snap.focusedViewId).requestFocus();
                } else {
                    focusHeaderBar();
                }
            } else if ("sidebar".equals(snap.focusZone)) {
                lastIntentionalSidebarFocusMs = System.currentTimeMillis();
                if (snap.focusedViewId != View.NO_ID && findViewById(snap.focusedViewId) != null) {
                    findViewById(snap.focusedViewId).requestFocus();
                } else {
                    focusActiveSidebarButton();
                }
            } else if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                focusChannelsList();
            } else {
                focusCategoriesList();
            }
        };

        applyFocus.run();
        mainHandler.postDelayed(applyFocus, 45);
    }

    void focusRecyclerViewItem(RecyclerView rv, int position) {
        if (rv == null) return;
        RecyclerView.LayoutManager lm = rv.getLayoutManager();
        if (lm == null) return;
        int count = (rv.getAdapter() != null) ? rv.getAdapter().getItemCount() : 0;
        if (count == 0) return;

        final int targetPos = Math.max(0, Math.min(position, count - 1));

        // Fast-path: if the view is already attached, visible, and no layout pass is pending from notifyDataSetChanged(), focus immediately!
        View directView = lm.findViewByPosition(targetPos);
        if (directView != null && !rv.isLayoutRequested()) {
            directView.requestFocus();
            return;
        }
        if (directView != null) {
            directView.requestFocus();
        }

        // View is off-screen or RecyclerView is re-laying out after setItems(): scroll and request focus once laid out
        rv.scrollToPosition(targetPos);
        rv.post(() -> {
            View view = lm.findViewByPosition(targetPos);
            if (view != null) {
                view.requestFocus();
            } else {
                RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(targetPos);
                if (vh != null && vh.itemView != null) {
                    vh.itemView.requestFocus();
                } else {
                    rv.postDelayed(() -> {
                        View view2 = lm.findViewByPosition(targetPos);
                        if (view2 != null) {
                            view2.requestFocus();
                        } else {
                            RecyclerView.ViewHolder vh2 = rv.findViewHolderForAdapterPosition(targetPos);
                            if (vh2 != null && vh2.itemView != null) {
                                vh2.itemView.requestFocus();
                            }
                        }
                    }, 30);
                }
            }
        });
    }

    void focusActiveSidebarButton() {
        lastIntentionalSidebarFocusMs = System.currentTimeMillis();
        lastValidFocusZone = "sidebar";
        if ("replay".equals(currentType) && btnNavReplay != null) btnNavReplay.requestFocus();
        else if ("vod".equals(currentType) && btnNavVod != null) btnNavVod.requestFocus();
        else if ("series".equals(currentType) && btnNavSeries != null) btnNavSeries.requestFocus();
        else if ("favs".equals(currentType) && btnNavFavs != null) btnNavFavs.requestFocus();
        else if ("search".equals(currentType) && btnNavSearch != null) btnNavSearch.requestFocus();
        else if (btnNavLive != null) btnNavLive.requestFocus();
    }

    private boolean focusHeaderBar() {
        if (headerBar != null && headerBar.getVisibility() == View.VISIBLE) {
            View btnSync = findViewById(R.id.btn_header_sync);
            if (btnSync != null && btnSync.getVisibility() == View.VISIBLE) {
                btnSync.requestFocus();
                return true;
            }
            View btnUpdate = findViewById(R.id.btn_header_update);
            if (btnUpdate != null && btnUpdate.getVisibility() == View.VISIBLE) {
                btnUpdate.requestFocus();
                return true;
            }
            View btnLogin = findViewById(R.id.btn_header_login);
            if (btnLogin != null && btnLogin.getVisibility() == View.VISIBLE) {
                btnLogin.requestFocus();
                return true;
            }
        }
        return false;
    }

    private void focusSearchFilterOrInput() {
        if ("all".equals(globalSearchFilter) && btnSearchFilterAll != null && btnSearchFilterAll.getVisibility() == View.VISIBLE) {
            btnSearchFilterAll.requestFocus();
        } else if ("live".equals(globalSearchFilter) && btnSearchFilterLive != null && btnSearchFilterLive.getVisibility() == View.VISIBLE) {
            btnSearchFilterLive.requestFocus();
        } else if ("vod".equals(globalSearchFilter) && btnSearchFilterVod != null && btnSearchFilterVod.getVisibility() == View.VISIBLE) {
            btnSearchFilterVod.requestFocus();
        } else if ("series".equals(globalSearchFilter) && btnSearchFilterSeries != null && btnSearchFilterSeries.getVisibility() == View.VISIBLE) {
            btnSearchFilterSeries.requestFocus();
        } else if (btnSearchFilterAll != null && btnSearchFilterAll.getVisibility() == View.VISIBLE) {
            btnSearchFilterAll.requestFocus();
        } else if (etGlobalSearch != null && etGlobalSearch.getVisibility() == View.VISIBLE) {
            etGlobalSearch.requestFocus();
        }
    }

    void focusCategoriesList() {
        if (recyclerCategories == null || categoriesAdapter == null || categoriesAdapter.getItemCount() == 0) return;
        lastValidFocusZone = "categories";
        int target = Math.max(0, Math.min(categoriesAdapter.getSelectedPos(), categoriesAdapter.getItemCount() - 1));
        focusRecyclerViewItem(recyclerCategories, target);
    }

    void focusChannelsList() {
        if (recyclerChannels == null || channelsAdapter == null || channelsAdapter.getItemCount() == 0) return;
        lastValidFocusZone = "channels";
        int target = Math.max(0, Math.min(channelsAdapter.getSelectedPos(), channelsAdapter.getItemCount() - 1));
        focusRecyclerViewItem(recyclerChannels, target);
    }

    private void enterVodBouquetGrid(boolean requestFocus) {
        // Keep the 3-pane layout 100% stable (never hide sidebar/panelBouquets/headerBar or trigger notifyDataSetChanged!)
        isVodGridMode = false;
        if (layoutLiveHeader != null) layoutLiveHeader.setVisibility(View.GONE);
        if (layoutVodHero != null) layoutVodHero.setVisibility(View.VISIBLE);

        if (tvVodCategoryTitle != null && selectedCategory != null) {
            tvVodCategoryTitle.setText(selectedCategory.name.toUpperCase());
        }

        if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
            int pos = channelsAdapter.getSelectedPos();
            if (pos >= 0 && pos < channelsAdapter.getItemCount()) {
                updateVodHeroBanner(channelsAdapter.getItems().get(pos), pos, channelsAdapter.getItemCount());
            }
        }

        if (requestFocus) {
            if (pendingCategoryToLoad != null) {
                KeoDatabase.CategoryItem cat = pendingCategoryToLoad;
                pendingCategoryToLoad = null;
                mainHandler.removeCallbacks(categoryDebounceRunnable);
                wantFocusChannelsOnCategoryLoad = true;
                selectCategory(cat);
            } else if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                focusChannelsList();
            } else {
                wantFocusChannelsOnCategoryLoad = true;
            }
        }
    }

    private void exitVodBouquetGrid() {
        isVodGridMode = false;
        boolean isLandscapeSplit = findViewById(R.id.sidebar) != null;
        if (isLandscapeSplit) {
            if (sidebar != null) sidebar.setVisibility(View.VISIBLE);
            if (panelBouquets != null) panelBouquets.setVisibility(View.VISIBLE);
            if (headerBar != null) headerBar.setVisibility(View.VISIBLE);
        }
        boolean isVod = "vod".equals(currentType) || "series".equals(currentType);
        if (layoutVodHero != null) layoutVodHero.setVisibility(isVod ? View.VISIBLE : View.GONE);
        if ("live".equals(currentType) || "replay".equals(currentType)) {
            if (layoutLiveHeader != null) layoutLiveHeader.setVisibility(View.VISIBLE);
        }
        focusCategoriesList();
    }

    void updateVodHeroBanner(KeoDatabase.ChannelItem item, int position, int totalCount) {
        if (item == null) return;

        // Counter: e.g. "2 / 693"
        if (tvVodCounter != null) {
            tvVodCounter.setText((position + 1) + " / " + totalCount);
        }

        // Bouquet name
        if (tvVodCategoryTitle != null) {
            if (selectedCategory != null && selectedCategory.name != null) {
                tvVodCategoryTitle.setText(selectedCategory.name.toUpperCase());
            } else if (item.groupName != null) {
                tvVodCategoryTitle.setText(item.groupName.toUpperCase());
            }
        }

        // Title
        if (tvVodHeroTitle != null) {
            tvVodHeroTitle.setText(item.name != null ? item.name : "");
        }

        // Quality
        if (tvVodHeroQuality != null) {
            tvVodHeroQuality.setText(item.resolution != null && !item.resolution.isEmpty() ? item.resolution : "HD");
        }

        // Year
        if (tvVodHeroYear != null) {
            String year = "";
            if (item.releaseDate != null && !item.releaseDate.isEmpty()) {
                year = item.releaseDate;
            }
            tvVodHeroYear.setText(year);
            tvVodHeroYear.setVisibility(year.isEmpty() ? View.GONE : View.VISIBLE);
        }

        // Genre
        if (tvVodHeroGenre != null) {
            if (item.genre != null && !item.genre.isEmpty()) {
                tvVodHeroGenre.setText(" • " + item.genre);
                tvVodHeroGenre.setVisibility(View.VISIBLE);
            } else {
                tvVodHeroGenre.setVisibility(View.GONE);
            }
        }

        // Duration reset
        if (tvVodHeroDuration != null) {
            tvVodHeroDuration.setText("");
            tvVodHeroDuration.setVisibility(View.GONE);
        }

        // Rating
        if (tvVodHeroRating != null) {
            if (item.rating != null && !item.rating.isEmpty()) {
                tvVodHeroRating.setText(" • ⭐ " + item.rating);
                tvVodHeroRating.setVisibility(View.VISIBLE);
            } else {
                tvVodHeroRating.setVisibility(View.GONE);
            }
        }

        // Cast
        if (tvVodHeroCast != null) {
            if (item.cast != null && !item.cast.isEmpty()) {
                tvVodHeroCast.setText("Cast: " + item.cast);
                tvVodHeroCast.setVisibility(View.VISIBLE);
            } else {
                tvVodHeroCast.setVisibility(View.GONE);
            }
        }

        // Director
        if (tvVodHeroDirector != null) {
            if (item.director != null && !item.director.isEmpty()) {
                tvVodHeroDirector.setText("Director: " + item.director);
                tvVodHeroDirector.setVisibility(View.VISIBLE);
            } else {
                tvVodHeroDirector.setVisibility(View.GONE);
            }
        }

        // Plot
        if (tvVodHeroPlot != null) {
            if (item.plot != null && !item.plot.isEmpty()) {
                tvVodHeroPlot.setText(item.plot);
                tvVodHeroPlot.setVisibility(View.VISIBLE);
            } else {
                tvVodHeroPlot.setText("");
                tvVodHeroPlot.setVisibility(View.GONE);
            }
        }

        // Backdrop Image
        if (ivVodHeroBackdrop != null) {
            if (item.logo != null && !item.logo.isEmpty()) {
                ivVodHeroBackdrop.setVisibility(View.VISIBLE);
                ImageLoader.load(this, item.logo, ivVodHeroBackdrop);
            } else {
                ivVodHeroBackdrop.setVisibility(View.GONE);
            }
        }

        // Async enrichment for duration and missing plot
        if (pendingVodHeroRunnable != null) {
            vodHeroHandler.removeCallbacks(pendingVodHeroRunnable);
        }

        final KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(item);
        if (pl != null && "xtream".equalsIgnoreCase(pl.type) && pl.serverUrl != null && !pl.serverUrl.isEmpty() && "vod".equals(item.streamType)) {
            JsonObject cachedInfo = vodDetailsCache.get(item.id);
            if (cachedInfo != null) {
                applyVodHeroExtraInfo(item, cachedInfo);
            } else {
                final String vodLookupId = (item.streamId != null && !item.streamId.isEmpty()) ? item.streamId : item.id;
                pendingVodHeroRunnable = () -> {
                    xtreamClient.fetchVodInfo(pl.serverUrl, pl.username, pl.password, vodLookupId, new XtreamClient.VodInfoCallback() {
                        @Override
                        public void onSuccess(JsonObject info, JsonObject movieData) {
                            if (isFinishing() || isDestroyed()) return;
                            vodDetailsCache.put(item.id, info);
                            runOnUiThread(() -> applyVodHeroExtraInfo(item, info));
                        }

                        @Override
                        public void onError(String error) {
                            // Silent fallback
                        }
                    });
                };
                vodHeroHandler.postDelayed(pendingVodHeroRunnable, 250);
            }
        }
    }

    private void applyVodHeroExtraInfo(KeoDatabase.ChannelItem item, JsonObject info) {
        if (info == null) return;
        try {
            if (info.has("duration_secs") && !info.get("duration_secs").isJsonNull()) {
                try {
                    int secs = Integer.parseInt(info.get("duration_secs").getAsString());
                    int hours = secs / 3600;
                    int mins = (secs % 3600) / 60;
                    if (tvVodHeroDuration != null) {
                        tvVodHeroDuration.setText(" • " + (hours > 0 ? hours + "h " : "") + mins + "m");
                        tvVodHeroDuration.setVisibility(View.VISIBLE);
                    }
                } catch (Exception ignored) { LogSafe.w(TAG, "Non-fatal error caught", ignored); }
            }
            if (info.has("plot") && !info.get("plot").isJsonNull() && tvVodHeroPlot != null) {
                String p = info.get("plot").getAsString().trim();
                if (!p.isEmpty()) {
                    tvVodHeroPlot.setText(p);
                    tvVodHeroPlot.setVisibility(View.VISIBLE);
                    item.plot = p;
                }
            }
            if (info.has("cast") && !info.get("cast").isJsonNull() && tvVodHeroCast != null) {
                String c = info.get("cast").getAsString().trim();
                if (!c.isEmpty()) {
                    tvVodHeroCast.setText("Cast: " + c);
                    tvVodHeroCast.setVisibility(View.VISIBLE);
                    item.cast = c;
                }
            }
            if (info.has("director") && !info.get("director").isJsonNull() && tvVodHeroDirector != null) {
                String d = info.get("director").getAsString().trim();
                if (!d.isEmpty()) {
                    tvVodHeroDirector.setText("Director: " + d);
                    tvVodHeroDirector.setVisibility(View.VISIBLE);
                    item.director = d;
                }
            }
        } catch (Throwable ignored) { LogSafe.w(TAG, "Non-fatal error caught", ignored); }
    }

    KeoDatabase.CategoryItem pendingCategoryToLoad = null;
    final Runnable categoryDebounceRunnable = new Runnable() {
        @Override
        public void run() {
            if (pendingCategoryToLoad != null) {
                selectCategory(pendingCategoryToLoad);
            }
        }
    };

    void selectCategoryDebounced(KeoDatabase.CategoryItem cat) {
        pendingCategoryToLoad = cat;
        mainHandler.removeCallbacks(categoryDebounceRunnable);
        mainHandler.postDelayed(categoryDebounceRunnable, 140);
    }

    void loadLocalData() {
        final int mySecGen = sectionLoadGeneration.get();
        final String loadType = currentType;
        bgExecutor.execute(() -> {
            if (mySecGen != sectionLoadGeneration.get()) return;
            final List<KeoDatabase.CategoryItem> cats;
            SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
            boolean showFavs = prefs.getBoolean("pref_show_favorites_category", true);
            boolean showForYou = prefs.getBoolean("pref_show_for_you", true);

            final String plFilter = selectedPlaylistFilterId;
            if ("replay".equals(loadType)) {
                cats = db.getReplayCategories(plFilter);
            } else if ("favs".equals(loadType)) {
                cats = new ArrayList<>();
                int favAll = db.getFavoriteCount(null, plFilter);
                cats.add(new KeoDatabase.CategoryItem("grp_favs", "⭐ Tous les favoris", "favs", favAll, 0));
                int favLive = db.getFavoriteCount("live", plFilter);
                if (favLive > 0) cats.add(new KeoDatabase.CategoryItem("grp_favs_live", "📺 Chaînes TV", "favs", favLive, 1));
                int favVod = db.getFavoriteCount("vod", plFilter);
                if (favVod > 0) cats.add(new KeoDatabase.CategoryItem("grp_favs_vod", "🎬 Films", "favs", favVod, 2));
                int favSeries = db.getFavoriteCount("series", plFilter);
                if (favSeries > 0) cats.add(new KeoDatabase.CategoryItem("grp_favs_series", "🍿 Séries", "favs", favSeries, 3));
            } else {
                cats = new ArrayList<>(db.getCategories(loadType, showFavs, plFilter));
                if (showForYou && "vod".equals(loadType)) {
                    int forYouCount = db.getForYouVodCount(plFilter);
                    if (forYouCount > 0) {
                        cats.add(0, new KeoDatabase.CategoryItem("cat_vod_for_you", "✨ Pour vous", "vod", forYouCount, -1));
                    }
                } else if (showForYou && "series".equals(loadType)) {
                    int forYouCount = db.getForYouSeriesCount(plFilter);
                    if (forYouCount > 0) {
                        cats.add(0, new KeoDatabase.CategoryItem("cat_series_for_you", "✨ Pour vous", "series", forYouCount, -1));
                    }
                }
            }

            runOnUiThread(() -> {
                if (mySecGen != sectionLoadGeneration.get() || isFinishing() || isDestroyed()) return;
                if (restoredCategoryId == null && selectedCategory != null && selectedCategory.id != null) {
                    restoredCategoryId = selectedCategory.id;
                }
                if (restoredChannelId == null && activeChannel != null && activeChannel.id != null) {
                    restoredChannelId = activeChannel.id;
                }
                if ("channels".equals(pendingPostLoadFocusZone) || (recyclerChannels != null && recyclerChannels.hasFocus())) {
                    wantFocusChannelsOnCategoryLoad = true;
                }
                View curFocus = getCurrentFocus();
                boolean sidebarHasFocus = (sidebar != null && sidebar.hasFocus()) && !"channels".equals(pendingPostLoadFocusZone) && !"categories".equals(pendingPostLoadFocusZone);
                boolean hadCatFocus = !wantFocusChannelsOnCategoryLoad && !sidebarHasFocus && ((recyclerCategories != null && recyclerCategories.hasFocus())
                        || "categories".equals(pendingPostLoadFocusZone)
                        || curFocus == null
                        || (panelSearch != null && panelSearch.getVisibility() != View.VISIBLE && panelSearch.hasFocus()));
                categoriesAdapter.setItems(cats);
                if (!cats.isEmpty()) {
                    KeoDatabase.CategoryItem targetCat = cats.get(0);
                    if (restoredCategoryId != null) {
                        for (int i = 0; i < cats.size(); i++) {
                            KeoDatabase.CategoryItem c = cats.get(i);
                            if (c.id != null && c.id.equals(restoredCategoryId)) {
                                targetCat = c;
                                categoriesAdapter.setSelectedPos(i);
                                break;
                            }
                        }
                        restoredCategoryId = null;
                    }
                    if (hadCatFocus) {
                        focusCategoriesList();
                    }
                    selectCategory(targetCat);
                } else {
                    pendingPostLoadFocusZone = null;
                    channelsAdapter.setItems(new ArrayList<>());
                    if (tvChannelsHeader != null) {
                        tvChannelsHeader.setText(getString(R.string.main_empty_section));
                    }
                    if (hadCatFocus) {
                        focusActiveSidebarButton();
                    }
                }
            });
        });
    }

    void selectCategory(KeoDatabase.CategoryItem cat) {
        if (cat == null) return;
        selectedCategory = cat;
        final int myCatGen = categoryLoadGeneration.incrementAndGet();
        final String loadType = currentType;
        bgExecutor.execute(() -> {
            if (myCatGen != categoryLoadGeneration.get()) return;
            List<KeoDatabase.ChannelItem> channelsList = new ArrayList<>();
            final String plFilter = selectedPlaylistFilterId;
            try {
                if ("replay".equals(loadType)) {
                    channelsList = db.getReplayChannelsByGroup(cat.id);
                } else if ("cat_vod_for_you".equals(cat.id)) {
                    channelsList = db.getForYouVod(MainActivity.this, 60, plFilter);
                } else if ("cat_series_for_you".equals(cat.id)) {
                    channelsList = db.getForYouSeries(MainActivity.this, 60, plFilter);
                } else if ("grp_favs".equals(cat.id)) {
                    channelsList = db.getFavoriteChannels(null, plFilter);
                } else if ("grp_favs_live".equals(cat.id)) {
                    channelsList = db.getFavoriteChannels("live", plFilter);
                } else if ("grp_favs_vod".equals(cat.id)) {
                    channelsList = db.getFavoriteChannels("vod", plFilter);
                } else if ("grp_favs_series".equals(cat.id)) {
                    channelsList = db.getFavoriteChannels("series", plFilter);
                } else {
                    channelsList = db.getChannelsByGroup(cat.id);
                }
            } catch (Throwable t) {
                LogSafe.e(TAG, "Error querying channels for category: " + cat.id, t);
            }

            final List<KeoDatabase.ChannelItem> channels = (channelsList != null) ? channelsList : new ArrayList<>();
            runOnUiThread(() -> {
                if (myCatGen != categoryLoadGeneration.get() || isFinishing() || isDestroyed()) return;
                boolean hadChannelFocus = (recyclerChannels != null && recyclerChannels.hasFocus())
                        || wantFocusChannelsOnCategoryLoad
                        || "channels".equals(pendingPostLoadFocusZone);
                wantFocusChannelsOnCategoryLoad = false;
                String postZone = pendingPostLoadFocusZone;
                pendingPostLoadFocusZone = null;
                channelsAdapter.setItems(channels);
                lastBottomReachedTime = 0;
                lastTopReachedTime = 0;
                if (tvChannelsHeader != null) {
                    tvChannelsHeader.setText(cat.name.toUpperCase() + " (" + channels.size() + ")");
                }
                if (tvVodCategoryTitle != null) {
                    tvVodCategoryTitle.setText(cat.name.toUpperCase());
                }
                if (!channels.isEmpty()) {
                    KeoDatabase.ChannelItem targetCh = channels.get(0);
                    if (restoredChannelId != null) {
                        for (int i = 0; i < channels.size(); i++) {
                            KeoDatabase.ChannelItem ch = channels.get(i);
                            if (ch != null && ch.id != null && ch.id.equals(restoredChannelId)) {
                                targetCh = ch;
                                channelsAdapter.setSelectedPos(i);
                                break;
                            }
                        }
                        restoredChannelId = null;
                    }
                    selectChannel(targetCh);
                    if ("vod".equals(currentType) || "series".equals(currentType)) {
                        updateVodHeroBanner(targetCh, channelsAdapter.getSelectedPos(), channels.size());
                    } else {
                        // Prefetch EPG for the selected channel only to keep UI 100% fluid
                        if (!epgProgramsCache.containsKey(targetCh.id)) {
                            fetchEpgForChannel(targetCh);
                        }
                    }
                    if (hadChannelFocus) {
                        focusChannelsList();
                    } else if ("categories".equals(postZone) || getCurrentFocus() == null) {
                        focusCategoriesList();
                    }
                } else {
                    activeChannel = null;
                    if (tvVodCounter != null) tvVodCounter.setText("0 / 0");
                    if (hadChannelFocus || "categories".equals(postZone) || getCurrentFocus() == null) {
                        focusCategoriesList();
                    }
                }
            });
        });
    }

    void selectChannel(KeoDatabase.ChannelItem ch) {
        activeChannel = ch;
        if (ch == null) return;

        // Clear stale replay program title when switching channels
        PlayerActivity.pendingCurrentProgramTitle = null;
        PlayerActivity.pendingCurrentProgramDesc = null;
        PlayerActivity.pendingCurrentProgramTime = null;
        PlayerActivity.pendingNextProgramTitle = null;

        if (tvDetailName != null) tvDetailName.setText(ch.name);
        if (tvDetailGroup != null) {
            tvDetailGroup.setText(selectedCategory != null ? selectedCategory.name : getString(R.string.direct_label));
        }
        if (tvDetailResolution != null) {
            tvDetailResolution.setText(ch.resolution != null ? ch.resolution : "HD");
        }
        updateFavButtonLabel(ch.isFav);

        if (btnReplay != null) {
            btnReplay.setVisibility(ch.tvArchive == 1 ? View.VISIBLE : View.GONE);
        }

        if ("live".equals(ch.streamType) || "replay".equals(ch.streamType) || "live".equals(currentType) || "replay".equals(currentType)) {
            XtreamClient.EpgProgram curProg = epgCurrentProgramCache.get(ch.id);
            updateLiveHeroBanner(ch, curProg, false, true, false);
        }

        // Asynchronously fetch short EPG for live channel with 300ms debounce
        if ("live".equals(ch.streamType) || "replay".equals(ch.streamType) || "live".equals(currentType) || "replay".equals(currentType)) {
            if (epgDebounceRunnable != null) {
                mainHandler.removeCallbacks(epgDebounceRunnable);
            }
            epgDebounceRunnable = () -> fetchEpgForChannel(ch);
            mainHandler.postDelayed(epgDebounceRunnable, 300);
        }
    }

    void fetchEpgForChannel(final KeoDatabase.ChannelItem ch) {
        if (ch == null) return;
        if (pendingEpgRequests.contains(ch.id)) return;

        KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(ch);
        if (pl == null) return;

        boolean isM3u = "m3u".equalsIgnoreCase(pl.type);
        if (isM3u) {
            if (pl.epgUrl == null || pl.epgUrl.trim().isEmpty() || ch.epgChannelId == null || ch.epgChannelId.trim().isEmpty()) {
                return;
            }
        } else {
            if (pl.serverUrl == null || pl.serverUrl.isEmpty() || ch.streamId == null || ch.streamId.isEmpty()) {
                return;
            }
        }

        pendingEpgRequests.add(ch.id);
        XtreamClient.EpgCallback epgCb = new XtreamClient.EpgCallback() {
            @Override
            public void onSuccess(List<XtreamClient.EpgProgram> programs, XtreamClient.EpgProgram current, XtreamClient.EpgProgram next) {
                pendingEpgRequests.remove(ch.id);
                if (isFinishing() || isDestroyed()) return;
                if (programs != null && !programs.isEmpty()) {
                    epgProgramsCache.put(ch.id, programs);
                }
                if (current != null && current.title != null && !current.title.isEmpty()) {
                    epgCurrentTitleCache.put(ch.id, current.title);
                    epgCurrentProgramCache.put(ch.id, current);
                }
                if (next != null && next.title != null && !next.title.isEmpty()) {
                    epgNextTitleCache.put(ch.id, next.title);
                }
                if (programs != null && !programs.isEmpty()) {
                    long now = System.currentTimeMillis();
                    for (XtreamClient.EpgProgram p : programs) {
                        if (p.stopMs <= now && p.title != null && !p.title.isEmpty()) {
                            epgPastTitleCache.put(ch.id, p.title);
                        }
                    }
                }

                // Update UI directly without re-binding or resetting focus (eliminates flickering)
                if (activeChannel != null && ch.id.equals(activeChannel.id)) {
                    if (tvDetailEpg != null && current != null) {
                        tvDetailEpg.setText("🔴 " + current.title + (next != null ? "  |  ⏭️ " + next.title : ""));
                    }
                    updateLiveHeroBanner(ch, current, false, true, false);
                }

                if (recyclerChannels != null && channelsAdapter != null) {
                    int pos = channelsAdapter.getPositionForId(ch.id);
                    if (pos != -1) {
                        RecyclerView.ViewHolder vh = recyclerChannels.findViewHolderForAdapterPosition(pos);
                        if (vh instanceof ChannelsAdapter.ViewHolder) {
                            ChannelsAdapter.ViewHolder cvh = (ChannelsAdapter.ViewHolder) vh;
                            if (!cvh.isVod) {
                                boolean wasWaitingPast = cvh.pendingActivatePast;
                                boolean wasWaitingFuture = cvh.pendingActivateFuture;
                                cvh.bindTimeline(ch, programs, current != null ? current.title : ch.name);
                                if (wasWaitingPast) {
                                    cvh.pendingActivatePast = false;
                                    cvh.activateTimelinePast();
                                } else if (wasWaitingFuture) {
                                    cvh.pendingActivateFuture = false;
                                    cvh.activateTimelineFuture();
                                }
                            }
                        }
                    }
                }
            }

            @Override
            public void onError(String error) {
                pendingEpgRequests.remove(ch.id);
                // Silently ignore background EPG failures
            }
        };
        if (isM3u) {
            M3uClient.fetchXmltvTimeline(pl.epgUrl, ch.epgChannelId, epgCb);
        } else {
            XtreamClient.fetchFullChannelTimeline(pl.serverUrl, pl.username, pl.password, ch.streamId, ch.tvArchive == 1, epgCb);
        }
    }

    void updateLiveHeroBanner(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, boolean isPast, boolean isCurrent, boolean isFuture) {
        if (ch == null) return;

        if (tvChannelsHeader != null) {
            String chNum = "";
            if (channelsAdapter != null) {
                int pos = channelsAdapter.getPositionForId(ch.id);
                if (pos != -1) chNum = (pos + 1) + " • ";
            }
            tvChannelsHeader.setText(chNum + ch.name);
        }

        if (ivLiveHeroLogo != null) {
            if (ch.logo != null && !ch.logo.trim().isEmpty()) {
                ivLiveHeroLogo.setVisibility(View.VISIBLE);
                ImageLoader.load(this, ch.logo, ivLiveHeroLogo);
            } else {
                ivLiveHeroLogo.setVisibility(View.GONE);
            }
        }

        if (tvLiveHeroRes != null) {
            String res = ch.resolution != null && !ch.resolution.isEmpty() ? ch.resolution : "HD";
            tvLiveHeroRes.setText(res);
            tvLiveHeroRes.setVisibility(View.VISIBLE);
        }

        if (tvLiveHeroBadge != null) {
            if (isCurrent) {
                tvLiveHeroBadge.setText(getString(R.string.hero_live_badge));
                tvLiveHeroBadge.setTextColor(0xFF34D399);
                tvLiveHeroBadge.setBackgroundColor(0xFF132E27);
                tvLiveHeroBadge.setVisibility(View.VISIBLE);
            } else if (isPast) {
                if (ch.tvArchive == 1 || "replay".equals(currentType)) {
                    tvLiveHeroBadge.setText(getString(R.string.main_badge_replay_avail));
                    tvLiveHeroBadge.setTextColor(0xFF38BDF8);
                    tvLiveHeroBadge.setBackgroundColor(0xFF0F243A);
                } else {
                    tvLiveHeroBadge.setText(getString(R.string.main_badge_aired));
                    tvLiveHeroBadge.setTextColor(0xFF94A3B8);
                    tvLiveHeroBadge.setBackgroundColor(0xFF1E293B);
                }
                tvLiveHeroBadge.setVisibility(View.VISIBLE);
            } else if (isFuture) {
                tvLiveHeroBadge.setText(getString(R.string.main_badge_upcoming));
                tvLiveHeroBadge.setTextColor(0xFF94A3B8);
                tvLiveHeroBadge.setBackgroundColor(0xFF1E293B);
                tvLiveHeroBadge.setVisibility(View.VISIBLE);
            } else {
                tvLiveHeroBadge.setVisibility(View.GONE);
            }
        }

        if (tvLiveHeroTitle != null) {
            String title = (prog != null && prog.title != null && !prog.title.isEmpty()) ? prog.title : ch.name;
            tvLiveHeroTitle.setText(title);
        }

        if (tvLiveHeroTime != null) {
            if (prog != null && prog.getFormattedTime() != null) {
                StringBuilder sb = new StringBuilder(prog.getFormattedTime());
                if (prog.durationMinutes > 0) {
                    sb.append(" • ").append(prog.durationMinutes).append(" min");
                }
                tvLiveHeroTime.setText(sb.toString());
            } else {
                tvLiveHeroTime.setText("");
            }
        }

        if (pbLiveHeroProgress != null) {
            if (isCurrent && prog != null && prog.stopMs > prog.startMs) {
                long now = System.currentTimeMillis();
                long total = prog.stopMs - prog.startMs;
                int pct = (int) Math.max(0, Math.min(100, (now - prog.startMs) * 100 / total));
                pbLiveHeroProgress.setProgress(pct);
                pbLiveHeroProgress.setVisibility(View.VISIBLE);
            } else {
                pbLiveHeroProgress.setVisibility(View.GONE);
            }
        }

        if (tvLiveHeroDesc != null) {
            if (prog != null && prog.desc != null && !prog.desc.trim().isEmpty()) {
                tvLiveHeroDesc.setText(prog.desc);
            } else {
                tvLiveHeroDesc.setText(getString(R.string.hero_epg_guide_desc));
            }
        }
    }


    boolean handleCarouselDown(int currentPos, int totalCount, boolean isVod) {
        return handleCarouselDown(recyclerChannels, currentPos, totalCount, isVod);
    }

    boolean handleCarouselDown(RecyclerView rv, int currentPos, int totalCount, boolean isVod) {
        if (totalCount <= 0) return true;
        lastTopReachedTime = 0;

        RecyclerView targetRv = rv != null ? rv : recyclerChannels;
        int span = 1;
        if (isVod) {
            RecyclerView.LayoutManager lm = targetRv != null ? targetRv.getLayoutManager() : null;
            if (lm instanceof GridLayoutManager) {
                span = ((GridLayoutManager) lm).getSpanCount();
            } else {
                span = (findViewById(R.id.sidebar) != null ? 5 : 3);
            }
        }
        int lastRowStart = isVod ? ((totalCount - 1) - ((totalCount - 1) % span)) : (totalCount - 1);

        if (currentPos < lastRowStart) {
            int nextPos = Math.min(currentPos + span, totalCount - 1);
            lastBottomReachedTime = 0;
            focusRecyclerViewItem(targetRv, nextPos);
            return true; // Strictly consume! Focus must NEVER leak out of channels!
        }

        // In search mode or if targetRv is recyclerSearchResults: stay on last item, do not loop
        if (targetRv == recyclerSearchResults || "search".equals(currentType)) {
            return true;
        }

        // At bottom boundary: pause before wrapping around to top
        long now = System.currentTimeMillis();
        if (lastBottomReachedTime == 0 || (now - lastBottomReachedTime > 2500)) {
            lastBottomReachedTime = now;
            return true; // Pause at bottom boundary
        }
        if (now - lastBottomReachedTime >= CAROUSEL_PAUSE_MS) {
            lastBottomReachedTime = 0;
            int targetPos = isVod ? Math.min(currentPos % span, totalCount - 1) : 0;
            focusRecyclerViewItem(targetRv, targetPos);
        }
        return true;
    }

    boolean handleCarouselUp(int currentPos, int totalCount, boolean isVod) {
        return handleCarouselUp(recyclerChannels, currentPos, totalCount, isVod);
    }

    boolean handleCarouselUp(RecyclerView rv, int currentPos, int totalCount, boolean isVod) {
        if (totalCount <= 0) return true;
        lastBottomReachedTime = 0;

        RecyclerView targetRv = rv != null ? rv : recyclerChannels;
        int span = 1;
        if (isVod) {
            RecyclerView.LayoutManager lm = targetRv != null ? targetRv.getLayoutManager() : null;
            if (lm instanceof GridLayoutManager) {
                span = ((GridLayoutManager) lm).getSpanCount();
            } else {
                span = (findViewById(R.id.sidebar) != null ? 5 : 3);
            }
        }

        if (currentPos >= span) {
            int prevPos = Math.max(0, currentPos - span);
            lastTopReachedTime = 0;
            focusRecyclerViewItem(targetRv, prevPos);
            return true; // Strictly consume! Focus must NEVER leak out of channels!
        }

        // If in search mode, pressing UP from top row should focus the active search filter or search input!
        if (targetRv == recyclerSearchResults || "search".equals(currentType)) {
            focusSearchFilterOrInput();
            return true;
        }

        // At top boundary: pause before wrapping around to bottom (or reaching live search bar)
        long now = System.currentTimeMillis();
        if (lastTopReachedTime == 0 || (now - lastTopReachedTime > 2500)) {
            lastTopReachedTime = now;
            return true; // Pause at top boundary
        }
        if (now - lastTopReachedTime >= CAROUSEL_PAUSE_MS) {
            lastTopReachedTime = 0;
            if (!isVod && layoutLiveHeader != null && layoutLiveHeader.getVisibility() == View.VISIBLE && etSearch != null && etSearch.getVisibility() == View.VISIBLE) {
                etSearch.requestFocus();
                return true;
            }
            int lastRowStart = isVod ? ((totalCount - 1) - ((totalCount - 1) % span)) : (totalCount - 1);
            int targetPos = isVod ? Math.min(lastRowStart + (currentPos % span), totalCount - 1) : (totalCount - 1);
            focusRecyclerViewItem(targetRv, targetPos);
        }
        return true;
    }

    XtreamClient.EpgProgram getCurrentProgram(KeoDatabase.ChannelItem item) {
        if (item == null) return null;
        XtreamClient.EpgProgram cur = epgCurrentProgramCache.get(item.id);
        if (cur != null) return cur;
        List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(item.id);
        if (progs != null && !progs.isEmpty()) {
            long now = System.currentTimeMillis();
            int closestIdx = -1;
            long closestDiff = Long.MAX_VALUE;
            for (int i = 0; i < progs.size(); i++) {
                XtreamClient.EpgProgram p = progs.get(i);
                if (now >= p.startMs && now <= p.stopMs) {
                    epgCurrentProgramCache.put(item.id, p);
                    return p;
                }
                long diff = Math.abs(now - p.startMs);
                if (diff < closestDiff) {
                    closestDiff = diff;
                    closestIdx = i;
                }
            }
            if (closestIdx != -1) return progs.get(closestIdx);
        }
        return null;
    }

    XtreamClient.EpgProgram getPastProgram(KeoDatabase.ChannelItem item) {
        if (item == null) return null;
        List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(item.id);
        if (progs != null && !progs.isEmpty()) {
            long now = System.currentTimeMillis();
            XtreamClient.EpgProgram bestPast = null;
            for (XtreamClient.EpgProgram p : progs) {
                if (p.stopMs <= now) {
                    if (bestPast == null || p.stopMs > bestPast.stopMs) {
                        bestPast = p;
                    }
                }
            }
            return bestPast;
        }
        return null;
    }

    XtreamClient.EpgProgram getNextProgram(KeoDatabase.ChannelItem item) {
        if (item == null) return null;
        List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(item.id);
        if (progs != null && !progs.isEmpty()) {
            long now = System.currentTimeMillis();
            XtreamClient.EpgProgram bestNext = null;
            for (XtreamClient.EpgProgram p : progs) {
                if (p.startMs >= now) {
                    if (bestNext == null || p.startMs < bestNext.startMs) {
                        bestNext = p;
                    }
                }
            }
            return bestNext;
        }
        return null;
    }

    boolean handleCategoryCarouselDown(int currentPos, int totalCount) {
        if (totalCount <= 0) return true;
        lastCategoryTopTime = 0;

        if (currentPos < totalCount - 1) {
            lastCategoryBottomTime = 0;
            focusRecyclerViewItem(recyclerCategories, currentPos + 1);
            return true; // Strictly consume! Focus stays firmly in bouquets!
        }

        // At bottom boundary: pause before wrapping around to top
        long now = System.currentTimeMillis();
        if (lastCategoryBottomTime == 0 || (now - lastCategoryBottomTime > 2500)) {
            lastCategoryBottomTime = now;
            return true; // Pause at bottom boundary
        }
        if (now - lastCategoryBottomTime >= CAROUSEL_PAUSE_MS) {
            lastCategoryBottomTime = 0;
            focusRecyclerViewItem(recyclerCategories, 0);
        }
        return true;
    }

    boolean handleCategoryCarouselUp(int currentPos, int totalCount) {
        if (totalCount <= 0) return true;
        lastCategoryBottomTime = 0;

        if (currentPos > 0) {
            lastCategoryTopTime = 0;
            focusRecyclerViewItem(recyclerCategories, currentPos - 1);
            return true; // Strictly consume! Focus stays firmly in bouquets!
        }

        // At top boundary: pause before wrapping around to bottom (bidirectional bouquet carousel)
        long now = System.currentTimeMillis();
        if (lastCategoryTopTime == 0 || (now - lastCategoryTopTime > 2500)) {
            lastCategoryTopTime = now;
            return true; // Pause at top boundary
        }
        if (now - lastCategoryTopTime >= CAROUSEL_PAUSE_MS) {
            lastCategoryTopTime = 0;
            focusRecyclerViewItem(recyclerCategories, totalCount - 1);
        }
        return true;
    }

    void launchPlayerFullscreen() {
        if (activeChannel == null) {
            Toast.makeText(this, getString(R.string.main_select_program_first), Toast.LENGTH_SHORT).show();
            return;
        }

        if ("vod".equals(activeChannel.streamType)) {
            showMovieDetailDialog(activeChannel);
            return;
        }

        if ("series".equals(activeChannel.streamType)) {
            showSeriesDetailDialog(activeChannel);
            return;
        }

        if ("replay".equals(currentType)) {
            showCatchupDialog(activeChannel);
            return;
        }

        launchPlayerFullscreenLive();
    }

    void launchPlayerFullscreenLive() {
        if (activeChannel == null) {
            Toast.makeText(this, getString(R.string.main_select_program_first), Toast.LENGTH_SHORT).show();
            return;
        }
        if (activeChannel.streamUrl == null || activeChannel.streamUrl.isEmpty()) {
            Toast.makeText(this, getString(R.string.main_stream_unavailable), Toast.LENGTH_SHORT).show();
            return;
        }

        List<KeoDatabase.ChannelItem> currentList = "search".equals(currentType) && searchResultsAdapter != null ? searchResultsAdapter.getItems() : channelsAdapter.getItems();
        List<String> urls = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        int startIndex = 0;

        for (int i = 0; i < currentList.size(); i++) {
            KeoDatabase.ChannelItem c = currentList.get(i);
            if (c == null || c.isSeparator) continue;
            if (c.streamUrl == null || c.streamUrl.trim().isEmpty()) continue;
            if ("live".equals(activeChannel.streamType) && !"live".equals(c.streamType)) continue;
            if (c.id != null && c.id.equals(activeChannel.id)) {
                startIndex = urls.size();
            }
            urls.add(c.streamUrl);
            titles.add(c.name != null ? c.name : "");
        }
        if (urls.isEmpty()) {
            urls.add(activeChannel.streamUrl);
            titles.add(activeChannel.name != null ? activeChannel.name : "");
            startIndex = 0;
        }

        PlayerActivity.pendingUrls = urls;
        PlayerActivity.pendingTitles = titles;
        PlayerActivity.pendingIndex = startIndex;
        PlayerActivity.pendingIsLive = !"vod".equals(activeChannel.streamType);
        PlayerActivity.pendingSingleStreamMode = false;
        PlayerActivity.pendingPlaylistId = null;
        PlayerActivity.pendingSeriesId = null;
        PlayerActivity.pendingCurrentProgramTitle = null;
        PlayerActivity.pendingCurrentProgramDesc = null;
        PlayerActivity.pendingCurrentProgramTime = null;
        PlayerActivity.pendingNextProgramTitle = null;

        prePlayerSnapshot = captureCurrentFocusSnapshot();
        Intent intent = new Intent(this, PlayerActivity.class);
        startActivity(intent);
    }


    void showMovieDetailDialog(final KeoDatabase.ChannelItem movieItem) {
        vodDetailDialogs.showMovieDetailDialog(movieItem);
    }

    void showSeriesDetailDialog(final KeoDatabase.ChannelItem seriesItem) {
        vodDetailDialogs.showSeriesDetailDialog(seriesItem);
    }

    void showProgramDetailDialog(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog) {
        epgReplayDialogs.showProgramDetailDialog(ch, prog);
    }

    void showCatchupDialog(final KeoDatabase.ChannelItem ch) {
        epgReplayDialogs.showCatchupDialog(ch);
    }

    void playCatchupStream(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, KeoDatabase.PlaylistItem pl) {
        epgReplayDialogs.playCatchupStream(ch, prog, pl);
    }

    void showFutureEpgDialog(final KeoDatabase.ChannelItem ch) {
        epgReplayDialogs.showFutureEpgDialog(ch);
    }

    void showCloudSyncDialog() {
        cloudSyncController.showCloudSyncDialog();
    }

    void showCloudSyncDialog(final int returnToSettingsIndex) {
        cloudSyncController.showCloudSyncDialog(returnToSettingsIndex);
    }

    void pullAccountsFromCloud(final String ident, final String password) {
        cloudSyncController.pullAccountsFromCloud(ident, password);
    }

    void pushAccountsToCloud(final boolean showToast) {
        cloudSyncController.pushAccountsToCloud(showToast);
    }

    void syncCloudSilently() {
        cloudSyncController.syncCloudSilently();
    }

    void syncCloudSilently(final boolean force) {
        cloudSyncController.syncCloudSilently(force);
    }

    void showSettingsDialog() {
        settingsDialogs.showSettingsDialog();
    }

    void showSettingsDialog(final int initialFocusIndex) {
        settingsDialogs.showSettingsDialog(initialFocusIndex);
    }

    void showChannelOptionsDialog(final KeoDatabase.ChannelItem item) {
        settingsDialogs.showChannelOptionsDialog(item);
    }

    void showLoginDialog() {
        playlistDialogs.showLoginDialog();
    }

    void showPlaylistsManagerDialog() {
        playlistDialogs.showPlaylistsManagerDialog();
    }

    void showPlaylistsManagerDialog(final int returnToSettingsIndex) {
        playlistDialogs.showPlaylistsManagerDialog(returnToSettingsIndex);
    }

    private static boolean autoSyncChecked = false;

    // Relance la synchronisation au lancement si la dernière date de plus de 24 h (une seule fois par lancement)
    private void maybeAutoSync(KeoDatabase.PlaylistItem pl) {
        if (autoSyncChecked || pl == null) return;
        autoSyncChecked = true;
        try {
            if (pl.lastSyncAt == null || pl.lastSyncAt.isEmpty()) return;
            java.util.Date last = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE).parse(pl.lastSyncAt);
            if (last == null) return;
            long ageMs = System.currentTimeMillis() - last.getTime();
            if (ageMs > 24L * 60L * 60L * 1000L) {
                mainHandler.postDelayed(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    triggerSync();
                }, 5000);
            }
        } catch (Throwable t) {
            LogSafe.e(TAG, "Auto-sync check failed", t);
        }
    }

    void triggerSync() {
        List<KeoDatabase.PlaylistItem> enabled = db.getEnabledPlaylists();
        if (enabled.isEmpty()) {
            List<KeoDatabase.PlaylistItem> all = db.getAllPlaylists();
            if (all.isEmpty()) {
                Toast.makeText(this, getString(R.string.main_add_offer_first), Toast.LENGTH_LONG).show();
                showPlaylistsManagerDialog();
            } else {
                Toast.makeText(this, getString(R.string.main_all_offers_disabled), Toast.LENGTH_LONG).show();
                showPlaylistsManagerDialog();
            }
            return;
        }

        if (enabled.size() == 1) {
            triggerSyncSingle(enabled.get(0));
            return;
        }

        tvStatusBadge.setText(getString(R.string.main_syncing_multi, enabled.size()));
        tvStatusBadge.setBackgroundColor(0xFF0284C7);

        PlaylistManager.syncAllEnabled(enabled, xtreamClient, db, new PlaylistManager.MultiSyncCallback() {
            @Override
            public void onProgress(String message) {
                runOnUiThread(() -> tvStatusBadge.setText("🔄 " + message));
            }

            @Override
            public void onAllComplete(int totalLive, int totalVod, int totalSeries, int succeededCount, List<String> errors, String firstTlsError) {
                runOnUiThread(() -> {
                    if (succeededCount == 0 && firstTlsError != null) {
                        tvStatusBadge.setText(getString(R.string.main_sync_error_badge));
                        tvStatusBadge.setBackgroundColor(0xFF4C0519);
                        if (!isFinishing() && !isDestroyed()) {
                            showTlsTrustDialog(firstTlsError, MainActivity.this::triggerSync);
                        }
                        return;
                    }
                    if (errors.isEmpty()) {
                        tvStatusBadge.setText(getString(R.string.main_ready_counts, totalLive, totalVod, totalSeries));
                        tvStatusBadge.setBackgroundColor(0xFF132E27);
                    } else if (succeededCount > 0) {
                        tvStatusBadge.setText(getString(R.string.main_partial_multi, succeededCount, enabled.size()));
                        tvStatusBadge.setBackgroundColor(0xFF78350F);
                    } else {
                        tvStatusBadge.setText(getString(R.string.main_sync_error_badge));
                        tvStatusBadge.setBackgroundColor(0xFF4C0519);
                    }
                    if (db != null) db.applyPendingCloudState();
                    refreshPlaylistCacheAndPills();
                    loadLocalData();
                    if (db != null) db.warmUpSearchIndexAsync();
                    if (errors.isEmpty()) {
                        Toast.makeText(MainActivity.this, getString(R.string.main_sync_done_multi, succeededCount), Toast.LENGTH_LONG).show();
                    } else if (!isFinishing() && !isDestroyed()) {
                        StringBuilder sb = new StringBuilder();
                        for (String e : errors) sb.append("• ").append(e).append("\n");
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(getString(R.string.main_sync_report_title))
                                .setMessage(sb.toString().trim() + getString(R.string.main_sync_report_suffix))
                                .setPositiveButton(getString(R.string.btn_close), null)
                                .show();
                    }
                });
            }
        });
    }

    void triggerSyncSingle(final KeoDatabase.PlaylistItem pl) {
        if (pl == null) return;
        final String label = (pl.name != null && !pl.name.isEmpty()) ? pl.name : getString(R.string.pl_default_name);
        tvStatusBadge.setText(getString(R.string.main_syncing_single, label));
        tvStatusBadge.setBackgroundColor(0xFF0284C7);

        final String[] syncWarning = new String[]{null};
        XtreamClient.SyncCallback cb = new XtreamClient.SyncCallback() {
            @Override
            public void onProgress(String message) {
                runOnUiThread(() -> tvStatusBadge.setText("🔄 " + message));
            }

            @Override
            public void onWarning(String message) {
                syncWarning[0] = message;
            }

            @Override
            public void onSuccess(int liveCount, int vodCount, int seriesCount) {
                runOnUiThread(() -> {
                    final String warning = syncWarning[0];
                    if (warning == null) {
                        tvStatusBadge.setText(getString(R.string.main_ready_counts, liveCount, vodCount, seriesCount));
                        tvStatusBadge.setBackgroundColor(0xFF132E27);
                    } else {
                        tvStatusBadge.setText(getString(R.string.main_partial_single, liveCount, vodCount, seriesCount));
                        tvStatusBadge.setBackgroundColor(0xFF78350F);
                    }
                    if (db != null) db.applyPendingCloudState();
                    refreshPlaylistCacheAndPills();
                    loadLocalData();
                    if (db != null) db.warmUpSearchIndexAsync();
                    if (warning == null) {
                        Toast.makeText(MainActivity.this, getString(R.string.main_sync_done_single, label), Toast.LENGTH_LONG).show();
                    } else if (!isFinishing() && !isDestroyed()) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(getString(R.string.main_sync_incomplete_title))
                                .setMessage(warning + getString(R.string.main_sync_incomplete_suffix))
                                .setPositiveButton(getString(R.string.btn_close), null)
                                .show();
                    }
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    tvStatusBadge.setText(getString(R.string.main_sync_error_badge));
                    tvStatusBadge.setBackgroundColor(0xFF4C0519);

                    if (isFinishing() || isDestroyed()) return;
                    if (error != null && error.startsWith(XtreamClient.TLS_ERROR_PREFIX)) {
                        showTlsTrustDialog(error, () -> triggerSyncSingle(pl));
                        return;
                    }
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(getString(R.string.main_sync_error_title, label))
                            .setMessage(getString(R.string.main_sync_error_msg, error))
                            .setPositiveButton(getString(R.string.btn_close), null)
                            .setNeutralButton(getString(R.string.btn_header_offers), (dialog, which) -> showPlaylistsManagerDialog())
                            .show();
                });
            }
        };
        if ("m3u".equalsIgnoreCase(pl.type)) {
            M3uClient.syncPlaylist(pl, db, cb);
        } else {
            xtreamClient.syncPlaylist(pl, db, cb);
        }
    }

    // Certificat HTTPS invalide : l'utilisateur peut approuver CE serveur uniquement (jamais tous les serveurs)
    private void showTlsTrustDialog(String taggedError, final Runnable retryAction) {
        if (isFinishing() || isDestroyed()) return;
        String rest = taggedError.substring(XtreamClient.TLS_ERROR_PREFIX.length());
        int sep = rest.indexOf("::");
        final String host = sep > 0 ? rest.substring(0, sep) : rest;
        String detail = sep > 0 ? rest.substring(sep + 2) : "";
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.main_tls_title))
                .setMessage(getString(R.string.main_tls_msg, host)
                        + (detail.isEmpty() ? "" : "\n\n" + detail))
                .setPositiveButton(getString(R.string.main_tls_trust_btn), (d, w) -> {
                    TlsTrust.trust(MainActivity.this, host);
                    Toast.makeText(MainActivity.this, getString(R.string.main_tls_trusted_toast, host), Toast.LENGTH_SHORT).show();
                    if (retryAction != null) retryAction.run();
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    void updateHeaderPlaylistInfo(KeoDatabase.PlaylistItem pl) {
        if (tvHeaderSyncInfo == null) return;
        List<KeoDatabase.PlaylistItem> enabled = db != null ? db.getEnabledPlaylists() : Collections.emptyList();
        if (enabled.size() >= 2) {
            tvHeaderSyncInfo.setText(getString(R.string.main_active_offers_count, enabled.size()));
        } else if (pl != null) {
            String exp = (pl.expDate != null && !pl.expDate.isEmpty()) ? " • Exp: " + pl.expDate : "";
            String sub = "m3u".equalsIgnoreCase(pl.type) ? "M3U" : (pl.username != null ? pl.username : "");
            tvHeaderSyncInfo.setText(pl.name + (sub.isEmpty() ? "" : " (" + sub + ")") + exp);
        } else {
            tvHeaderSyncInfo.setText(getString(R.string.main_no_account));
        }
    }

    private boolean focusPlaylistFilterBar() {
        if (layoutPlaylistFilterBar == null || layoutPlaylistFilterBar.getVisibility() != View.VISIBLE
                || containerPlaylistPills == null || containerPlaylistPills.getChildCount() == 0) {
            return false;
        }
        int targetIdx = 0;
        if (selectedPlaylistFilterId != null) {
            for (int i = 0; i < containerPlaylistPills.getChildCount(); i++) {
                Object tag = containerPlaylistPills.getChildAt(i).getTag();
                if (selectedPlaylistFilterId.equals(tag)) {
                    targetIdx = i;
                    break;
                }
            }
        }
        containerPlaylistPills.getChildAt(targetIdx).requestFocus();
        return true;
    }

    void refreshPlaylistCacheAndPills() {
        if (db == null) return;
        List<KeoDatabase.PlaylistItem> all = db.getAllPlaylists();
        playlistLookup.clear();
        List<KeoDatabase.PlaylistItem> enabled = new ArrayList<>();
        for (KeoDatabase.PlaylistItem p : all) {
            if (p != null && p.id != null) {
                playlistLookup.put(p.id, p);
                if (p.enabled) enabled.add(p);
            }
        }
        enabledPlaylistsCount = enabled.size();

        if (selectedPlaylistFilterId != null) {
            KeoDatabase.PlaylistItem cur = playlistLookup.get(selectedPlaylistFilterId);
            if (cur == null || !cur.enabled) {
                selectedPlaylistFilterId = null;
            }
        }

        updateHeaderPlaylistInfo(enabled.isEmpty() ? (all.isEmpty() ? null : all.get(0)) : enabled.get(0));

        if (layoutPlaylistFilterBar == null || containerPlaylistPills == null) return;
        if (enabled.size() < 2) {
            layoutPlaylistFilterBar.setVisibility(View.GONE);
            containerPlaylistPills.removeAllViews();
            return;
        }

        layoutPlaylistFilterBar.setVisibility(View.VISIBLE);
        containerPlaylistPills.removeAllViews();

        List<KeoDatabase.PlaylistItem> entries = new ArrayList<>();
        entries.add(null); // null = Toutes
        entries.addAll(enabled);

        for (int i = 0; i < entries.size(); i++) {
            final KeoDatabase.PlaylistItem pl = entries.get(i);
            final boolean isAll = (pl == null);
            final boolean isSelected = isAll ? (selectedPlaylistFilterId == null) : pl.id.equals(selectedPlaylistFilterId);
            final int accent = isAll ? 0xFF38BDF8 : PlaylistManager.parseColorSafe(pl.colorHex);

            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(dpToPx(10), dpToPx(3), dpToPx(10), dpToPx(3));
            pill.setFocusable(true);
            pill.setClickable(true);
            pill.setTag(isAll ? "__ALL__" : pl.id);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dpToPx(14));
            if (isSelected) {
                bg.setColor(PlaylistManager.withAlpha(accent, 65));
                bg.setStroke(dpToPx(1), accent);
            } else {
                bg.setColor(0xFF1E293B);
                bg.setStroke(dpToPx(1), 0xFF334155);
            }
            pill.setBackground(bg);

            if (!isAll) {
                View dot = new View(this);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(accent);
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dpToPx(7), dpToPx(7));
                dlp.setMarginEnd(dpToPx(6));
                pill.addView(dot, dlp);
            }

            TextView tv = new TextView(this);
            tv.setText(isAll ? getString(R.string.main_all_offers_count, enabled.size()) : pl.name);
            tv.setTextColor(isSelected ? Color.WHITE : 0xFFCBD5E1);
            tv.setTextSize(11f);
            tv.setTypeface(isSelected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setSingleLine(true);
            pill.addView(tv);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dpToPx(8));
            pill.setLayoutParams(lp);

            pill.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = (GradientDrawable) v.getBackground();
                if (hasFocus) {
                    d.setStroke(dpToPx(2), Color.WHITE);
                } else {
                    d.setStroke(dpToPx(1), isSelected ? accent : 0xFF334155);
                }
            });

            pill.setOnClickListener(v -> {
                String nextFilter = isAll ? null : pl.id;
                if ((selectedPlaylistFilterId == null && nextFilter == null)
                        || (selectedPlaylistFilterId != null && selectedPlaylistFilterId.equals(nextFilter))) {
                    return;
                }
                selectedPlaylistFilterId = nextFilter;
                restoredCategoryId = null;
                selectedCategory = null;
                refreshPlaylistCacheAndPills();
                if ("search".equals(currentType)) {
                    if (etGlobalSearch != null && etGlobalSearch.getText().length() >= 2) {
                        performGlobalSearch(etGlobalSearch.getText().toString(), globalSearchFilter, null, false, false);
                    }
                } else {
                    loadLocalData();
                }
            });

            final int pillIdx = i;
            final int totalPills = entries.size();
            pill.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        focusHeaderBar();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if ("search".equals(currentType) && etGlobalSearch != null && etGlobalSearch.getVisibility() == View.VISIBLE) {
                            etGlobalSearch.requestFocus();
                        } else if (categoriesAdapter != null && categoriesAdapter.getItemCount() > 0) {
                            focusCategoriesList();
                        } else {
                            focusChannelsList();
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        if (pillIdx == 0) {
                            focusActiveSidebarButton();
                        } else {
                            containerPlaylistPills.getChildAt(pillIdx - 1).requestFocus();
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (pillIdx + 1 < totalPills) {
                            containerPlaylistPills.getChildAt(pillIdx + 1).requestFocus();
                        }
                        return true;
                    }
                }
                return false;
            });

            containerPlaylistPills.addView(pill);
        }
    }

    // --- SECURE CLOUD SYNC (SUPABASE AUTH + RLS auth.uid() = id) ---

    static List<String> parseIdListFromJson(JsonObject userObj, String field) {
        return CloudSyncManager.parseIdListFromJson(userObj, field);
    }

    static Set<String> mergeCloudAndLocalIds(java.util.Collection<String> local,
                                            java.util.Collection<String> pending,
                                            java.util.Collection<String> cloud) {
        return CloudSyncManager.mergeCloudAndLocalIds(local, pending, cloud);
    }


    @Override
    protected void onResume() {
        super.onResume();
        if (prePlayerSnapshot != null) {
            FocusSnapshot snap = prePlayerSnapshot;
            prePlayerSnapshot = null;
            restoreFocusSnapshot(snap);
        }
        syncCloudSilently();
    }


    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // 0. If in timeline mode on a channel row, deactivate timeline and consume back
            if (recyclerChannels != null && recyclerChannels.getLayoutManager() != null) {
                View focused = recyclerChannels.findFocus();
                if (focused != null) {
                    RecyclerView.ViewHolder vh = recyclerChannels.findContainingViewHolder(focused);
                    if (vh instanceof ChannelsAdapter.ViewHolder) {
                        ChannelsAdapter.ViewHolder cvh = (ChannelsAdapter.ViewHolder) vh;
                        if (cvh.isTimelineMode) {
                            cvh.deactivateTimeline();
                            return true;
                        }
                    }
                }
            }
            if ("search".equals(currentType)) {
                if (recyclerSearchResults != null && recyclerSearchResults.hasFocus()) {
                    focusSearchFilterOrInput();
                    return true;
                }
                if ((btnSearchFilterAll != null && btnSearchFilterAll.hasFocus()) ||
                    (btnSearchFilterLive != null && btnSearchFilterLive.hasFocus()) ||
                    (btnSearchFilterVod != null && btnSearchFilterVod.hasFocus()) ||
                    (btnSearchFilterSeries != null && btnSearchFilterSeries.hasFocus()) ||
                    (btnSearchBackspace != null && btnSearchBackspace.hasFocus()) ||
                    (btnSearchClear != null && btnSearchClear.hasFocus())) {
                    stopContinuousBackspace();
                    if (etGlobalSearch != null) etGlobalSearch.requestFocus();
                    return true;
                }
                stopContinuousBackspace();
                if (preSearchSnapshot != null && !"search".equals(preSearchSnapshot.section)) {
                    FocusSnapshot snap = preSearchSnapshot;
                    preSearchSnapshot = null;
                    restoredCategoryId = snap.categoryId;
                    restoredChannelId = snap.channelId;
                    pendingPostLoadFocusZone = snap.focusZone;
                    switchSection(snap.section);
                    return true;
                }
                if (etGlobalSearch != null && etGlobalSearch.hasFocus()) {
                    focusActiveSidebarButton();
                    return true;
                }
                switchSection("live");
                focusActiveSidebarButton();
                return true;
            }
            if (isVodGridMode) {
                exitVodBouquetGrid();
                return true;
            }
            if (etSearch != null && etSearch.hasFocus()) {
                if (etSearch.getText() != null && etSearch.getText().length() > 0) {
                    etSearch.setText("");
                }
                etSearch.clearFocus();
                focusChannelsList();
                return true;
            }
            if (recyclerChannels != null && recyclerChannels.hasFocus()) {
                focusCategoriesList();
                return true;
            }
            if (recyclerCategories != null && recyclerCategories.hasFocus()) {
                focusActiveSidebarButton();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("saved_current_type", currentType);
        outState.putString("saved_focus_zone", lastValidFocusZone);
        if (selectedCategory != null) {
            outState.putString("saved_category_id", selectedCategory.id);
        }
        if (activeChannel != null) {
            outState.putString("saved_channel_id", activeChannel.id);
        }
        if (etSearch != null && etSearch.getText() != null) {
            outState.putString("saved_search_query", etSearch.getText().toString());
        } else if (etGlobalSearch != null && etGlobalSearch.getText() != null) {
            outState.putString("saved_search_query", etGlobalSearch.getText().toString());
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        recreate();
    }


    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        searchHandler.removeCallbacksAndMessages(null);
        vodHeroHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        super.onDestroy();
    }
}