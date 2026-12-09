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

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "KeoTV";
    private KeoDatabase db;
    private final XtreamClient xtreamClient = new XtreamClient();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // UI elements - Header & Sidebar
    private TextView tvSectionTitle;
    private TextView tvStatusBadge;
    private TextView tvHeaderSyncInfo;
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
    private EditText etGlobalSearch;
    private Button btnSearchBackspace;
    private Button btnSearchClear;
    private Button btnSearchFilterAll;
    private Button btnSearchFilterLive;
    private Button btnSearchFilterVod;
    private Button btnSearchFilterSeries;
    private TextView tvSearchResultsCount;
    private RecyclerView recyclerSearchResults;
    private ChannelsAdapter searchResultsAdapter;
    private String globalSearchFilter = "all";
    private boolean isProgrammaticSearch = false;
    private Runnable pendingInputSearchRunnable = null;
    private Runnable pendingTmdbSearchRunnable = null;
    private Runnable backspaceRepeatRunnable = null;
    private EditText activeBackspaceTarget = null;
    private final java.util.concurrent.atomic.AtomicInteger globalSearchGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final Handler searchHandler = new Handler(Looper.getMainLooper());

    // Recyclers
    private RecyclerView recyclerCategories;
    private RecyclerView recyclerChannels;

    // Detail Panel compatibility (if present)
    private TextView tvDetailName;
    private TextView tvDetailGroup;
    private TextView tvDetailResolution;
    private TextView tvDetailEpg;
    private Button btnWatchFullscreen;
    private Button btnToggleFav;
    private Button btnReplay;

    private final Map<String, String> epgCurrentTitleCache = new ConcurrentHashMap<>();
    private final Map<String, String> epgNextTitleCache = new ConcurrentHashMap<>();
    private final Map<String, String> epgPastTitleCache = new ConcurrentHashMap<>();
    private final Map<String, List<XtreamClient.EpgProgram>> epgProgramsCache = new ConcurrentHashMap<>();
    private final Map<String, XtreamClient.EpgProgram> epgCurrentProgramCache = new ConcurrentHashMap<>();
    private final Set<String> pendingEpgRequests = Collections.synchronizedSet(new HashSet<>());
    private Runnable epgDebounceRunnable;

    private CategoriesAdapter categoriesAdapter;
    private ChannelsAdapter channelsAdapter;

    // TiviMate Live EPG Hero views
    private ImageView ivLiveHeroLogo;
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
    private ImageView ivVodHeroBackdrop;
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

    private boolean isVodGridMode = false;
    private long lastBottomReachedTime = 0;
    private long lastTopReachedTime = 0;
    private long lastCategoryBottomTime = 0;
    private long lastCategoryTopTime = 0;
    private static final long CAROUSEL_PAUSE_MS = 1000;
    private final Handler vodHeroHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingVodHeroRunnable = null;
    private final Map<String, JsonObject> vodDetailsCache = new ConcurrentHashMap<>();

    private String currentType = "live"; // "live", "replay", "vod", "series", "favs", "search"
    private String selectedPlaylistFilterId = null; // null = Toutes les offres actives
    private final Map<String, KeoDatabase.PlaylistItem> playlistLookup = new HashMap<>();
    private int enabledPlaylistsCount = 0;
    private View layoutPlaylistFilterBar;
    private LinearLayout containerPlaylistPills;
    private KeoDatabase.CategoryItem selectedCategory = null;
    private KeoDatabase.ChannelItem activeChannel = null;
    private boolean isSearching = false;
    private String restoredCategoryId = null;
    private String restoredChannelId = null;
    private String restoredSearchQuery = null;
    private String pendingPostLoadFocusZone = null;

    // Deterministic Focus Tracking & Back-Navigation Snapshots
    private String lastValidFocusZone = "categories";
    private long lastIntentionalSidebarFocusMs = 0L;
    private boolean isRestoringFocusGuard = false;
    private FocusSnapshot preSettingsSnapshot = null;
    private FocusSnapshot prePlayerSnapshot = null;
    private FocusSnapshot preSearchSnapshot = null;
    private boolean suppressNextDialogDismissRestore = false;

    private static class FocusSnapshot {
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
        try {
            SharedPreferences prefs = newBase.getSharedPreferences("keotv_prefs", Context.MODE_PRIVATE);
            float scale = prefs.getFloat("pref_font_scale", 1.0f);
            if (scale >= 0.7f && scale <= 1.6f && Math.abs(scale - 1.0f) > 0.01f) {
                Configuration config = new Configuration(newBase.getResources().getConfiguration());
                config.fontScale = scale;
                super.attachBaseContext(newBase.createConfigurationContext(config));
                return;
            }
        } catch (Exception ignored) {}
        super.attachBaseContext(newBase);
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
            Log.e(TAG, "FATAL CRASH on thread " + thread.getName(), throwable);
            try {
                File crashLog = new File(getFilesDir(), "crash.log");
                FileWriter fw = new FileWriter(crashLog, false);
                PrintWriter pw = new PrintWriter(fw);
                throwable.printStackTrace(pw);
                pw.flush();
                pw.close();
            } catch (Exception ignored) {}
        });

        try {
            setContentView(R.layout.activity_main);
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
                    Log.e(TAG, "Error in post-launch playlist check", t);
                }
            });

            // Delayed silent OTA update check (after 3.5s)
            mainHandler.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                try {
                    UpdateManager.checkForUpdates(MainActivity.this, false);
                } catch (Throwable t) {
                    Log.e(TAG, "Error in background update check", t);
                }
            }, 3500);

        } catch (Throwable t) {
            Log.e(TAG, "Fatal error during MainActivity onCreate", t);
            Toast.makeText(this, "Démarrage KeoTV : " + t.getMessage(), Toast.LENGTH_LONG).show();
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

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    private final java.util.concurrent.atomic.AtomicInteger sectionLoadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final java.util.concurrent.atomic.AtomicInteger categoryLoadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private volatile boolean wantFocusChannelsOnCategoryLoad = false;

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
            if (tvSectionTitle != null) tvSectionTitle.setText("🔍 RECHERCHE GLOBALE");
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
            if (tvSectionTitle != null) tvSectionTitle.setText("🔄 REPLAY / RATTRAPAGE");
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText("BOUQUETS REPLAY");
            if (tvChannelsHeader != null) tvChannelsHeader.setText("CHAÎNES AVEC REPLAY");
        } else if ("vod".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText("🎬 FILMS VOD");
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText("CATÉGORIES FILMS");
            if (tvChannelsHeader != null) tvChannelsHeader.setText("CATALOGUE FILMS");
        } else if ("series".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText("🍿 SÉRIES TV");
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText("CATÉGORIES SÉRIES");
            if (tvChannelsHeader != null) tvChannelsHeader.setText("CATALOGUE SÉRIES");
        } else if ("favs".equals(section)) {
            if (tvSectionTitle != null) tvSectionTitle.setText("⭐ FAVORIS");
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText("SECTIONS FAVORIS");
            if (tvChannelsHeader != null) tvChannelsHeader.setText("VOS FAVORIS");
        } else {
            if (tvSectionTitle != null) tvSectionTitle.setText("📺 DIRECT TV");
            if (tvBouquetsHeader != null) tvBouquetsHeader.setText("BOUQUETS TV");
            if (tvChannelsHeader != null) tvChannelsHeader.setText("CHAÎNES & PROGRAMMES");
        }

        loadLocalData();
    }

    private void switchToSearch(String query) {
        switchToSearch(query, null);
    }

    private void switchToSearch(String query, KeoDatabase.ChannelItem sourceItemToIndex) {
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

    private void performGlobalSearch(String query, String filter) {
        performGlobalSearch(query, filter, null, false, true);
    }

    private void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex) {
        performGlobalSearch(query, filter, sourceItemToIndex, sourceItemToIndex != null, true);
    }

    private static final Map<String, JsonObject> tmdbPersonSearchCache = new ConcurrentHashMap<>();
    private static final Map<Integer, JsonObject> tmdbPersonCreditsCache = new ConcurrentHashMap<>();

    private void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex, final boolean forcePersonSearch, final boolean allowTmdbPersonEnrichment) {
        final String q = query != null ? query.replace('\u00A0', ' ').trim() : "";
        if (pendingInputSearchRunnable != null) {
            searchHandler.removeCallbacks(pendingInputSearchRunnable);
            pendingInputSearchRunnable = null;
        }
        if (pendingTmdbSearchRunnable != null) {
            searchHandler.removeCallbacks(pendingTmdbSearchRunnable);
            pendingTmdbSearchRunnable = null;
        }
        final int myGen = globalSearchGeneration.incrementAndGet();

        if (q.length() < 2) {
            if (tvSearchResultsCount != null) {
                tvSearchResultsCount.setText(q.isEmpty()
                        ? "Saisissez un texte pour rechercher dans tous les catalogues."
                        : "Saisissez au moins 2 caractères pour lancer la recherche.");
            }
            if (searchResultsAdapter != null) {
                searchResultsAdapter.setItems(new ArrayList<>());
            }
            return;
        }

        if (tvSearchResultsCount != null) {
            tvSearchResultsCount.setText("Recherche en cours pour '" + q + "'...");
        }

        if (sourceItemToIndex != null && sourceItemToIndex.id != null) {
            db.updateChannelMetadataInMemoryOnly(sourceItemToIndex.id, sourceItemToIndex.cast, sourceItemToIndex.director);
            new Thread(() -> {
                try {
                    db.updateChannelMetadata(
                            sourceItemToIndex.id,
                            sourceItemToIndex.cast,
                            sourceItemToIndex.director,
                            sourceItemToIndex.plot,
                            sourceItemToIndex.genre,
                            sourceItemToIndex.releaseDate,
                            sourceItemToIndex.rating
                    );
                } catch (Exception ignored) {}
            }).start();
        }

        new Thread(() -> {
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
            final String streamTypeFilter = "all".equals(filter) ? null : filter;
            final List<KeoDatabase.ChannelItem> results = db.searchChannels(q, streamTypeFilter, selectedPlaylistFilterId);
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
            final List<KeoDatabase.ChannelItem> currentResults = new ArrayList<>(results);

            runOnUiThread(() -> {
                if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
                boolean resultsHadFocus = (recyclerSearchResults != null && recyclerSearchResults.hasFocus());
                if (tvSearchResultsCount != null) {
                    tvSearchResultsCount.setText(currentResults.size() + " résultat(s) trouvé(s) pour '" + q + "'");
                }
                if (searchResultsAdapter != null) {
                    searchResultsAdapter.setItems(new ArrayList<>(currentResults));
                    if (resultsHadFocus && !currentResults.isEmpty()) {
                        focusRecyclerViewItem(recyclerSearchResults, 0);
                    }
                }
            });

            if (allowTmdbPersonEnrichment && q.length() >= 3 && !"live".equals(streamTypeFilter)) {
                enrichSearchResultsWithActorCredits(q, streamTypeFilter, currentResults, myGen, forcePersonSearch);
            }
        }).start();
    }

    private static int extractCreditYear(JsonObject c) {
        if (c == null) return 0;
        String dateStr = "";
        if (c.has("release_date") && !c.get("release_date").isJsonNull()) {
            dateStr = c.get("release_date").getAsString().trim();
        } else if (c.has("first_air_date") && !c.get("first_air_date").isJsonNull()) {
            dateStr = c.get("first_air_date").getAsString().trim();
        }
        if (dateStr.length() >= 4) {
            try {
                int y = Integer.parseInt(dateStr.substring(0, 4));
                if (y >= 1920 && y <= 2035) return y;
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private static boolean hasExcludedGenre(JsonObject c, boolean allowDocumentary) {
        if (c == null || !c.has("genre_ids") || !c.get("genre_ids").isJsonArray()) return false;
        JsonArray gArr = c.getAsJsonArray("genre_ids");
        for (int i = 0; i < gArr.size(); i++) {
            try {
                int gid = gArr.get(i).getAsInt();
                // 10763 = News, 10767 = Talk Show, 10764 = Reality
                if (gid == 10763 || gid == 10767 || gid == 10764) return true;
                // 99 = Documentary
                if (gid == 99 && !allowDocumentary) return true;
            } catch (Exception ignored) {}
        }
        return false;
    }

    private static void sortSearchChannelItemsDeterministically(List<KeoDatabase.ChannelItem> items) {
        if (items == null || items.size() <= 1) return;
        final Map<String, String> normCache = new HashMap<>(items.size() * 2);
        final Map<String, Integer> langCache = new HashMap<>(items.size() * 2);
        for (KeoDatabase.ChannelItem item : items) {
            if (item == null || item.id == null) continue;
            String raw = item.name != null ? item.name : "";
            normCache.put(item.id, KeoDatabase.normalizeTitleForMatch(raw));
            String upper = raw.toUpperCase(Locale.ROOT);
            int lp = (upper.contains("FR") || upper.contains("VF") || upper.contains("VO") || upper.contains("MULTI")) ? 0 : 1;
            langCache.put(item.id, lp);
        }
        Collections.sort(items, (a, b) -> {
            boolean aVod = a.streamType != null && ("vod".equalsIgnoreCase(a.streamType) || "series".equalsIgnoreCase(a.streamType));
            boolean bVod = b.streamType != null && ("vod".equalsIgnoreCase(b.streamType) || "series".equalsIgnoreCase(b.streamType));
            if (aVod != bVod) return aVod ? -1 : 1;
            String na = normCache.get(a.id);
            String nb = normCache.get(b.id);
            if (na != null && nb != null) {
                int c = na.compareTo(nb);
                if (c != 0) return c;
            }
            Integer la = langCache.get(a.id);
            Integer lb = langCache.get(b.id);
            if (la != null && lb != null && !la.equals(lb)) {
                return Integer.compare(la, lb);
            }
            String ra = a.name != null ? a.name : "";
            String rb = b.name != null ? b.name : "";
            return ra.compareToIgnoreCase(rb);
        });
    }

    private void enrichSearchResultsWithActorCredits(String query, String streamTypeFilter, List<KeoDatabase.ChannelItem> currentResults, final int myGen, final boolean forcePersonSearch) {
        if (query == null || query.trim().length() < 3) return;
        if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
        final String q = query.replace('\u00A0', ' ').trim();
        try {
            String qLower = KeoDatabase.stripAccents(q).toLowerCase(Locale.ROOT).trim();
            String qTitleNorm = KeoDatabase.normalizeTitleForMatch(q);

            // Count how many current results matched directly by title (to avoid turning movie searches like "Rambo" into minor crew searches)
            int directTitleMatchCount = 0;
            synchronized (currentResults) {
                for (KeoDatabase.ChannelItem item : currentResults) {
                    if (item == null || item.name == null) continue;
                    String itemNorm = KeoDatabase.normalizeTitleForMatch(item.name);
                    if (itemNorm.equals(qTitleNorm) || itemNorm.startsWith(qTitleNorm + " ")) {
                        directTitleMatchCount++;
                    }
                }
            }

            JsonObject searchObj = tmdbPersonSearchCache.get(qLower);
            if (searchObj == null) {
                String enc = URLEncoder.encode(q, "UTF-8");
                String searchUrl = "https://api.themoviedb.org/3/search/person?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + enc + "&language=fr-FR";
                String searchJson = XtreamClient.fetchTmdbUrl(searchUrl);
                if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
                searchObj = JsonParser.parseString(searchJson).getAsJsonObject();
                tmdbPersonSearchCache.put(qLower, searchObj);
            }
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
            JsonArray results = searchObj.has("results") && searchObj.get("results").isJsonArray()
                    ? searchObj.getAsJsonArray("results") : null;
            if (results == null || results.size() == 0) return;

            JsonObject bestPerson = null;
            double bestScore = -1.0;
            for (int i = 0; i < Math.min(10, results.size()); i++) {
                JsonObject p = results.get(i).getAsJsonObject();
                String name = p.has("name") && !p.get("name").isJsonNull() ? p.get("name").getAsString() : "";
                String nameNorm = KeoDatabase.stripAccentsLowerFast(name).trim();
                double pop = p.has("popularity") && !p.get("popularity").isJsonNull() ? p.get("popularity").getAsDouble() : 0.0;
                String dept = p.has("known_for_department") && !p.get("known_for_department").isJsonNull() ? p.get("known_for_department").getAsString() : "";
                boolean isActorOrDirector = "Acting".equalsIgnoreCase(dept) || "Directing".equalsIgnoreCase(dept);

                int knownForVotes = 0;
                if (p.has("known_for") && p.get("known_for").isJsonArray()) {
                    JsonArray kf = p.getAsJsonArray("known_for");
                    for (int k = 0; k < kf.size(); k++) {
                        if (kf.get(k).isJsonObject()) {
                            JsonObject kObj = kf.get(k).getAsJsonObject();
                            if (kObj.has("vote_count") && !kObj.get("vote_count").isJsonNull()) {
                                knownForVotes += kObj.get("vote_count").getAsInt();
                            }
                        }
                    }
                }

                boolean exactNameMatch = nameNorm.equals(qLower);
                boolean surnameMatch = nameNorm.endsWith(" " + qLower);
                boolean firstNameMatch = nameNorm.startsWith(qLower + " ");

                if (!forcePersonSearch) {
                    // When the user typed in the search box manually:
                    // 1. Must match full name, surname, or first name
                    if (!exactNameMatch && !surnameMatch && !firstNameMatch) {
                        continue;
                    }
                    // 2. If user typed a single word (not an exact full name), require a genuinely well-known actor/director
                    if (!exactNameMatch) {
                        if (!isActorOrDirector) continue;
                        if (knownForVotes < 2500 && pop < 12.0) continue;
                        // 3. If the query already matches 2+ movie titles directly (e.g. "Rambo", "Rocky"), only enrich if it's a major surname match
                        if (directTitleMatchCount >= 2 && (!surnameMatch || knownForVotes < 15000)) {
                            continue;
                        }
                    }
                }

                double score = knownForVotes + (pop * 20.0);
                if (exactNameMatch) {
                    score += 500000.0;
                } else if (surnameMatch) {
                    score += 25000.0;
                } else if (firstNameMatch) {
                    score += 10000.0;
                }
                if (isActorOrDirector) {
                    score += 2000.0;
                }
                if (score > bestScore && (knownForVotes > 20 || pop > 1.0 || exactNameMatch || forcePersonSearch)) {
                    bestScore = score;
                    bestPerson = p;
                }
            }
            if (bestPerson == null) return;

            int personId = bestPerson.get("id").getAsInt();
            final String personName = bestPerson.has("name") ? bestPerson.get("name").getAsString() : q;
            final String personNameNorm = KeoDatabase.stripAccentsLowerFast(personName).trim();
            final boolean isExactPersonQuery = forcePersonSearch || personNameNorm.equals(qLower);
            final String[] personTokens = personNameNorm.split("\\s+");
            final String personSurname = personTokens.length > 1 ? personTokens[personTokens.length - 1] : personNameNorm;
            final String knownDept = bestPerson.has("known_for_department") ? bestPerson.get("known_for_department").getAsString() : "Acting";
            final boolean isDirector = "Directing".equalsIgnoreCase(knownDept);

            JsonObject creditsObj = tmdbPersonCreditsCache.get(personId);
            if (creditsObj == null) {
                String creditsUrl = "https://api.themoviedb.org/3/person/" + personId + "/combined_credits?api_key=f090bb54758cabf231fb605d3e3e0468&language=fr-FR";
                String creditsJson = XtreamClient.fetchTmdbUrl(creditsUrl);
                if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
                creditsObj = JsonParser.parseString(creditsJson).getAsJsonObject();
                tmdbPersonCreditsCache.put(personId, creditsObj);
            }
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;

            List<String> titles = new ArrayList<>(600);
            Set<String> seenTitleStrings = new HashSet<>(600);
            Map<String, Set<Integer>> normTitleYears = new HashMap<>(600);
            final java.util.Set<String> directorTitles = new java.util.HashSet<>();
            final java.util.Set<String> actorTitles = new java.util.HashSet<>();

            if (creditsObj.has("crew") && creditsObj.get("crew").isJsonArray()) {
                JsonArray crewArr = creditsObj.getAsJsonArray("crew");
                List<JsonObject> dirCredits = new ArrayList<>();
                for (int i = 0; i < crewArr.size(); i++) {
                    JsonObject c = crewArr.get(i).getAsJsonObject();
                    String job = c.has("job") && !c.get("job").isJsonNull() ? c.get("job").getAsString() : "";
                    String dept = c.has("department") && !c.get("department").isJsonNull() ? c.get("department").getAsString() : "";
                    int voteCount = c.has("vote_count") && !c.get("vote_count").isJsonNull() ? c.get("vote_count").getAsInt() : 0;
                    if (("Director".equalsIgnoreCase(job) || "Directing".equalsIgnoreCase(dept)) && voteCount >= 5) {
                        if (!hasExcludedGenre(c, true)) {
                            dirCredits.add(c);
                        }
                    }
                }
                Collections.sort(dirCredits, (a, b) -> {
                    int va = a.has("vote_count") && !a.get("vote_count").isJsonNull() ? a.get("vote_count").getAsInt() : 0;
                    int vb = b.has("vote_count") && !b.get("vote_count").isJsonNull() ? b.get("vote_count").getAsInt() : 0;
                    return Integer.compare(vb, va);
                });
                for (JsonObject c : dirCredits) {
                    int creditYear = extractCreditYear(c);
                    List<String> cur = new ArrayList<>();
                    collectTitlesFromCredit(cur, c);
                    for (String t : cur) {
                        String norm = KeoDatabase.normalizeTitleForMatch(t);
                        if (!norm.isEmpty()) directorTitles.add(norm);
                        if (creditYear > 0) KeoDatabase.registerTitleYear(normTitleYears, t, creditYear);
                        if (seenTitleStrings.add(t)) titles.add(t);
                    }
                }
            }

            if (creditsObj.has("cast") && creditsObj.get("cast").isJsonArray()) {
                JsonArray castArr = creditsObj.getAsJsonArray("cast");
                List<JsonObject> castCredits = new ArrayList<>();
                for (int i = 0; i < castArr.size(); i++) {
                    JsonObject c = castArr.get(i).getAsJsonObject();
                    String character = c.has("character") && !c.get("character").isJsonNull() ? c.get("character").getAsString().trim() : "";
                    String charLower = character.toLowerCase(Locale.ROOT);
                    String mediaType = c.has("media_type") && !c.get("media_type").isJsonNull() ? c.get("media_type").getAsString() : "";
                    int voteCount = c.has("vote_count") && !c.get("vote_count").isJsonNull() ? c.get("vote_count").getAsInt() : 0;
                    int episodeCount = c.has("episode_count") && !c.get("episode_count").isJsonNull() ? c.get("episode_count").getAsInt() : 99;

                    String tFr = c.has("title") && !c.get("title").isJsonNull() ? c.get("title").getAsString()
                            : (c.has("name") && !c.get("name").isJsonNull() ? c.get("name").getAsString() : "");
                    String tNorm = KeoDatabase.stripAccents(tFr).toLowerCase(Locale.ROOT);
                    boolean hasPersonSurnameInTitle = personSurname.length() >= 4 && tNorm.contains(personSurname);

                    if (charLower.contains("uncredited") || charLower.contains("non crédité") || charLower.contains("non credite")
                            || charLower.contains("archive")) {
                        continue;
                    }
                    // Skip talk shows, news, reality, and documentaries (unless the documentary title is about the person)
                    if (hasExcludedGenre(c, hasPersonSurnameInTitle)) {
                        continue;
                    }
                    // Skip TV guest appearances (< 5 episodes or < 20 votes)
                    if ("tv".equalsIgnoreCase(mediaType) && (episodeCount < 5 || voteCount < 20)) {
                        continue;
                    }
                    // Skip obscure movies/shorts with < 18 votes
                    if ("movie".equalsIgnoreCase(mediaType) && voteCount < 18 && !hasPersonSurnameInTitle) {
                        continue;
                    }
                    if (charLower.equals("self") || charLower.startsWith("self ") || charLower.startsWith("self-")
                            || charLower.contains("himself") || charLower.contains("herself")
                            || charLower.contains("lui-même") || charLower.contains("lui-meme")
                            || charLower.contains("elle-même") || charLower.contains("elle-meme")
                            || charLower.equals("host") || charLower.equals("guest")) {
                        if (!hasPersonSurnameInTitle) {
                            continue;
                        }
                    }
                    castCredits.add(c);
                }
                Collections.sort(castCredits, (a, b) -> {
                    int va = a.has("vote_count") && !a.get("vote_count").isJsonNull() ? a.get("vote_count").getAsInt() : 0;
                    int vb = b.has("vote_count") && !b.get("vote_count").isJsonNull() ? b.get("vote_count").getAsInt() : 0;
                    return Integer.compare(vb, va);
                });
                // Process ALL legitimate acting credits with year validation
                for (JsonObject c : castCredits) {
                    int creditYear = extractCreditYear(c);
                    List<String> cur = new ArrayList<>();
                    collectTitlesFromCredit(cur, c);
                    for (String t : cur) {
                        String norm = KeoDatabase.normalizeTitleForMatch(t);
                        if (!norm.isEmpty()) actorTitles.add(norm);
                        if (creditYear > 0) KeoDatabase.registerTitleYear(normTitleYears, t, creditYear);
                        if (seenTitleStrings.add(t)) titles.add(t);
                    }
                }
            }

            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;

            // Combine:
            // 1) Local person search by resolved full personName
            // 2) Full in-memory catalog title + year search across all TMDB credits
            List<KeoDatabase.ChannelItem> personDbChannels = db.searchChannelsByPersonName(personName, streamTypeFilter);
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
            List<KeoDatabase.ChannelItem> creditChannels = titles.isEmpty()
                    ? new ArrayList<>()
                    : db.searchChannelsByTitles(titles, normTitleYears, streamTypeFilter);
            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;

            java.util.Set<String> existingIds = new java.util.HashSet<>();
            final List<KeoDatabase.ChannelItem> mergedResults = new ArrayList<>();
            // Only keep Step-1 results if this wasn't a specific person search (to discard partial title noise)
            if (!isExactPersonQuery) {
                synchronized (currentResults) {
                    for (KeoDatabase.ChannelItem item : currentResults) {
                        if (item != null && item.id != null && existingIds.add(item.id)) {
                            mergedResults.add(item);
                        }
                    }
                }
            }

            for (KeoDatabase.ChannelItem pItem : personDbChannels) {
                if (pItem != null && pItem.id != null && existingIds.add(pItem.id)) {
                    mergedResults.add(pItem);
                }
            }

            List<KeoDatabase.ChannelItem> directedBatch = new ArrayList<>();
            List<KeoDatabase.ChannelItem> actedBatch = new ArrayList<>();

            for (KeoDatabase.ChannelItem newItem : creditChannels) {
                if (newItem == null || newItem.id == null) continue;
                if (existingIds.add(newItem.id)) {
                    mergedResults.add(newItem);
                }
                String normItem = KeoDatabase.normalizeTitleForMatch(newItem.name);
                boolean isTitleDirected = directorTitles.contains(normItem) || (isDirector && !actorTitles.contains(normItem));
                boolean isTitleActed = actorTitles.contains(normItem) || (!isDirector && !directorTitles.contains(normItem));
                if (isTitleDirected) directedBatch.add(newItem);
                if (isTitleActed) actedBatch.add(newItem);
            }

            if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;

            sortSearchChannelItemsDeterministically(mergedResults);
            synchronized (currentResults) {
                currentResults.clear();
                currentResults.addAll(mergedResults);
            }

            if (myGen == globalSearchGeneration.get() && "search".equals(currentType)) {
                final int totalCount = mergedResults.size();
                final String roleLabel = (!directorTitles.isEmpty() && isDirector) ? "réalisateur" : "filmographie complète";
                runOnUiThread(() -> {
                    if (myGen != globalSearchGeneration.get() || !"search".equals(currentType)) return;
                    boolean resultsHadFocus = (recyclerSearchResults != null && recyclerSearchResults.hasFocus());
                    String prevFocusedId = (resultsHadFocus && activeChannel != null) ? activeChannel.id : null;
                    int prevPos = searchResultsAdapter != null ? searchResultsAdapter.getSelectedPos() : 0;

                    if (tvSearchResultsCount != null) {
                        tvSearchResultsCount.setText(totalCount + " résultat(s) pour '" + personName + "' (" + roleLabel + ")");
                    }
                    if (searchResultsAdapter != null) {
                        searchResultsAdapter.setItems(new ArrayList<>(mergedResults));
                        if (resultsHadFocus && !mergedResults.isEmpty()) {
                            int targetIdx = Math.max(0, Math.min(prevPos, mergedResults.size() - 1));
                            if (prevFocusedId != null) {
                                for (int i = 0; i < mergedResults.size(); i++) {
                                    if (prevFocusedId.equals(mergedResults.get(i).id)) {
                                        targetIdx = i;
                                        break;
                                    }
                                }
                            }
                            searchResultsAdapter.setSelectedPos(targetIdx);
                            focusRecyclerViewItem(recyclerSearchResults, targetIdx);
                        }
                    }
                });
            }

            // Persist person indexing in background AFTER UI is already updated!
            if (!directedBatch.isEmpty()) {
                db.indexPersonForChannels(directedBatch, personName, true, false);
            }
            if (!actedBatch.isEmpty()) {
                db.indexPersonForChannels(actedBatch, personName, false, true);
            }
        } catch (Exception e) {
            Log.e(TAG, "enrichSearchResultsWithActorCredits error: " + e.getMessage());
        }
    }

    private void collectTitlesFromCredit(List<String> titles, JsonObject c) {
        if (c.has("title") && !c.get("title").isJsonNull()) {
            addTitleVariants(titles, c.get("title").getAsString());
        }
        if (c.has("original_title") && !c.get("original_title").isJsonNull()) {
            addTitleVariants(titles, c.get("original_title").getAsString());
        }
        if (c.has("name") && !c.get("name").isJsonNull()) {
            addTitleVariants(titles, c.get("name").getAsString());
        }
        if (c.has("original_name") && !c.get("original_name").isJsonNull()) {
            addTitleVariants(titles, c.get("original_name").getAsString());
        }
    }

    private void addTitleVariants(List<String> list, String title) {
        if (title == null) return;
        String t = title.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ').trim();
        if (t.length() < 3) return;
        if (t.matches("^\\d+$")) return;
        if (!list.contains(t)) list.add(t);

        String noDots = t.replace(".", "").trim();
        if (!noDots.equals(t) && noDots.length() >= 3 && !list.contains(noDots)) {
            list.add(noDots);
        }

        String unacc = KeoDatabase.stripAccents(t);
        if (!unacc.equals(t) && unacc.length() >= 3 && !list.contains(unacc)) {
            list.add(unacc);
        }

        // Only split subtitles on ':' or whitespace-surrounded dash (' - ', ' – ', ' — '), NEVER on hyphens inside words ("Camping-Car", "Au-delà")
        String[] parts = KeoDatabase.splitSubtitleFast(t);
        if (parts != null && parts.length > 0) {
            String base = parts[0].trim();
            if (base.length() >= 4 && !base.matches("^\\d+$") && !list.contains(base)) {
                list.add(base);
                String baseUnacc = KeoDatabase.stripAccents(base);
                if (!baseUnacc.equals(base) && !list.contains(baseUnacc)) {
                    list.add(baseUnacc);
                }
            }
        }

        String lower = t.toLowerCase(Locale.ROOT);
        String stripped = null;
        if (lower.startsWith("le ") || lower.startsWith("la ") || lower.startsWith("un ")) {
            stripped = t.substring(3).trim();
        } else if (lower.startsWith("les ") || lower.startsWith("the ") || lower.startsWith("des ")) {
            stripped = t.substring(4).trim();
        } else if (lower.startsWith("l'") || lower.startsWith("d'")) {
            stripped = t.substring(2).trim();
        } else if (lower.startsWith("une ")) {
            stripped = t.substring(4).trim();
        }
        if (stripped != null && stripped.length() >= 6 && !list.contains(stripped)) {
            list.add(stripped);
        }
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
            new Thread(() -> {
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
            }).start();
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

        categoriesAdapter = new CategoriesAdapter();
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
        channelsAdapter = new ChannelsAdapter();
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
            searchResultsAdapter = new ChannelsAdapter();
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
        } catch (Exception ignored) {}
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

    private FocusSnapshot captureCurrentFocusSnapshot() {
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

    private void restoreFocusSnapshot(final FocusSnapshot snap) {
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

    private void focusRecyclerViewItem(RecyclerView rv, int position) {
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

    private void focusActiveSidebarButton() {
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

    private void focusCategoriesList() {
        if (recyclerCategories == null || categoriesAdapter == null || categoriesAdapter.getItemCount() == 0) return;
        lastValidFocusZone = "categories";
        int target = Math.max(0, Math.min(categoriesAdapter.getSelectedPos(), categoriesAdapter.getItemCount() - 1));
        focusRecyclerViewItem(recyclerCategories, target);
    }

    private void focusChannelsList() {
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

    private void updateVodHeroBanner(KeoDatabase.ChannelItem item, int position, int totalCount) {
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
                } catch (Exception ignored) {}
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
        } catch (Throwable ignored) {}
    }

    private KeoDatabase.CategoryItem pendingCategoryToLoad = null;
    private final Runnable categoryDebounceRunnable = new Runnable() {
        @Override
        public void run() {
            if (pendingCategoryToLoad != null) {
                selectCategory(pendingCategoryToLoad);
            }
        }
    };

    private void selectCategoryDebounced(KeoDatabase.CategoryItem cat) {
        pendingCategoryToLoad = cat;
        mainHandler.removeCallbacks(categoryDebounceRunnable);
        mainHandler.postDelayed(categoryDebounceRunnable, 140);
    }

    private void loadLocalData() {
        final int mySecGen = sectionLoadGeneration.get();
        final String loadType = currentType;
        new Thread(() -> {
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
                        tvChannelsHeader.setText("Aucun élément disponible dans cette section.");
                    }
                    if (hadCatFocus) {
                        focusActiveSidebarButton();
                    }
                }
            });
        }).start();
    }

    private void selectCategory(KeoDatabase.CategoryItem cat) {
        if (cat == null) return;
        selectedCategory = cat;
        final int myCatGen = categoryLoadGeneration.incrementAndGet();
        final String loadType = currentType;
        new Thread(() -> {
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
                Log.e(TAG, "Error querying channels for category: " + cat.id, t);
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
        }).start();
    }

    private void selectChannel(KeoDatabase.ChannelItem ch) {
        activeChannel = ch;
        if (ch == null) return;

        // Clear stale replay program title when switching channels
        PlayerActivity.pendingCurrentProgramTitle = null;
        PlayerActivity.pendingCurrentProgramDesc = null;
        PlayerActivity.pendingCurrentProgramTime = null;
        PlayerActivity.pendingNextProgramTitle = null;

        if (tvDetailName != null) tvDetailName.setText(ch.name);
        if (tvDetailGroup != null) {
            tvDetailGroup.setText(selectedCategory != null ? selectedCategory.name : "Direct TV");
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

    private void fetchEpgForChannel(final KeoDatabase.ChannelItem ch) {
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

    private void updateLiveHeroBanner(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, boolean isPast, boolean isCurrent, boolean isFuture) {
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
                tvLiveHeroBadge.setText("🔴 EN DIRECT");
                tvLiveHeroBadge.setTextColor(0xFF34D399);
                tvLiveHeroBadge.setBackgroundColor(0xFF132E27);
                tvLiveHeroBadge.setVisibility(View.VISIBLE);
            } else if (isPast) {
                if (ch.tvArchive == 1 || "replay".equals(currentType)) {
                    tvLiveHeroBadge.setText("↺ REPLAY DISPONIBLE");
                    tvLiveHeroBadge.setTextColor(0xFF38BDF8);
                    tvLiveHeroBadge.setBackgroundColor(0xFF0F243A);
                } else {
                    tvLiveHeroBadge.setText("DIFFUSÉ");
                    tvLiveHeroBadge.setTextColor(0xFF94A3B8);
                    tvLiveHeroBadge.setBackgroundColor(0xFF1E293B);
                }
                tvLiveHeroBadge.setVisibility(View.VISIBLE);
            } else if (isFuture) {
                tvLiveHeroBadge.setText("⏭️ PROCHAINEMENT");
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
                tvLiveHeroDesc.setText("Naviguez sur la timeline pour explorer les programmes en direct, passés (Replay) et futurs.");
            }
        }
    }

    private void showProgramDetailDialog(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog) {
        if (isFinishing() || isDestroyed() || prog == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F172A);
        int pad = dpToPx(20);
        root.setPadding(pad, pad, pad, pad);

        TextView tvCh = new TextView(this);
        tvCh.setText(ch != null ? "📺 " + ch.name : "Guide TV");
        tvCh.setTextColor(0xFF38BDF8);
        tvCh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvCh.setTypeface(null, Typeface.BOLD);
        root.addView(tvCh);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(prog.title != null ? prog.title : "");
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setPadding(0, dpToPx(6), 0, 0);
        root.addView(tvTitle);

        TextView tvTime = new TextView(this);
        String timeStr = prog.getFormattedTime();
        if (prog.durationMinutes > 0) timeStr += " • " + prog.durationMinutes + " min";
        tvTime.setText("🕒 " + timeStr);
        tvTime.setTextColor(0xFF94A3B8);
        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvTime.setPadding(0, dpToPx(4), 0, dpToPx(12));
        root.addView(tvTime);

        ScrollView sv = new ScrollView(this);
        TextView tvDesc = new TextView(this);
        tvDesc.setText(prog.desc != null && !prog.desc.isEmpty() ? prog.desc : "Aucune description détaillée disponible pour ce programme.");
        tvDesc.setTextColor(0xFFCBD5E1);
        tvDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvDesc.setLineSpacing(dpToPx(2), 1.1f);
        sv.addView(tvDesc);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        root.addView(sv, svLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dpToPx(14), 0, 0);

        Button btnClose = new Button(this);
        btnClose.setText("Fermer");
        btnClose.setTextColor(0xFFFFFFFF);
        btnClose.setBackgroundResource(R.drawable.bg_button_selector);
        btnClose.setFocusable(true);
        actions.addView(btnClose);

        root.addView(actions);

        final FocusSnapshot snap = captureCurrentFocusSnapshot();
        builder.setView(root);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> restoreFocusSnapshot(snap));
        dialog.show();
        btnClose.requestFocus();
    }

    private boolean handleCarouselDown(int currentPos, int totalCount, boolean isVod) {
        return handleCarouselDown(recyclerChannels, currentPos, totalCount, isVod);
    }

    private boolean handleCarouselDown(RecyclerView rv, int currentPos, int totalCount, boolean isVod) {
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

    private boolean handleCarouselUp(int currentPos, int totalCount, boolean isVod) {
        return handleCarouselUp(recyclerChannels, currentPos, totalCount, isVod);
    }

    private boolean handleCarouselUp(RecyclerView rv, int currentPos, int totalCount, boolean isVod) {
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

    private XtreamClient.EpgProgram getCurrentProgram(KeoDatabase.ChannelItem item) {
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

    private XtreamClient.EpgProgram getPastProgram(KeoDatabase.ChannelItem item) {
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

    private XtreamClient.EpgProgram getNextProgram(KeoDatabase.ChannelItem item) {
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

    private boolean handleCategoryCarouselDown(int currentPos, int totalCount) {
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

    private boolean handleCategoryCarouselUp(int currentPos, int totalCount) {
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

    private void launchPlayerFullscreen() {
        if (activeChannel == null) {
            Toast.makeText(this, "Sélectionnez d'abord un programme", Toast.LENGTH_SHORT).show();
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

        if (activeChannel.streamUrl == null || activeChannel.streamUrl.isEmpty()) {
            Toast.makeText(this, "Flux vidéo non disponible pour cette chaîne", Toast.LENGTH_SHORT).show();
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
        PlayerActivity.pendingSeriesId = null;
        PlayerActivity.pendingCurrentProgramTitle = null;
        PlayerActivity.pendingCurrentProgramDesc = null;
        PlayerActivity.pendingCurrentProgramTime = null;
        PlayerActivity.pendingNextProgramTitle = null;

        prePlayerSnapshot = captureCurrentFocusSnapshot();
        Intent intent = new Intent(this, PlayerActivity.class);
        startActivity(intent);
    }

    private long getSavedPositionForUrl(String url) {
        if (url == null || url.isEmpty()) return 0L;
        try {
            SharedPreferences prefs = getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            org.json.JSONObject item = root.optJSONObject(url);
            if (item != null) {
                return item.optLong("positionMs", 0L);
            }
        } catch (Exception ignored) {}
        return 0L;
    }

    private org.json.JSONObject getSavedSeriesProgress(String seriesId) {
        if (seriesId == null || seriesId.isEmpty()) return null;
        try {
            SharedPreferences prefs = getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
            org.json.JSONObject root = new org.json.JSONObject(jsonStr);
            return root.optJSONObject("series_" + seriesId);
        } catch (Exception ignored) {}
        return null;
    }

    private String formatPlaybackTime(long ms) {
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s);
        } else {
            return String.format(Locale.getDefault(), "%02d:%02d", m, s);
        }
    }

    private void launchMoviePlayer(String url, String title, boolean forceRestart) {
        if (prePlayerSnapshot == null) {
            prePlayerSnapshot = captureCurrentFocusSnapshot();
        }
        List<String> urls = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        urls.add(url);
        titles.add(title);
        PlayerActivity.pendingUrls = urls;
        PlayerActivity.pendingTitles = titles;
        PlayerActivity.pendingIndex = 0;
        PlayerActivity.pendingIsLive = false;
        PlayerActivity.pendingSeriesId = null;
        PlayerActivity.pendingForceRestart = forceRestart;
        if (forceRestart) {
            PlayerActivity.pendingStartPositionMs = 0L;
        }
        startActivity(new Intent(this, PlayerActivity.class));
    }

    // --- FICHE FILM (VOD MOVIE DETAIL DIALOG) ---
    private void populateActorChips(LinearLayout layoutActorsContainer, String castStr, AlertDialog dialog, KeoDatabase.ChannelItem movieItem, String[] firstActor) {
        populateActorChips(layoutActorsContainer, movieItem != null ? movieItem.director : "", castStr, dialog, movieItem, firstActor);
    }

    private void populateActorChips(LinearLayout layoutActorsContainer, String directorStr, String castStr, AlertDialog dialog, KeoDatabase.ChannelItem movieItem, String[] firstActor) {
        if (layoutActorsContainer == null) return;
        boolean hasDirector = (directorStr != null && !directorStr.trim().isEmpty());
        boolean hasCast = (castStr != null && !castStr.trim().isEmpty());
        if (!hasDirector && !hasCast) return;

        layoutActorsContainer.removeAllViews();

        // 1. Render clickable Director chip(s) first in distinct amber/gold badge style
        if (hasDirector) {
            String[] dirList = directorStr.split("[,;/]");
            int dirAdded = 0;
            for (String rawDir : dirList) {
                final String dirName = rawDir.trim();
                if (dirName.isEmpty()) continue;
                dirAdded++;

                Button dirChip = new Button(MainActivity.this);
                dirChip.setText("🎬 Réal. : " + dirName);
                dirChip.setTextColor(0xFFFDE68A);
                dirChip.setTextSize(11.5f);
                dirChip.setTypeface(Typeface.DEFAULT_BOLD);
                dirChip.setAllCaps(false);
                dirChip.setFocusable(true);
                dirChip.setPadding(dpToPx(12), dpToPx(5), dpToPx(12), dpToPx(5));

                GradientDrawable dirBg = new GradientDrawable();
                dirBg.setColor(0x33F59E0B);
                dirBg.setCornerRadius(dpToPx(14));
                dirBg.setStroke(dpToPx(1), 0xFFF59E0B);
                dirChip.setBackground(dirBg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(34));
                lp.setMarginEnd(dpToPx(8));
                dirChip.setLayoutParams(lp);

                dirChip.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable bg = (GradientDrawable) dirChip.getBackground();
                    if (hasFocus) {
                        bg.setColor(0xFFD97706);
                        bg.setStroke(dpToPx(2), Color.WHITE);
                        dirChip.setTextColor(Color.WHITE);
                        dirChip.setScaleX(1.05f);
                        dirChip.setScaleY(1.05f);
                    } else {
                        bg.setColor(0x33F59E0B);
                        bg.setStroke(dpToPx(1), 0xFFF59E0B);
                        dirChip.setTextColor(0xFFFDE68A);
                        dirChip.setScaleX(1.0f);
                        dirChip.setScaleY(1.0f);
                    }
                });

                dirChip.setOnClickListener(v -> {
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    switchToSearch(dirName, movieItem);
                });

                layoutActorsContainer.addView(dirChip);
                if (dirAdded >= 3) break;
            }
        }

        // 2. Render clickable Actor chips right after Director chip(s)
        if (hasCast) {
            String[] actorList = castStr.split("[,;/]");
            int addedCount = 0;
            for (String rawActor : actorList) {
                final String actorName = rawActor.trim();
                if (actorName.isEmpty()) continue;
                if (addedCount == 0 && firstActor != null && firstActor.length > 0) {
                    firstActor[0] = actorName;
                }
                addedCount++;

                Button actorChip = new Button(MainActivity.this);
                actorChip.setText("👤 " + actorName);
                actorChip.setTextColor(0xFFE2E8F0);
                actorChip.setTextSize(11.5f);
                actorChip.setTypeface(Typeface.DEFAULT_BOLD);
                actorChip.setAllCaps(false);
                actorChip.setFocusable(true);
                actorChip.setPadding(dpToPx(12), dpToPx(5), dpToPx(12), dpToPx(5));

                GradientDrawable chipBg = new GradientDrawable();
                chipBg.setColor(0x2B334155);
                chipBg.setCornerRadius(dpToPx(14));
                chipBg.setStroke(dpToPx(1), 0xFF475569);
                actorChip.setBackground(chipBg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(34));
                lp.setMarginEnd(dpToPx(8));
                actorChip.setLayoutParams(lp);

                actorChip.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable bg = (GradientDrawable) actorChip.getBackground();
                    if (hasFocus) {
                        bg.setColor(0xFF0284C7);
                        bg.setStroke(dpToPx(2), Color.WHITE);
                        actorChip.setScaleX(1.05f);
                        actorChip.setScaleY(1.05f);
                    } else {
                        bg.setColor(0x2B334155);
                        bg.setStroke(dpToPx(1), 0xFF475569);
                        actorChip.setScaleX(1.0f);
                        actorChip.setScaleY(1.0f);
                    }
                });

                actorChip.setOnClickListener(v -> {
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    switchToSearch(actorName, movieItem);
                });

                layoutActorsContainer.addView(actorChip);
                if (addedCount >= 16) break;
            }
        }
    }

    private void bindDirectorHeaderButton(Button btnDir, TextView tvDir, final String directorStr, final AlertDialog dialog, final KeoDatabase.ChannelItem item) {
        if (directorStr != null && !directorStr.trim().isEmpty()) {
            String[] dirs = directorStr.split("[,;/]");
            final String firstDir = dirs.length > 0 ? dirs[0].trim() : directorStr.trim();
            if (btnDir != null) {
                btnDir.setText("🎬 Réalisateur : " + directorStr.trim());
                btnDir.setVisibility(View.VISIBLE);
                btnDir.setOnClickListener(v -> {
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    switchToSearch(firstDir, item);
                });
                if (tvDir != null) tvDir.setVisibility(View.GONE);
            } else if (tvDir != null) {
                tvDir.setText("Réalisateur : " + directorStr.trim());
                tvDir.setVisibility(View.VISIBLE);
            }
        } else {
            if (btnDir != null) btnDir.setVisibility(View.GONE);
            if (tvDir != null) tvDir.setVisibility(View.GONE);
        }
    }

    private void enrichItemCreditsFromTmdb(final KeoDatabase.ChannelItem item, final AlertDialog dialog,
                                           final Button btnDir, final TextView tvDir,
                                           final LinearLayout layoutActorsContainer, final String[] firstActor) {
        if (item == null || item.name == null) return;
        boolean needDirector = (item.director == null || item.director.trim().isEmpty());
        boolean needCast = (item.cast == null || item.cast.trim().isEmpty());
        if (!needDirector && !needCast) return;

        new Thread(() -> {
            try {
                String cleanTitle = KeoDatabase.extractCleanTitle(item.name);
                if (cleanTitle.length() < 2) return;
                int targetYear = KeoDatabase.extractYear(item.name, item.releaseDate);
                boolean isSeries = "series".equalsIgnoreCase(item.streamType);
                String encTitle = URLEncoder.encode(cleanTitle, "UTF-8");

                int tmdbId = -1;
                if (isSeries) {
                    String searchUrl = "https://api.themoviedb.org/3/search/tv?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR";
                    String json = XtreamClient.fetchTmdbUrl(searchUrl);
                    JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
                    JsonArray arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    if (arr != null && arr.size() > 0) {
                        tmdbId = pickBestTmdbMatchId(arr, cleanTitle, targetYear);
                    }
                } else {
                    String searchUrl = "https://api.themoviedb.org/3/search/movie?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR"
                            + (targetYear > 0 ? "&year=" + targetYear : "");
                    String json = XtreamClient.fetchTmdbUrl(searchUrl);
                    JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
                    JsonArray arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    if ((arr == null || arr.size() == 0) && targetYear > 0) {
                        String fallbackUrl = "https://api.themoviedb.org/3/search/movie?api_key=f090bb54758cabf231fb605d3e3e0468&query=" + encTitle + "&language=fr-FR";
                        json = XtreamClient.fetchTmdbUrl(fallbackUrl);
                        obj = JsonParser.parseString(json).getAsJsonObject();
                        arr = obj.has("results") && obj.get("results").isJsonArray() ? obj.getAsJsonArray("results") : null;
                    }
                    if (arr != null && arr.size() > 0) {
                        tmdbId = pickBestTmdbMatchId(arr, cleanTitle, targetYear);
                    }
                }

                if (tmdbId <= 0) return;

                String foundDirector = "";
                String foundCast = "";

                if (isSeries) {
                    String detailUrl = "https://api.themoviedb.org/3/tv/" + tmdbId + "?api_key=f090bb54758cabf231fb605d3e3e0468&append_to_response=credits&language=fr-FR";
                    String detailJson = XtreamClient.fetchTmdbUrl(detailUrl);
                    JsonObject detailObj = JsonParser.parseString(detailJson).getAsJsonObject();
                    List<String> dirs = new ArrayList<>();
                    if (detailObj.has("created_by") && detailObj.get("created_by").isJsonArray()) {
                        JsonArray cb = detailObj.getAsJsonArray("created_by");
                        for (int i = 0; i < Math.min(2, cb.size()); i++) {
                            JsonObject p = cb.get(i).getAsJsonObject();
                            if (p.has("name") && !p.get("name").isJsonNull()) {
                                dirs.add(p.get("name").getAsString().trim());
                            }
                        }
                    }
                    if (detailObj.has("credits") && detailObj.get("credits").isJsonObject()) {
                        JsonObject cred = detailObj.getAsJsonObject("credits");
                        if (dirs.isEmpty() && cred.has("crew") && cred.get("crew").isJsonArray()) {
                            JsonArray crew = cred.getAsJsonArray("crew");
                            for (int i = 0; i < crew.size(); i++) {
                                JsonObject c = crew.get(i).getAsJsonObject();
                                String job = c.has("job") && !c.get("job").isJsonNull() ? c.get("job").getAsString() : "";
                                if ("Director".equalsIgnoreCase(job) || "Series Director".equalsIgnoreCase(job)) {
                                    String n = c.has("name") && !c.get("name").isJsonNull() ? c.get("name").getAsString().trim() : "";
                                    if (!n.isEmpty() && !dirs.contains(n)) dirs.add(n);
                                    if (dirs.size() >= 2) break;
                                }
                            }
                        }
                        if (cred.has("cast") && cred.get("cast").isJsonArray()) {
                            JsonArray castArr = cred.getAsJsonArray("cast");
                            List<String> actors = new ArrayList<>();
                            for (int i = 0; i < Math.min(12, castArr.size()); i++) {
                                JsonObject a = castArr.get(i).getAsJsonObject();
                                if (a.has("name") && !a.get("name").isJsonNull()) {
                                    actors.add(a.get("name").getAsString().trim());
                                }
                            }
                            foundCast = android.text.TextUtils.join(", ", actors);
                        }
                    }
                    foundDirector = android.text.TextUtils.join(", ", dirs);
                } else {
                    String credUrl = "https://api.themoviedb.org/3/movie/" + tmdbId + "/credits?api_key=f090bb54758cabf231fb605d3e3e0468&language=fr-FR";
                    String credJson = XtreamClient.fetchTmdbUrl(credUrl);
                    JsonObject credObj = JsonParser.parseString(credJson).getAsJsonObject();
                    if (credObj.has("crew") && credObj.get("crew").isJsonArray()) {
                        JsonArray crew = credObj.getAsJsonArray("crew");
                        List<String> dirs = new ArrayList<>();
                        for (int i = 0; i < crew.size(); i++) {
                            JsonObject c = crew.get(i).getAsJsonObject();
                            String job = c.has("job") && !c.get("job").isJsonNull() ? c.get("job").getAsString() : "";
                            if ("Director".equalsIgnoreCase(job)) {
                                String n = c.has("name") && !c.get("name").isJsonNull() ? c.get("name").getAsString().trim() : "";
                                if (!n.isEmpty() && !dirs.contains(n)) dirs.add(n);
                                if (dirs.size() >= 2) break;
                            }
                        }
                        foundDirector = android.text.TextUtils.join(", ", dirs);
                    }
                    if (credObj.has("cast") && credObj.get("cast").isJsonArray()) {
                        JsonArray castArr = credObj.getAsJsonArray("cast");
                        List<String> actors = new ArrayList<>();
                        for (int i = 0; i < Math.min(12, castArr.size()); i++) {
                            JsonObject a = castArr.get(i).getAsJsonObject();
                            if (a.has("name") && !a.get("name").isJsonNull()) {
                                actors.add(a.get("name").getAsString().trim());
                            }
                        }
                        foundCast = android.text.TextUtils.join(", ", actors);
                    }
                }

                boolean updated = false;
                if ((item.director == null || item.director.trim().isEmpty()) && !foundDirector.isEmpty()) {
                    item.director = foundDirector;
                    updated = true;
                }
                if ((item.cast == null || item.cast.trim().isEmpty()) && !foundCast.isEmpty()) {
                    item.cast = foundCast;
                    updated = true;
                }
                if (!updated) return;

                db.updateChannelMetadata(item.id, item.cast, item.director, item.plot, item.genre, item.releaseDate, item.rating);

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || dialog == null || !dialog.isShowing()) return;
                    bindDirectorHeaderButton(btnDir, tvDir, item.director, dialog, item);
                    populateActorChips(layoutActorsContainer, item.director, item.cast, dialog, item, firstActor);
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private static int pickBestTmdbMatchId(JsonArray results, String cleanTitle, int targetYear) {
        String targetNorm = KeoDatabase.normalizeTitleForMatch(cleanTitle);
        int bestId = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < Math.min(8, results.size()); i++) {
            JsonObject r = results.get(i).getAsJsonObject();
            if (!r.has("id") || r.get("id").isJsonNull()) continue;
            int id = r.get("id").getAsInt();
            String t1 = r.has("title") && !r.get("title").isJsonNull() ? r.get("title").getAsString()
                    : (r.has("name") && !r.get("name").isJsonNull() ? r.get("name").getAsString() : "");
            String t2 = r.has("original_title") && !r.get("original_title").isJsonNull() ? r.get("original_title").getAsString()
                    : (r.has("original_name") && !r.get("original_name").isJsonNull() ? r.get("original_name").getAsString() : "");
            String n1 = KeoDatabase.normalizeTitleForMatch(t1);
            String n2 = KeoDatabase.normalizeTitleForMatch(t2);
            int y = extractCreditYear(r);

            int score = 0;
            if (n1.equals(targetNorm) || n2.equals(targetNorm)) {
                score += 500;
            } else if (n1.startsWith(targetNorm) || n2.startsWith(targetNorm)) {
                score += 200;
            }
            if (targetYear > 0 && y > 0) {
                int diff = Math.abs(targetYear - y);
                if (diff == 0) score += 400;
                else if (diff <= 1) score += 250;
                else if (diff <= 2) score += 100;
                else score -= 300;
            }
            score -= (i * 15);
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
            }
        }
        return bestId;
    }

    private void showMovieDetailDialog(final KeoDatabase.ChannelItem movieItem) {
        if (isFinishing() || isDestroyed() || movieItem == null) return;

        try {
            final FocusSnapshot snap = captureCurrentFocusSnapshot();
            final KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(movieItem);
            View view = LayoutInflater.from(this).inflate(R.layout.dialog_movie_detail, null);

            TextView tvTitle = view.findViewById(R.id.tv_movie_title);
            TextView tvRating = view.findViewById(R.id.tv_movie_rating);
            TextView tvYear = view.findViewById(R.id.tv_movie_year);
            TextView tvDuration = view.findViewById(R.id.tv_movie_duration);
            TextView tvGenre = view.findViewById(R.id.tv_movie_genre);
            ImageView ivPoster = view.findViewById(R.id.iv_movie_poster);
            TextView tvPlot = view.findViewById(R.id.tv_movie_plot);
            TextView tvDirector = view.findViewById(R.id.tv_movie_director);
            Button btnMovieDirector = view.findViewById(R.id.btn_movie_director);
            TextView tvCast = view.findViewById(R.id.tv_movie_cast);
            LinearLayout layoutActorsContainer = view.findViewById(R.id.layout_actors_container);
            Button btnSearchActor = view.findViewById(R.id.btn_search_actor);
            Button btnRestart = view.findViewById(R.id.btn_restart_movie);
            Button btnPlay = view.findViewById(R.id.btn_play_movie);
            Button btnFav = view.findViewById(R.id.btn_fav_movie);
            Button btnClose = view.findViewById(R.id.btn_close_movie);

            tvTitle.setText(movieItem.name);
            if (movieItem.logo != null && !movieItem.logo.isEmpty()) {
                ImageLoader.load(this, movieItem.logo, ivPoster);
            }

            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setView(view)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            final String[] firstActor = new String[]{""};
            final String[] streamUrlHolder = new String[]{movieItem.streamUrl};
            final long[] savedPosHolder = new long[]{getSavedPositionForUrl(movieItem.streamUrl)};

            // Immediate pre-population from cached database metadata
            if (movieItem.rating != null && !movieItem.rating.isEmpty()) {
                tvRating.setText("⭐ " + movieItem.rating);
            }
            if (movieItem.releaseDate != null && !movieItem.releaseDate.isEmpty()) {
                tvYear.setText(movieItem.releaseDate);
            }
            if (movieItem.genre != null && !movieItem.genre.isEmpty()) {
                tvGenre.setText(" • " + movieItem.genre);
            }
            if (movieItem.plot != null && !movieItem.plot.isEmpty()) {
                tvPlot.setText(movieItem.plot);
            }
            bindDirectorHeaderButton(btnMovieDirector, tvDirector, movieItem.director, dialog, movieItem);
            if ((movieItem.director != null && !movieItem.director.isEmpty()) || (movieItem.cast != null && !movieItem.cast.isEmpty())) {
                populateActorChips(layoutActorsContainer, movieItem.director, movieItem.cast, dialog, movieItem, firstActor);
            }
            enrichItemCreditsFromTmdb(movieItem, dialog, btnMovieDirector, tvDirector, layoutActorsContainer, firstActor);

            Runnable updatePlayButtons = () -> {
                long pos = savedPosHolder[0];
                if (pos > 15000L) {
                    btnPlay.setText("▶ Reprendre (" + formatPlaybackTime(pos) + ")");
                    if (btnRestart != null) {
                        btnRestart.setVisibility(View.VISIBLE);
                        btnRestart.setText("↺ Recommencer du début");
                    }
                } else {
                    btnPlay.setText("▶ Regarder le Film");
                    if (btnRestart != null) {
                        btnRestart.setVisibility(View.GONE);
                    }
                }
            };
            updatePlayButtons.run();

            if (pl != null && "xtream".equalsIgnoreCase(pl.type) && pl.serverUrl != null && !pl.serverUrl.isEmpty()) {
                final String vodLookupId = (movieItem.streamId != null && !movieItem.streamId.isEmpty()) ? movieItem.streamId : movieItem.id;
                xtreamClient.fetchVodInfo(pl.serverUrl, pl.username, pl.password, vodLookupId, new XtreamClient.VodInfoCallback() {
                    @Override
                    public void onSuccess(JsonObject info, JsonObject movieData) {
                        if (isFinishing() || isDestroyed()) return;

                        if (info.has("name") && !info.get("name").isJsonNull()) {
                            tvTitle.setText(info.get("name").getAsString());
                        }
                        if (info.has("rating") && !info.get("rating").isJsonNull()) {
                            tvRating.setText("⭐ " + info.get("rating").getAsString());
                        }
                        if (info.has("releasedate") && !info.get("releasedate").isJsonNull()) {
                            tvYear.setText(info.get("releasedate").getAsString());
                        } else if (info.has("year") && !info.get("year").isJsonNull()) {
                            tvYear.setText(info.get("year").getAsString());
                        }
                        if (info.has("duration_secs") && !info.get("duration_secs").isJsonNull()) {
                            try {
                                int secs = Integer.parseInt(info.get("duration_secs").getAsString());
                                int hours = secs / 3600;
                                int mins = (secs % 3600) / 60;
                                tvDuration.setText(" • " + (hours > 0 ? hours + "h " : "") + mins + "m");
                            } catch (Exception ignored) {}
                        }
                        if (info.has("genre") && !info.get("genre").isJsonNull()) {
                            tvGenre.setText(" • " + info.get("genre").getAsString());
                        }
                        if (info.has("plot") && !info.get("plot").isJsonNull()) {
                            tvPlot.setText(info.get("plot").getAsString());
                        }

                        // Extract full metadata
                        String cast = "";
                        if (info.has("cast") && !info.get("cast").isJsonNull()) {
                            cast = info.get("cast").getAsString().trim();
                        } else if (info.has("actors") && !info.get("actors").isJsonNull()) {
                            cast = info.get("actors").getAsString().trim();
                        }
                        String director = info.has("director") && !info.get("director").isJsonNull() ? info.get("director").getAsString().trim() : (movieItem.director != null ? movieItem.director : "");
                        String genre = info.has("genre") && !info.get("genre").isJsonNull() ? info.get("genre").getAsString().trim() : (movieItem.genre != null ? movieItem.genre : "");
                        String plot = info.has("plot") && !info.get("plot").isJsonNull() ? info.get("plot").getAsString().trim() : (movieItem.plot != null ? movieItem.plot : "");
                        String releaseDate = "";
                        if (info.has("releasedate") && !info.get("releasedate").isJsonNull()) {
                            releaseDate = info.get("releasedate").getAsString().trim();
                        } else if (info.has("year") && !info.get("year").isJsonNull()) {
                            releaseDate = info.get("year").getAsString().trim();
                        } else if (movieItem.releaseDate != null) {
                            releaseDate = movieItem.releaseDate;
                        }
                        String rating = info.has("rating") && !info.get("rating").isJsonNull() ? info.get("rating").getAsString().trim() : (movieItem.rating != null ? movieItem.rating : "");

                        if (!cast.isEmpty()) {
                            movieItem.cast = cast;
                        }
                        if (!director.isEmpty()) {
                            movieItem.director = director;
                        }
                        movieItem.genre = genre;
                        movieItem.plot = plot;
                        movieItem.releaseDate = releaseDate;
                        movieItem.rating = rating;

                        bindDirectorHeaderButton(btnMovieDirector, tvDirector, movieItem.director, dialog, movieItem);
                        if ((movieItem.director != null && !movieItem.director.isEmpty()) || (movieItem.cast != null && !movieItem.cast.isEmpty())) {
                            populateActorChips(layoutActorsContainer, movieItem.director, movieItem.cast, dialog, movieItem, firstActor);
                        }
                        enrichItemCreditsFromTmdb(movieItem, dialog, btnMovieDirector, tvDirector, layoutActorsContainer, firstActor);

                        // Persist metadata asynchronously in database
                        final String fCast = movieItem.cast;
                        final String fDirector = director;
                        final String fGenre = genre;
                        final String fPlot = plot;
                        final String fReleaseDate = releaseDate;
                        final String fRating = rating;
                        new Thread(() -> db.updateChannelMetadata(movieItem.id, fCast, fDirector, fPlot, fGenre, fReleaseDate, fRating)).start();

                        if (info.has("movie_image") && !info.get("movie_image").isJsonNull()) {
                            ImageLoader.load(MainActivity.this, info.get("movie_image").getAsString(), ivPoster);
                        }
                        if (movieData.has("container_extension") && !movieData.get("container_extension").isJsonNull()) {
                            String ext = movieData.get("container_extension").getAsString();
                            String rawId = movieItem.id.replace("xtream_vod_", "");
                            streamUrlHolder[0] = pl.serverUrl.replaceAll("/+$", "") + "/movie/" + pl.username + "/" + pl.password + "/" + rawId + "." + ext;

                            long constructedPos = getSavedPositionForUrl(streamUrlHolder[0]);
                            if (constructedPos > 15000L) {
                                savedPosHolder[0] = constructedPos;
                            }
                            runOnUiThread(updatePlayButtons);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        Log.e(TAG, "Vod info error: " + error);
                    }
                });
            }

            btnPlay.setOnClickListener(v -> {
                prePlayerSnapshot = snap;
                suppressNextDialogDismissRestore = true;
                dialog.dismiss();
                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), false);
            });

            btnPlay.setOnLongClickListener(v -> {
                if (savedPosHolder[0] > 15000L) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(tvTitle.getText().toString())
                            .setMessage("Options de lecture du film :")
                            .setPositiveButton("↺ Recommencer du début", (d, which) -> {
                                prePlayerSnapshot = snap;
                                suppressNextDialogDismissRestore = true;
                                dialog.dismiss();
                                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), true);
                            })
                            .setNegativeButton("▶ Reprendre (" + formatPlaybackTime(savedPosHolder[0]) + ")", (d, which) -> {
                                prePlayerSnapshot = snap;
                                suppressNextDialogDismissRestore = true;
                                dialog.dismiss();
                                launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), false);
                            })
                            .setNeutralButton("Annuler", null)
                            .show();
                    return true;
                }
                return false;
            });

            if (btnRestart != null) {
                btnRestart.setOnClickListener(v -> {
                    prePlayerSnapshot = snap;
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    launchMoviePlayer(streamUrlHolder[0], tvTitle.getText().toString(), true);
                });
            }

            btnFav.setText(movieItem.isFav ? "★ Retirer favori" : "⭐ Favori");
            btnFav.setOnClickListener(v -> {
                db.toggleFavorite(movieItem.id);
                movieItem.isFav = !movieItem.isFav;
                btnFav.setText(movieItem.isFav ? "★ Retirer favori" : "⭐ Favori");
                Toast.makeText(MainActivity.this, movieItem.isFav ? "Ajouté aux favoris" : "Retiré des favoris", Toast.LENGTH_SHORT).show();
                pushAccountsToCloud(false);
            });

            if (btnSearchActor != null) {
                btnSearchActor.setOnClickListener(v -> {
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    if (!firstActor[0].isEmpty()) {
                        switchToSearch(firstActor[0], movieItem);
                    } else {
                        switchToSearch(tvTitle.getText().toString(), movieItem);
                    }
                });
            }

            btnClose.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                if (suppressNextDialogDismissRestore) {
                    suppressNextDialogDismissRestore = false;
                    return;
                }
                restoreFocusSnapshot(snap);
            });
            dialog.show();

            if (dialog.getWindow() != null) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                int w = (int) (dm.widthPixels * 0.94f);
                int h = (int) (dm.heightPixels * 0.92f);
                dialog.getWindow().setLayout(w, h);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }

            btnPlay.requestFocus();

        } catch (Throwable t) {
            Log.e(TAG, "Failed to show movie detail dialog", t);
        }
    }

    // --- FICHE SÉRIE (SERIES DETAIL DIALOG WITH SEASONS & EPISODES) ---
    private void showSeriesDetailDialog(final KeoDatabase.ChannelItem seriesItem) {
        if (isFinishing() || isDestroyed() || seriesItem == null) return;

        try {
            final FocusSnapshot snap = captureCurrentFocusSnapshot();
            final KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(seriesItem);
            View view = LayoutInflater.from(this).inflate(R.layout.dialog_series_detail, null);

            TextView tvTitle = view.findViewById(R.id.tv_series_title);
            TextView tvRating = view.findViewById(R.id.tv_series_rating);
            TextView tvMeta = view.findViewById(R.id.tv_series_meta);
            TextView tvDirector = view.findViewById(R.id.tv_series_director);
            Button btnSeriesDirector = view.findViewById(R.id.btn_series_director);
            ImageView ivCover = view.findViewById(R.id.iv_series_cover);
            TextView tvPlot = view.findViewById(R.id.tv_series_plot);
            TextView tvCast = view.findViewById(R.id.tv_series_cast);
            LinearLayout layoutActorsContainer = view.findViewById(R.id.layout_series_actors_container);
            Button btnResume = view.findViewById(R.id.btn_resume_series);
            LinearLayout layoutSeasons = view.findViewById(R.id.layout_seasons);
            RecyclerView recyclerEpisodes = view.findViewById(R.id.recycler_episodes);
            Button btnSearchActor = view.findViewById(R.id.btn_search_series_actor);
            Button btnFav = view.findViewById(R.id.btn_fav_series);
            Button btnClose = view.findViewById(R.id.btn_close_series);

            recyclerEpisodes.setLayoutManager(new LinearLayoutManager(this));

            tvTitle.setText(seriesItem.name);
            if (seriesItem.logo != null && !seriesItem.logo.isEmpty()) {
                ImageLoader.load(this, seriesItem.logo, ivCover);
            }

            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setView(view)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            final String[] firstActor = new String[]{""};
            final String rawId = (seriesItem.streamId != null && !seriesItem.streamId.isEmpty())
                    ? seriesItem.streamId
                    : seriesItem.id.replaceFirst("^.*xtream_series_", "");

            // Pre-populate cached metadata
            if (seriesItem.rating != null && !seriesItem.rating.isEmpty()) {
                tvRating.setText("⭐ " + seriesItem.rating);
            }
            if (seriesItem.plot != null && !seriesItem.plot.isEmpty()) {
                tvPlot.setText(seriesItem.plot);
            }
            bindDirectorHeaderButton(btnSeriesDirector, tvDirector, seriesItem.director, dialog, seriesItem);
            if (seriesItem.genre != null && !seriesItem.genre.isEmpty() && tvMeta != null) {
                String meta = (seriesItem.releaseDate != null ? seriesItem.releaseDate + " • " : "") + seriesItem.genre;
                tvMeta.setText(meta);
            }
            if ((seriesItem.director != null && !seriesItem.director.isEmpty()) || (seriesItem.cast != null && !seriesItem.cast.isEmpty())) {
                populateActorChips(layoutActorsContainer, seriesItem.director, seriesItem.cast, dialog, seriesItem, firstActor);
            }
            enrichItemCreditsFromTmdb(seriesItem, dialog, btnSeriesDirector, tvDirector, layoutActorsContainer, firstActor);

            // Check saved series resume progress
            org.json.JSONObject savedProg = getSavedSeriesProgress(rawId);
            if (savedProg != null && btnResume != null) {
                final String savedUrl = savedProg.optString("url", "");
                final String savedTitle = savedProg.optString("title", "");
                final long savedPos = savedProg.optLong("positionMs", 0L);
                if (savedPos > 15000L && !savedUrl.isEmpty()) {
                    btnResume.setVisibility(View.VISIBLE);
                    String shortTitle = savedTitle.replace(seriesItem.name, "").replaceAll("^\\s*-\\s*", "").trim();
                    if (shortTitle.isEmpty()) shortTitle = savedTitle;
                    btnResume.setText("▶ Reprendre : " + shortTitle + " (" + formatPlaybackTime(savedPos) + ")");
                    btnResume.setOnClickListener(v -> {
                        prePlayerSnapshot = snap;
                        suppressNextDialogDismissRestore = true;
                        dialog.dismiss();
                        List<String> urls = new ArrayList<>();
                        urls.add(savedUrl);
                        List<String> titles = new ArrayList<>();
                        titles.add(savedTitle.isEmpty() ? seriesItem.name : savedTitle);
                        PlayerActivity.pendingUrls = urls;
                        PlayerActivity.pendingTitles = titles;
                        PlayerActivity.pendingIndex = 0;
                        PlayerActivity.pendingIsLive = false;
                        PlayerActivity.pendingSeriesId = rawId;
                        Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
                        startActivity(intent);
                    });
                    btnResume.setOnLongClickListener(v -> {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(seriesItem.name)
                                .setMessage("Options de reprise de la série :")
                                .setPositiveButton("↺ Recommencer cet épisode", (d, which) -> {
                                    prePlayerSnapshot = snap;
                                    suppressNextDialogDismissRestore = true;
                                    dialog.dismiss();
                                    List<String> urls = new ArrayList<>();
                                    urls.add(savedUrl);
                                    List<String> titles = new ArrayList<>();
                                    titles.add(savedTitle.isEmpty() ? seriesItem.name : savedTitle);
                                    PlayerActivity.pendingUrls = urls;
                                    PlayerActivity.pendingTitles = titles;
                                    PlayerActivity.pendingIndex = 0;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = rawId;
                                    PlayerActivity.pendingForceRestart = true;
                                    Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
                                    startActivity(intent);
                                })
                                .setNegativeButton("▶ Reprendre (" + formatPlaybackTime(savedPos) + ")", (d, which) -> {
                                    btnResume.performClick();
                                })
                                .setNeutralButton("Annuler", null)
                                .show();
                        return true;
                    });
                } else {
                    btnResume.setVisibility(View.GONE);
                }
            } else if (btnResume != null) {
                btnResume.setVisibility(View.GONE);
            }

            // Favorites button
            if (btnFav != null) {
                btnFav.setText(seriesItem.isFav ? "★ Retirer favori" : "⭐ Favori");
                btnFav.setOnClickListener(v -> {
                    db.toggleFavorite(seriesItem.id);
                    seriesItem.isFav = !seriesItem.isFav;
                    btnFav.setText(seriesItem.isFav ? "★ Retirer favori" : "⭐ Favori");
                    Toast.makeText(MainActivity.this, seriesItem.isFav ? "Ajouté aux favoris" : "Retiré des favoris", Toast.LENGTH_SHORT).show();
                    pushAccountsToCloud(false);
                });
            }

            // Search actor / series button
            if (btnSearchActor != null) {
                btnSearchActor.setOnClickListener(v -> {
                    suppressNextDialogDismissRestore = true;
                    dialog.dismiss();
                    if (firstActor[0] != null && !firstActor[0].isEmpty()) {
                        switchToSearch(firstActor[0], seriesItem);
                    } else {
                        switchToSearch(seriesItem.name, seriesItem);
                    }
                });
            }

            if (pl != null && "xtream".equalsIgnoreCase(pl.type) && pl.serverUrl != null && !pl.serverUrl.isEmpty()) {
                xtreamClient.fetchSeriesInfo(pl.serverUrl, pl.username, pl.password, rawId, new XtreamClient.SeriesInfoCallback() {
                    @Override
                    public void onSuccess(JsonObject seriesDetails) {
                        if (isFinishing() || isDestroyed()) return;

                        JsonObject info = seriesDetails.has("info") && seriesDetails.get("info").isJsonObject()
                                 ? seriesDetails.getAsJsonObject("info") : new JsonObject();

                        if (info.has("name") && !info.get("name").isJsonNull()) {
                            tvTitle.setText(info.get("name").getAsString());
                        }
                        if (info.has("rating") && !info.get("rating").isJsonNull()) {
                            tvRating.setText("⭐ " + info.get("rating").getAsString());
                        }
                        if (info.has("plot") && !info.get("plot").isJsonNull()) {
                            tvPlot.setText(info.get("plot").getAsString());
                        }
                        if (info.has("cover") && !info.get("cover").isJsonNull()) {
                            ImageLoader.load(MainActivity.this, info.get("cover").getAsString(), ivCover);
                        }

                        // Extract and cache metadata
                        String cast = info.has("cast") && !info.get("cast").isJsonNull() ? info.get("cast").getAsString().trim() : (seriesItem.cast != null ? seriesItem.cast : "");
                        if (cast.isEmpty() && info.has("actors") && !info.get("actors").isJsonNull()) {
                            cast = info.get("actors").getAsString().trim();
                        }
                        String director = info.has("director") && !info.get("director").isJsonNull() ? info.get("director").getAsString().trim() : (seriesItem.director != null ? seriesItem.director : "");
                        String genre = info.has("genre") && !info.get("genre").isJsonNull() ? info.get("genre").getAsString().trim() : (seriesItem.genre != null ? seriesItem.genre : "");
                        String plot = info.has("plot") && !info.get("plot").isJsonNull() ? info.get("plot").getAsString().trim() : (seriesItem.plot != null ? seriesItem.plot : "");
                        String releaseDate = info.has("releaseDate") && !info.get("releaseDate").isJsonNull() ? info.get("releaseDate").getAsString().trim() : (seriesItem.releaseDate != null ? seriesItem.releaseDate : "");
                        String rating = info.has("rating") && !info.get("rating").isJsonNull() ? info.get("rating").getAsString().trim() : (seriesItem.rating != null ? seriesItem.rating : "");

                        if (!cast.isEmpty()) {
                            seriesItem.cast = cast;
                        }
                        if (!director.isEmpty()) {
                            seriesItem.director = director;
                        }
                        seriesItem.genre = genre;
                        seriesItem.plot = plot;
                        seriesItem.releaseDate = releaseDate;
                        seriesItem.rating = rating;

                        bindDirectorHeaderButton(btnSeriesDirector, tvDirector, seriesItem.director, dialog, seriesItem);
                        if (tvMeta != null && (!genre.isEmpty() || !releaseDate.isEmpty())) {
                            tvMeta.setText((!releaseDate.isEmpty() ? releaseDate + " • " : "") + genre);
                        }
                        if ((seriesItem.director != null && !seriesItem.director.isEmpty()) || (seriesItem.cast != null && !seriesItem.cast.isEmpty())) {
                            populateActorChips(layoutActorsContainer, seriesItem.director, seriesItem.cast, dialog, seriesItem, firstActor);
                        }
                        enrichItemCreditsFromTmdb(seriesItem, dialog, btnSeriesDirector, tvDirector, layoutActorsContainer, firstActor);

                        final String fCast = cast;
                        final String fDirector = director;
                        final String fGenre = genre;
                        final String fPlot = plot;
                        final String fReleaseDate = releaseDate;
                        final String fRating = rating;
                        new Thread(() -> db.updateChannelMetadata(seriesItem.id, fCast, fDirector, fPlot, fGenre, fReleaseDate, fRating)).start();

                        JsonObject episodesObj = seriesDetails.has("episodes") && seriesDetails.get("episodes").isJsonObject()
                                ? seriesDetails.getAsJsonObject("episodes") : new JsonObject();

                        layoutSeasons.removeAllViews();
                        List<String> seasonKeys = new ArrayList<>(episodesObj.keySet());

                        if (seasonKeys.isEmpty()) {
                            tvPlot.setText("Aucun épisode disponible pour cette série.");
                            return;
                        }

                        final Button[] seasonButtons = new Button[seasonKeys.size()];
                        for (int s = 0; s < seasonKeys.size(); s++) {
                            final int sIdx = s;
                            final String seasonKey = seasonKeys.get(s);
                            Button btnSeason = new Button(MainActivity.this);
                            btnSeason.setText("Saison " + seasonKey);
                            btnSeason.setTextSize(11);
                            btnSeason.setTextColor(0xFFFFFFFF);
                            btnSeason.setBackgroundResource(R.drawable.bg_tab_selector);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(34));
                            lp.setMarginEnd(dpToPx(8));
                            btnSeason.setLayoutParams(lp);
                            btnSeason.setFocusable(true);
                            seasonButtons[s] = btnSeason;

                            btnSeason.setOnClickListener(v -> {
                                for (Button b : seasonButtons) if (b != null) b.setSelected(false);
                                btnSeason.setSelected(true);
                                loadEpisodesForSeason(episodesObj.getAsJsonArray(seasonKey), recyclerEpisodes, dialog, seriesItem.name, pl, rawId, snap);
                            });

                            layoutSeasons.addView(btnSeason);
                        }

                        // Select first season by default
                        if (seasonButtons[0] != null) {
                            seasonButtons[0].setSelected(true);
                            loadEpisodesForSeason(episodesObj.getAsJsonArray(seasonKeys.get(0)), recyclerEpisodes, dialog, seriesItem.name, pl, rawId, snap);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        Toast.makeText(MainActivity.this, "Erreur épisodes : " + error, Toast.LENGTH_SHORT).show();
                    }
                });
            }

            btnClose.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                if (suppressNextDialogDismissRestore) {
                    suppressNextDialogDismissRestore = false;
                    return;
                }
                restoreFocusSnapshot(snap);
            });
            dialog.show();

            if (dialog.getWindow() != null) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                int w = (int) (dm.widthPixels * 0.94f);
                int h = (int) (dm.heightPixels * 0.92f);
                dialog.getWindow().setLayout(w, h);
                dialog.getWindow().setGravity(Gravity.CENTER);
            }

            if (btnResume != null && btnResume.getVisibility() == View.VISIBLE) {
                btnResume.requestFocus();
            } else if (btnFav != null) {
                btnFav.requestFocus();
            }

        } catch (Throwable t) {
            Log.e(TAG, "Failed to show series detail dialog", t);
        }
    }

    private void loadEpisodesForSeason(JsonArray episodes, RecyclerView recycler, AlertDialog dialog, String seriesName, KeoDatabase.PlaylistItem pl, String seriesId, final FocusSnapshot snap) {
        if (episodes == null || episodes.size() == 0) return;

        final List<EpisodeItem> list = new ArrayList<>();
        final List<String> streamUrls = new ArrayList<>();
        final List<String> displayTitles = new ArrayList<>();

        String server = pl.serverUrl.trim().replaceAll("/+$", "");
        if (!server.startsWith("http://") && !server.startsWith("https://")) server = "http://" + server;
        String user = pl.username.trim();
        String pass = pl.password.trim();

        for (int i = 0; i < episodes.size(); i++) {
            if (!episodes.get(i).isJsonObject()) continue;
            JsonObject ep = episodes.get(i).getAsJsonObject();
            String epId = XtreamClient.getOptString(ep, "id", "");
            int epNum = XtreamClient.getOptInt(ep, "episode_num", i + 1);
            String epTitle = XtreamClient.getOptString(ep, "title", "Épisode " + epNum);
            String ext = XtreamClient.getOptString(ep, "container_extension", "mkv");
            if (ext.isEmpty()) ext = "mkv";

            JsonObject info = ep.has("info") && ep.get("info").isJsonObject() ? ep.getAsJsonObject("info") : new JsonObject();
            String plot = XtreamClient.getOptString(info, "plot", "");
            String duration = XtreamClient.getOptString(info, "duration", "");

            String streamUrl = server + "/series/" + user + "/" + pass + "/" + epId + "." + ext;
            streamUrls.add(streamUrl);
            displayTitles.add(seriesName + " - E" + epNum + " - " + epTitle);

            EpisodeItem item = new EpisodeItem();
            item.num = epNum;
            item.title = epTitle;
            item.plot = plot;
            item.duration = duration;
            item.url = streamUrl;
            list.add(item);
        }

        recycler.setAdapter(new EpisodesAdapter(list, streamUrls, displayTitles, seriesId, dialog, snap, (clickedItem, index) -> {
            prePlayerSnapshot = snap;
            suppressNextDialogDismissRestore = true;
            dialog.dismiss();
            PlayerActivity.pendingUrls = streamUrls;
            PlayerActivity.pendingTitles = displayTitles;
            PlayerActivity.pendingIndex = index;
            PlayerActivity.pendingIsLive = false;
            PlayerActivity.pendingSeriesId = seriesId;

            Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
            startActivity(intent);
        }));
    }

    private static class EpisodeItem {
        int num;
        String title;
        String plot;
        String duration;
        String url;
    }

    private interface OnEpisodeClickListener {
        void onEpisodeClick(EpisodeItem item, int index);
    }

    private class EpisodesAdapter extends RecyclerView.Adapter<EpisodesAdapter.ViewHolder> {
        private final List<EpisodeItem> episodes;
        private final List<String> streamUrls;
        private final List<String> displayTitles;
        private final String seriesId;
        private final AlertDialog parentDialog;
        private final FocusSnapshot parentSnap;
        private final OnEpisodeClickListener listener;

        EpisodesAdapter(List<EpisodeItem> episodes, List<String> streamUrls, List<String> displayTitles, String seriesId, AlertDialog parentDialog, FocusSnapshot parentSnap, OnEpisodeClickListener listener) {
            this.episodes = episodes;
            this.streamUrls = streamUrls;
            this.displayTitles = displayTitles;
            this.seriesId = seriesId;
            this.parentDialog = parentDialog;
            this.parentSnap = parentSnap;
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_series_episode, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            EpisodeItem item = episodes.get(position);
            holder.tvNum.setText("E" + item.num);
            holder.tvTitle.setText(item.title);
            holder.tvPlot.setText(item.plot != null && !item.plot.isEmpty() ? item.plot : "Épisode de la série.");

            long epSavedPos = getSavedPositionForUrl(item.url);
            if (epSavedPos > 15000L) {
                holder.tvDuration.setText((item.duration != null && !item.duration.isEmpty() ? item.duration + " • " : "") + "⏱ " + formatPlaybackTime(epSavedPos));
                holder.tvDuration.setTextColor(0xFF38BDF8);
            } else {
                holder.tvDuration.setText(item.duration != null && !item.duration.isEmpty() ? item.duration : "");
                holder.tvDuration.setTextColor(0xFF64748B);
            }

            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onEpisodeClick(item, pos);
                }
            });

            holder.itemView.setOnLongClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    long posMs = getSavedPositionForUrl(item.url);
                    if (posMs > 15000L) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(item.title)
                                .setMessage("Options de lecture de l'épisode :")
                                .setPositiveButton("↺ Recommencer du début", (d, which) -> {
                                    prePlayerSnapshot = parentSnap;
                                    suppressNextDialogDismissRestore = true;
                                    if (parentDialog != null) parentDialog.dismiss();
                                    PlayerActivity.pendingUrls = streamUrls;
                                    PlayerActivity.pendingTitles = displayTitles;
                                    PlayerActivity.pendingIndex = pos;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = seriesId;
                                    PlayerActivity.pendingForceRestart = true;
                                    Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
                                    startActivity(intent);
                                })
                                .setNegativeButton("▶ Reprendre (" + formatPlaybackTime(posMs) + ")", (d, which) -> {
                                    prePlayerSnapshot = parentSnap;
                                    suppressNextDialogDismissRestore = true;
                                    if (parentDialog != null) parentDialog.dismiss();
                                    PlayerActivity.pendingUrls = streamUrls;
                                    PlayerActivity.pendingTitles = displayTitles;
                                    PlayerActivity.pendingIndex = pos;
                                    PlayerActivity.pendingIsLive = false;
                                    PlayerActivity.pendingSeriesId = seriesId;
                                    Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
                                    startActivity(intent);
                                })
                                .setNeutralButton("Annuler", null)
                                .show();
                        return true;
                    }
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return episodes.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvNum, tvTitle, tvPlot, tvDuration;
            ViewHolder(View v) {
                super(v);
                tvNum = v.findViewById(R.id.tv_episode_num);
                tvTitle = v.findViewById(R.id.tv_episode_title);
                tvPlot = v.findViewById(R.id.tv_episode_plot);
                tvDuration = v.findViewById(R.id.tv_episode_duration);
            }
        }
    }

    // --- REPLAY & CATCHUP DIALOG ---
    private void showCatchupDialog(final KeoDatabase.ChannelItem ch) {
        if (ch == null || isFinishing() || isDestroyed()) return;
        // Strict guard: Replay is strictly for Linear TV, never for VOD or Series
        if ("vod".equals(ch.streamType) || "series".equals(ch.streamType)) return;

        final FocusSnapshot snap = captureCurrentFocusSnapshot();
        final KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(ch);
        if (pl == null || !"xtream".equalsIgnoreCase(pl.type) || pl.serverUrl == null || pl.serverUrl.isEmpty()) {
            Toast.makeText(this, "Le Replay est disponible uniquement sur les offres Xtream compatibles.", Toast.LENGTH_SHORT).show();
            return;
        }

        final String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : ch.id.replaceFirst("^.*xtream_(live|replay)_", "");

        Toast.makeText(this, "Chargement des programmes en Replay...", Toast.LENGTH_SHORT).show();
        xtreamClient.fetchCatchupPrograms(pl.serverUrl, pl.username, pl.password, streamId, 3, new XtreamClient.CatchupCallback() {
            @Override
            public void onSuccess(final List<XtreamClient.EpgProgram> pastPrograms) {
                if (isFinishing() || isDestroyed()) return;
                if (pastPrograms.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Aucun programme en Replay disponible pour cette chaîne.", Toast.LENGTH_LONG).show();
                    return;
                }

                // Default sort: newest programs first (descending by start time)
                Collections.sort(pastPrograms, (a, b) -> Long.compare(b.startMs, a.startMs));
                final boolean[] isDesc = new boolean[]{true};

                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                LinearLayout root = new LinearLayout(MainActivity.this);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(16));
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(0xFF0F172A);
                rootBg.setCornerRadius(dpToPx(16));
                rootBg.setStroke(dpToPx(1), 0xFF334155);
                root.setBackground(rootBg);

                // Header Layout (Title + Count Badge + Sort Toggle Button)
                LinearLayout header = new LinearLayout(MainActivity.this);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(MainActivity.this);
                tvTitle.setText("🔄 Replay : " + (ch.name != null ? ch.name : "Chaîne TV"));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView tvBadge = new TextView(MainActivity.this);
                tvBadge.setText(pastPrograms.size() + " émissions");
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
                tvBadge.setTextColor(0xFF38BDF8);
                tvBadge.setPadding(dpToPx(8), dpToPx(3), dpToPx(8), dpToPx(3));
                GradientDrawable countBg = new GradientDrawable();
                countBg.setColor(0xFF0C4A6E);
                countBg.setCornerRadius(dpToPx(12));
                countBg.setStroke(dpToPx(1), 0xFF0284C7);
                tvBadge.setBackground(countBg);
                header.addView(tvBadge);

                // Sort toggle button (newest first <-> oldest first)
                final TextView tvSortToggle = new TextView(MainActivity.this);
                tvSortToggle.setText("⇅ Plus récents");
                tvSortToggle.setTextSize(11f);
                tvSortToggle.setTypeface(Typeface.DEFAULT_BOLD);
                tvSortToggle.setTextColor(0xFF38BDF8);
                tvSortToggle.setPadding(dpToPx(10), dpToPx(3), dpToPx(10), dpToPx(3));
                tvSortToggle.setFocusable(true);
                tvSortToggle.setFocusableInTouchMode(true);
                GradientDrawable sortBg = new GradientDrawable();
                sortBg.setColor(0xFF1E293B);
                sortBg.setCornerRadius(dpToPx(12));
                sortBg.setStroke(dpToPx(1), 0xFF0284C7);
                tvSortToggle.setBackground(sortBg);

                LinearLayout.LayoutParams sortLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sortLp.setMarginStart(dpToPx(8));
                tvSortToggle.setLayoutParams(sortLp);

                tvSortToggle.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) tvSortToggle.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF0284C7);
                        d.setStroke(dpToPx(2), Color.WHITE);
                        tvSortToggle.setTextColor(Color.WHITE);
                        tvSortToggle.setScaleX(1.05f);
                        tvSortToggle.setScaleY(1.05f);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(dpToPx(1), 0xFF0284C7);
                        tvSortToggle.setTextColor(0xFF38BDF8);
                        tvSortToggle.setScaleX(1.0f);
                        tvSortToggle.setScaleY(1.0f);
                    }
                });

                header.addView(tvSortToggle);
                root.addView(header);

                TextView tvSub = new TextView(MainActivity.this);
                tvSub.setText("Sélectionnez une émission passée pour lancer le replay :");
                tvSub.setTextSize(12f);
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setPadding(0, dpToPx(4), 0, dpToPx(12));
                root.addView(tvSub);

                ScrollView sv = new ScrollView(MainActivity.this);
                final LinearLayout listContainer = new LinearLayout(MainActivity.this);
                listContainer.setOrientation(LinearLayout.VERTICAL);

                final AlertDialog dialog = builder.setView(root).create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                // Populate programs list
                populateCatchupCards(listContainer, pastPrograms, dialog, ch, pl, snap);

                tvSortToggle.setOnClickListener(v -> {
                    isDesc[0] = !isDesc[0];
                    Collections.reverse(pastPrograms);
                    tvSortToggle.setText(isDesc[0] ? "⇅ Plus récents" : "⇅ Plus anciens");
                    populateCatchupCards(listContainer, pastPrograms, dialog, ch, pl, snap);
                });
                tvSortToggle.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                        tvSortToggle.performClick();
                        return true;
                    }
                    return false;
                });

                sv.addView(listContainer);
                LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
                svLp.height = Math.min(pastPrograms.size() * dpToPx(75) + dpToPx(20), dpToPx(380));
                root.addView(sv, svLp);

                TextView btnClose = new TextView(MainActivity.this);
                btnClose.setText("Fermer");
                btnClose.setTextSize(13f);
                btnClose.setTypeface(Typeface.DEFAULT_BOLD);
                btnClose.setTextColor(0xFF94A3B8);
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
                btnClose.setFocusable(true);
                GradientDrawable closeBg = new GradientDrawable();
                closeBg.setColor(0xFF1E293B);
                closeBg.setCornerRadius(dpToPx(8));
                btnClose.setBackground(closeBg);
                btnClose.setOnClickListener(v -> dialog.dismiss());
                btnClose.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) btnClose.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF334155);
                        d.setStroke(dpToPx(2), Color.WHITE);
                        btnClose.setTextColor(Color.WHITE);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(0, Color.TRANSPARENT);
                        btnClose.setTextColor(0xFF94A3B8);
                    }
                });
                LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                closeLp.topMargin = dpToPx(8);
                root.addView(btnClose, closeLp);

                dialog.setOnDismissListener(d -> {
                    if (suppressNextDialogDismissRestore) {
                        suppressNextDialogDismissRestore = false;
                        return;
                    }
                    restoreFocusSnapshot(snap);
                });
                dialog.show();
                if (listContainer.getChildCount() > 0) {
                    listContainer.getChildAt(0).requestFocus();
                } else {
                    btnClose.requestFocus();
                }
            }

            @Override
            public void onError(String error) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(MainActivity.this, "Erreur Replay : " + error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void populateCatchupCards(LinearLayout listContainer, List<XtreamClient.EpgProgram> pastPrograms, AlertDialog dialog, KeoDatabase.ChannelItem ch, KeoDatabase.PlaylistItem pl, final FocusSnapshot snap) {
        listContainer.removeAllViews();
        for (int i = 0; i < pastPrograms.size(); i++) {
            final XtreamClient.EpgProgram prog = pastPrograms.get(i);

            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, dpToPx(4), 0, dpToPx(4));
            card.setLayoutParams(cardLp);

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(0xFF1E293B);
            cardBg.setCornerRadius(dpToPx(10));
            cardBg.setStroke(dpToPx(1), 0xFF334155);
            card.setBackground(cardBg);

            // Row 1: Day Badge + Time & Duration + Play Pill
            LinearLayout metaRow = new LinearLayout(MainActivity.this);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvDay = new TextView(MainActivity.this);
            tvDay.setText(prog.getFormattedDayLabel());
            tvDay.setTextSize(11f);
            tvDay.setTypeface(Typeface.DEFAULT_BOLD);
            tvDay.setTextColor(0xFF38BDF8);
            tvDay.setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2));
            GradientDrawable dayBg = new GradientDrawable();
            dayBg.setColor(0xFF0F2B48);
            dayBg.setCornerRadius(dpToPx(6));
            tvDay.setBackground(dayBg);
            metaRow.addView(tvDay);

            TextView tvTime = new TextView(MainActivity.this);
            tvTime.setText("  " + prog.getFormattedTimeWithDuration());
            tvTime.setTextSize(12f);
            tvTime.setTextColor(0xFF94A3B8);
            tvTime.setTypeface(Typeface.MONOSPACE);
            metaRow.addView(tvTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView tvPlay = new TextView(MainActivity.this);
            tvPlay.setText("▶ Voir");
            tvPlay.setTextSize(11f);
            tvPlay.setTypeface(Typeface.DEFAULT_BOLD);
            tvPlay.setTextColor(Color.WHITE);
            tvPlay.setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
            GradientDrawable playBg = new GradientDrawable();
            playBg.setColor(0xFF0284C7);
            playBg.setCornerRadius(dpToPx(8));
            tvPlay.setBackground(playBg);
            metaRow.addView(tvPlay);

            card.addView(metaRow);

            // Row 2: Title
            TextView tvProgTitle = new TextView(MainActivity.this);
            tvProgTitle.setText(prog.title != null ? prog.title : "Émission");
            tvProgTitle.setTextSize(14f);
            tvProgTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvProgTitle.setTextColor(Color.WHITE);
            tvProgTitle.setPadding(0, dpToPx(6), 0, 0);
            card.addView(tvProgTitle);

            // Row 3: Description (if available)
            if (prog.desc != null && !prog.desc.trim().isEmpty()) {
                TextView tvProgDesc = new TextView(MainActivity.this);
                tvProgDesc.setText(prog.desc.trim());
                tvProgDesc.setTextSize(11f);
                tvProgDesc.setTextColor(0xFF64748B);
                tvProgDesc.setMaxLines(2);
                tvProgDesc.setEllipsize(TextUtils.TruncateAt.END);
                tvProgDesc.setPadding(0, dpToPx(2), 0, 0);
                card.addView(tvProgDesc);
            }

            // Focus and click handling
            card.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = (GradientDrawable) card.getBackground();
                if (hasFocus) {
                    d.setColor(0xFF0369A1);
                    d.setStroke(dpToPx(2), Color.WHITE);
                    card.setScaleX(1.02f);
                    card.setScaleY(1.02f);
                } else {
                    d.setColor(0xFF1E293B);
                    d.setStroke(dpToPx(1), 0xFF334155);
                    card.setScaleX(1.0f);
                    card.setScaleY(1.0f);
                }
            });

            card.setOnClickListener(v -> {
                prePlayerSnapshot = snap;
                suppressNextDialogDismissRestore = true;
                dialog.dismiss();
                playCatchupStream(ch, prog, pl);
            });

            card.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                    card.performClick();
                    return true;
                }
                return false;
            });

            listContainer.addView(card);
        }
    }

    private void playCatchupStream(KeoDatabase.ChannelItem ch, XtreamClient.EpgProgram prog, KeoDatabase.PlaylistItem pl) {
        try {
            if (prePlayerSnapshot == null) {
                prePlayerSnapshot = captureCurrentFocusSnapshot();
            }
            String server = pl.serverUrl.trim().replaceAll("/+$", "");
            if (!server.startsWith("http://") && !server.startsWith("https://")) server = "http://" + server;
            String user = pl.username.trim();
            String pass = pl.password.trim();

            // Extract clean numeric streamId
            String cleanId = ch.streamId != null && !ch.streamId.isEmpty() ? ch.streamId : "";
            if (cleanId.isEmpty() && ch.id != null) {
                cleanId = ch.id.replaceAll("^.*_", "");
            }
            if (cleanId.isEmpty() && ch.streamUrl != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)(?:\\.[a-zA-Z0-9]+)?(?:\\?|$)").matcher(ch.streamUrl);
                if (m.find()) cleanId = m.group(1);
            }

            // Duration in minutes
            long durationMins = (prog.stopMs - prog.startMs) / (60 * 1000);
            if (durationMins <= 0) durationMins = 60;
            long startSec = prog.startMs / 1000L;
            long stopSec = prog.stopMs / 1000L;

            // Formats for start date:
            // 1. Raw start from server EPG (exact server clock without timezone offset issues!)
            String rawStart = "";
            if (prog.start != null && prog.start.length() >= 16) {
                rawStart = prog.start.substring(0, 10) + ":" + prog.start.substring(11, 13) + "-" + prog.start.substring(14, 16);
            }

            // 2. Local device clock format
            SimpleDateFormat sdfLocal = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
            String localFormatted = sdfLocal.format(new Date(prog.startMs));

            // 3. UTC clock format
            SimpleDateFormat sdfUtc = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US);
            sdfUtc.setTimeZone(TimeZone.getTimeZone("UTC"));
            String utcFormatted = sdfUtc.format(new Date(prog.startMs));

            String encUser = URLEncoder.encode(user, "UTF-8");
            String encPass = URLEncoder.encode(pass, "UTF-8");

            List<String> urls = new ArrayList<>();
            List<String> titles = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();

            java.util.List<String> timeFormats = new ArrayList<>();
            if (!rawStart.isEmpty()) timeFormats.add(rawStart);
            if (!timeFormats.contains(localFormatted)) timeFormats.add(localFormatted);
            if (!timeFormats.contains(utcFormatted)) timeFormats.add(utcFormatted);

            for (String tf : timeFormats) {
                String tfDash = tf.replace(":", "-");
                // Standard TS format (Raw credentials)
                String u1 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tf + "/" + cleanId + ".ts";
                if (seen.add(u1)) urls.add(u1);

                // Standard HLS format
                String u2 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tf + "/" + cleanId + ".m3u8";
                if (seen.add(u2)) urls.add(u2);

                // Streaming PHP timeshift endpoint
                String u3 = server + "/streaming/timeshift.php?username=" + user + "&password=" + pass + "&stream=" + cleanId + "&start=" + tf + "&duration=" + durationMins;
                if (seen.add(u3)) urls.add(u3);

                // Encoded credentials variant
                String u4 = server + "/timeshift/" + encUser + "/" + encPass + "/" + durationMins + "/" + tf + "/" + cleanId + ".ts";
                if (seen.add(u4)) urls.add(u4);

                // Dash separator variant
                String u5 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + tfDash + "/" + cleanId + ".ts";
                if (seen.add(u5)) urls.add(u5);
            }

            // Unix timestamp epoch formats (XUI.one, ZapX)
            String uEpochTs = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + startSec + "/" + cleanId + ".ts";
            if (seen.add(uEpochTs)) urls.add(uEpochTs);

            String uEpochM3u8 = server + "/timeshift/" + user + "/" + pass + "/" + durationMins + "/" + startSec + "/" + cleanId + ".m3u8";
            if (seen.add(uEpochM3u8)) urls.add(uEpochM3u8);

            // Flussonic / XC HLS catchup format (m3u8 with utc/lutc parameters)
            String uFlussonic = server + "/live/" + user + "/" + pass + "/" + cleanId + ".m3u8?utc=" + startSec + "&lutc=" + stopSec;
            if (seen.add(uFlussonic)) urls.add(uFlussonic);

            // Root timeshift.php fallback
            String uRootPhp = server + "/timeshift.php?username=" + user + "&password=" + pass + "&stream=" + cleanId + "&start=" + localFormatted + "&duration=" + durationMins;
            if (seen.add(uRootPhp)) urls.add(uRootPhp);

            // Re-order candidate URLs to prioritize previously successful replay format
            try {
                String preferredType = getSharedPreferences("keotv_player", Context.MODE_PRIVATE).getString("working_replay_type", "");
                if (preferredType != null && !preferredType.isEmpty()) {
                    List<String> prioritized = new ArrayList<>();
                    List<String> others = new ArrayList<>();
                    for (String u : urls) {
                        if (PlayerActivity.getReplayUrlType(u).equals(preferredType)) {
                            prioritized.add(u);
                        } else {
                            others.add(u);
                        }
                    }
                    if (!prioritized.isEmpty()) {
                        urls.clear();
                        urls.addAll(prioritized);
                        urls.addAll(others);
                    }
                }
            } catch (Exception ignored) {}

            for (int u = 0; u < urls.size(); u++) {
                titles.add("[Replay] " + ch.name + " - " + prog.title);
            }

            PlayerActivity.pendingUrls = urls;
            PlayerActivity.pendingTitles = titles;
            PlayerActivity.pendingIndex = 0;
            PlayerActivity.pendingIsLive = false;
            PlayerActivity.pendingSingleStreamMode = true;
            PlayerActivity.pendingCurrentProgramTitle = prog.title;
            PlayerActivity.pendingCurrentProgramDesc = prog.desc;
            PlayerActivity.pendingCurrentProgramTime = prog.getFormattedTime();

            Intent intent = new Intent(this, PlayerActivity.class);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Erreur lecture Replay : " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // --- FUTURE EPG GUIDE DIALOG ---
    private void showFutureEpgDialog(final KeoDatabase.ChannelItem ch) {
        if (ch == null || isFinishing() || isDestroyed()) return;
        if ("vod".equals(ch.streamType) || "series".equals(ch.streamType)) return;

        final FocusSnapshot snap = captureCurrentFocusSnapshot();
        final KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(ch);
        if (pl == null) {
            Toast.makeText(this, "Compte non configuré", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean isM3u = "m3u".equalsIgnoreCase(pl.type);
        if (isM3u) {
            if (pl.epgUrl == null || pl.epgUrl.trim().isEmpty() || ch.epgChannelId == null || ch.epgChannelId.trim().isEmpty()) {
                Toast.makeText(this, "Aucun guide XMLTV configuré pour cette chaîne M3U.", Toast.LENGTH_SHORT).show();
                return;
            }
        } else if (pl.serverUrl == null || pl.serverUrl.isEmpty()) {
            Toast.makeText(this, "Compte non configuré", Toast.LENGTH_SHORT).show();
            return;
        }

        final String streamId = (ch.streamId != null && !ch.streamId.isEmpty())
                ? ch.streamId
                : ch.id.replaceFirst("^.*xtream_(live|replay)_", "");

        Toast.makeText(this, "Chargement du guide TV...", Toast.LENGTH_SHORT).show();
        XtreamClient.EpgCallback futureEpgCb = new XtreamClient.EpgCallback() {
            @Override
            public void onSuccess(List<XtreamClient.EpgProgram> programs, XtreamClient.EpgProgram current, XtreamClient.EpgProgram next) {
                if (isFinishing() || isDestroyed()) return;

                long nowMs = System.currentTimeMillis();
                final List<XtreamClient.EpgProgram> futureList = new ArrayList<>();
                for (XtreamClient.EpgProgram p : programs) {
                    if (p.stopMs > nowMs) {
                        futureList.add(p);
                    }
                }

                if (futureList.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Aucun programme futur disponible pour " + ch.name, Toast.LENGTH_SHORT).show();
                    return;
                }

                // Sort chronological
                Collections.sort(futureList, (a, b) -> Long.compare(a.startMs, b.startMs));

                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                LinearLayout root = new LinearLayout(MainActivity.this);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(16));
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(0xFF0F172A);
                rootBg.setCornerRadius(dpToPx(16));
                rootBg.setStroke(dpToPx(1), 0xFF334155);
                root.setBackground(rootBg);

                // Header
                LinearLayout header = new LinearLayout(MainActivity.this);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(MainActivity.this);
                tvTitle.setText("📅 Guide TV : " + (ch.name != null ? ch.name : "Chaîne TV"));
                tvTitle.setTextSize(16.5f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setTextColor(Color.WHITE);
                header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView tvBadge = new TextView(MainActivity.this);
                tvBadge.setText(futureList.size() + " émissions à venir");
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
                tvBadge.setTextColor(0xFF38BDF8);
                tvBadge.setPadding(dpToPx(8), dpToPx(3), dpToPx(8), dpToPx(3));
                GradientDrawable countBg = new GradientDrawable();
                countBg.setColor(0xFF0C4A6E);
                countBg.setCornerRadius(dpToPx(12));
                countBg.setStroke(dpToPx(1), 0xFF0284C7);
                tvBadge.setBackground(countBg);
                header.addView(tvBadge);

                root.addView(header);

                TextView tvSub = new TextView(MainActivity.this);
                tvSub.setText("Programmes en cours et à suivre sur cette chaîne :");
                tvSub.setTextSize(12f);
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setPadding(0, dpToPx(4), 0, dpToPx(12));
                root.addView(tvSub);

                ScrollView sv = new ScrollView(MainActivity.this);
                LinearLayout listContainer = new LinearLayout(MainActivity.this);
                listContainer.setOrientation(LinearLayout.VERTICAL);

                final AlertDialog dialog = builder.setView(root).create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                for (int i = 0; i < futureList.size(); i++) {
                    final XtreamClient.EpgProgram prog = futureList.get(i);
                    final boolean isCurrentlyLive = prog.startMs <= nowMs && prog.stopMs > nowMs;

                    LinearLayout card = new LinearLayout(MainActivity.this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));
                    card.setFocusable(true);
                    card.setFocusableInTouchMode(true);

                    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cardLp.setMargins(0, dpToPx(4), 0, dpToPx(4));
                    card.setLayoutParams(cardLp);

                    GradientDrawable cardBg = new GradientDrawable();
                    cardBg.setColor(isCurrentlyLive ? 0xFF0F2B48 : 0xFF1E293B);
                    cardBg.setCornerRadius(dpToPx(10));
                    cardBg.setStroke(dpToPx(1), isCurrentlyLive ? 0xFF0284C7 : 0xFF334155);
                    card.setBackground(cardBg);

                    // Row 1: Day badge + Time
                    LinearLayout metaRow = new LinearLayout(MainActivity.this);
                    metaRow.setOrientation(LinearLayout.HORIZONTAL);
                    metaRow.setGravity(Gravity.CENTER_VERTICAL);

                    TextView tvDay = new TextView(MainActivity.this);
                    tvDay.setText(isCurrentlyLive ? "🔴 EN DIRECT" : prog.getFormattedDayLabel());
                    tvDay.setTextSize(11f);
                    tvDay.setTypeface(Typeface.DEFAULT_BOLD);
                    tvDay.setTextColor(isCurrentlyLive ? 0xFFF43F5E : 0xFF38BDF8);
                    tvDay.setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2));
                    GradientDrawable dayBg = new GradientDrawable();
                    dayBg.setColor(isCurrentlyLive ? 0xFF4C0519 : 0xFF0F2B48);
                    dayBg.setCornerRadius(dpToPx(6));
                    tvDay.setBackground(dayBg);
                    metaRow.addView(tvDay);

                    TextView tvTime = new TextView(MainActivity.this);
                    tvTime.setText("  " + prog.getFormattedTimeWithDuration());
                    tvTime.setTextSize(12f);
                    tvTime.setTextColor(0xFF94A3B8);
                    tvTime.setTypeface(Typeface.MONOSPACE);
                    metaRow.addView(tvTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                    if (isCurrentlyLive) {
                        TextView tvLiveBtn = new TextView(MainActivity.this);
                        tvLiveBtn.setText("▶ Regarder");
                        tvLiveBtn.setTextSize(11f);
                        tvLiveBtn.setTypeface(Typeface.DEFAULT_BOLD);
                        tvLiveBtn.setTextColor(Color.WHITE);
                        tvLiveBtn.setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
                        GradientDrawable playBg = new GradientDrawable();
                        playBg.setColor(0xFF0284C7);
                        playBg.setCornerRadius(dpToPx(8));
                        tvLiveBtn.setBackground(playBg);
                        metaRow.addView(tvLiveBtn);
                    }

                    card.addView(metaRow);

                    // Row 2: Title
                    TextView tvProgTitle = new TextView(MainActivity.this);
                    tvProgTitle.setText(prog.title != null ? prog.title : "Émission");
                    tvProgTitle.setTextSize(14f);
                    tvProgTitle.setTypeface(Typeface.DEFAULT_BOLD);
                    tvProgTitle.setTextColor(Color.WHITE);
                    tvProgTitle.setPadding(0, dpToPx(6), 0, 0);
                    card.addView(tvProgTitle);

                    // Row 3: Description
                    if (prog.desc != null && !prog.desc.trim().isEmpty()) {
                        TextView tvProgDesc = new TextView(MainActivity.this);
                        tvProgDesc.setText(prog.desc.trim());
                        tvProgDesc.setTextSize(11f);
                        tvProgDesc.setTextColor(0xFF64748B);
                        tvProgDesc.setMaxLines(2);
                        tvProgDesc.setEllipsize(TextUtils.TruncateAt.END);
                        tvProgDesc.setPadding(0, dpToPx(2), 0, 0);
                        card.addView(tvProgDesc);
                    }

                    card.setOnFocusChangeListener((v, hasFocus) -> {
                        GradientDrawable d = (GradientDrawable) card.getBackground();
                        if (hasFocus) {
                            d.setColor(0xFF0369A1);
                            d.setStroke(dpToPx(2), Color.WHITE);
                            card.setScaleX(1.02f);
                            card.setScaleY(1.02f);
                        } else {
                            d.setColor(isCurrentlyLive ? 0xFF0F2B48 : 0xFF1E293B);
                            d.setStroke(dpToPx(1), isCurrentlyLive ? 0xFF0284C7 : 0xFF334155);
                            card.setScaleX(1.0f);
                            card.setScaleY(1.0f);
                        }
                    });

                    if (isCurrentlyLive) {
                        card.setOnClickListener(v -> {
                            prePlayerSnapshot = snap;
                            suppressNextDialogDismissRestore = true;
                            dialog.dismiss();
                            launchPlayerFullscreen();
                        });
                        card.setOnKeyListener((v, keyCode, event) -> {
                            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                                card.performClick();
                                return true;
                            }
                            return false;
                        });
                    }

                    listContainer.addView(card);
                }

                sv.addView(listContainer);
                LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
                svLp.height = Math.min(futureList.size() * dpToPx(75) + dpToPx(20), dpToPx(380));
                root.addView(sv, svLp);

                TextView btnClose = new TextView(MainActivity.this);
                btnClose.setText("Fermer");
                btnClose.setTextSize(13f);
                btnClose.setTypeface(Typeface.DEFAULT_BOLD);
                btnClose.setTextColor(0xFF94A3B8);
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
                btnClose.setFocusable(true);
                GradientDrawable closeBg = new GradientDrawable();
                closeBg.setColor(0xFF1E293B);
                closeBg.setCornerRadius(dpToPx(8));
                btnClose.setBackground(closeBg);
                btnClose.setOnClickListener(v -> dialog.dismiss());
                btnClose.setOnFocusChangeListener((v, hasFocus) -> {
                    GradientDrawable d = (GradientDrawable) btnClose.getBackground();
                    if (hasFocus) {
                        d.setColor(0xFF334155);
                        d.setStroke(dpToPx(2), Color.WHITE);
                        btnClose.setTextColor(Color.WHITE);
                    } else {
                        d.setColor(0xFF1E293B);
                        d.setStroke(0, Color.TRANSPARENT);
                        btnClose.setTextColor(0xFF94A3B8);
                    }
                });
                LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                closeLp.topMargin = dpToPx(8);
                root.addView(btnClose, closeLp);

                dialog.setOnDismissListener(d -> {
                    if (suppressNextDialogDismissRestore) {
                        suppressNextDialogDismissRestore = false;
                        return;
                    }
                    restoreFocusSnapshot(snap);
                });
                dialog.show();
                if (listContainer.getChildCount() > 0) {
                    listContainer.getChildAt(0).requestFocus();
                } else {
                    btnClose.requestFocus();
                }
            }

            @Override
            public void onError(String error) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(MainActivity.this, "Erreur Guide TV : " + error, Toast.LENGTH_SHORT).show();
            }
        };
        if (isM3u) {
            M3uClient.fetchXmltvTimeline(pl.epgUrl, ch.epgChannelId, futureEpgCb);
        } else {
            xtreamClient.fetchShortEpg(pl.serverUrl, pl.username, pl.password, streamId, 15, futureEpgCb);
        }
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
            Log.e(TAG, "Auto-sync check failed", t);
        }
    }

    private void triggerSync() {
        List<KeoDatabase.PlaylistItem> enabled = db.getEnabledPlaylists();
        if (enabled.isEmpty()) {
            List<KeoDatabase.PlaylistItem> all = db.getAllPlaylists();
            if (all.isEmpty()) {
                Toast.makeText(this, "Veuillez d'abord ajouter une offre IPTV", Toast.LENGTH_LONG).show();
                showPlaylistsManagerDialog();
            } else {
                Toast.makeText(this, "Toutes vos offres sont actuellement désactivées", Toast.LENGTH_LONG).show();
                showPlaylistsManagerDialog();
            }
            return;
        }

        if (enabled.size() == 1) {
            triggerSyncSingle(enabled.get(0));
            return;
        }

        tvStatusBadge.setText("🔄 Synchro (" + enabled.size() + " offres)...");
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
                        tvStatusBadge.setText("❌ Erreur");
                        tvStatusBadge.setBackgroundColor(0xFF4C0519);
                        if (!isFinishing() && !isDestroyed()) {
                            showTlsTrustDialog(firstTlsError, MainActivity.this::triggerSync);
                        }
                        return;
                    }
                    if (errors.isEmpty()) {
                        tvStatusBadge.setText("✅ Prêt (" + totalLive + " TV, " + totalVod + " films, " + totalSeries + " séries)");
                        tvStatusBadge.setBackgroundColor(0xFF132E27);
                    } else if (succeededCount > 0) {
                        tvStatusBadge.setText("⚠️ Partiel (" + succeededCount + "/" + enabled.size() + " offres)");
                        tvStatusBadge.setBackgroundColor(0xFF78350F);
                    } else {
                        tvStatusBadge.setText("❌ Erreur");
                        tvStatusBadge.setBackgroundColor(0xFF4C0519);
                    }
                    if (db != null) db.applyPendingCloudState();
                    refreshPlaylistCacheAndPills();
                    loadLocalData();
                    if (db != null) db.warmUpSearchIndexAsync();
                    if (errors.isEmpty()) {
                        Toast.makeText(MainActivity.this, "✅ " + succeededCount + " offres synchronisées !", Toast.LENGTH_LONG).show();
                    } else if (!isFinishing() && !isDestroyed()) {
                        StringBuilder sb = new StringBuilder();
                        for (String e : errors) sb.append("• ").append(e).append("\n");
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("⚠️ Rapport de synchronisation")
                                .setMessage(sb.toString().trim() + "\n\nLes autres offres restent utilisables normalement.")
                                .setPositiveButton("Fermer", null)
                                .show();
                    }
                });
            }
        });
    }

    private void triggerSyncSingle(final KeoDatabase.PlaylistItem pl) {
        if (pl == null) return;
        final String label = (pl.name != null && !pl.name.isEmpty()) ? pl.name : "Offre IPTV";
        tvStatusBadge.setText("🔄 Synchro " + label + "...");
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
                        tvStatusBadge.setText("✅ Prêt (" + liveCount + " chaînes, " + vodCount + " films, " + seriesCount + " séries)");
                        tvStatusBadge.setBackgroundColor(0xFF132E27);
                    } else {
                        tvStatusBadge.setText("⚠️ Partiel (" + liveCount + " chaînes, " + vodCount + " films, " + seriesCount + " séries)");
                        tvStatusBadge.setBackgroundColor(0xFF78350F);
                    }
                    if (db != null) db.applyPendingCloudState();
                    refreshPlaylistCacheAndPills();
                    loadLocalData();
                    if (db != null) db.warmUpSearchIndexAsync();
                    if (warning == null) {
                        Toast.makeText(MainActivity.this, "Synchronisation terminée (« " + label + " ») !", Toast.LENGTH_LONG).show();
                    } else if (!isFinishing() && !isDestroyed()) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("⚠️ Synchronisation incomplète")
                                .setMessage(warning + "\n\nLes données précédentes sont conservées.")
                                .setPositiveButton("Fermer", null)
                                .show();
                    }
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    tvStatusBadge.setText("❌ Erreur");
                    tvStatusBadge.setBackgroundColor(0xFF4C0519);

                    if (isFinishing() || isDestroyed()) return;
                    if (error != null && error.startsWith(XtreamClient.TLS_ERROR_PREFIX)) {
                        showTlsTrustDialog(error, () -> triggerSyncSingle(pl));
                        return;
                    }
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("⚠️ Erreur de synchronisation (« " + label + " »)")
                            .setMessage("Impossible de synchroniser avec le serveur IPTV :\n\n" + error + "\n\n💡 Vérifiez votre connexion ou les paramètres de l'offre.")
                            .setPositiveButton("Fermer", null)
                            .setNeutralButton("Gérer mes offres", (dialog, which) -> showPlaylistsManagerDialog())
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
                .setTitle("🔒 Certificat de sécurité non reconnu")
                .setMessage("Le serveur « " + host + " » présente un certificat HTTPS invalide, expiré ou auto-signé.\n\n"
                        + "Si vous faites confiance à votre fournisseur IPTV, vous pouvez autoriser ce serveur uniquement. "
                        + "Sur un réseau non sûr (Wi-Fi public), quelqu'un pourrait alors intercepter vos identifiants IPTV."
                        + (detail.isEmpty() ? "" : "\n\nDétail technique : " + detail))
                .setPositiveButton("Faire confiance à ce serveur", (d, w) -> {
                    TlsTrust.trust(MainActivity.this, host);
                    Toast.makeText(MainActivity.this, "Serveur approuvé : " + host, Toast.LENGTH_SHORT).show();
                    if (retryAction != null) retryAction.run();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void updateHeaderPlaylistInfo(KeoDatabase.PlaylistItem pl) {
        if (tvHeaderSyncInfo == null) return;
        List<KeoDatabase.PlaylistItem> enabled = db != null ? db.getEnabledPlaylists() : Collections.emptyList();
        if (enabled.size() >= 2) {
            tvHeaderSyncInfo.setText("📡 " + enabled.size() + " offres actives");
        } else if (pl != null) {
            String exp = (pl.expDate != null && !pl.expDate.isEmpty()) ? " • Exp: " + pl.expDate : "";
            String sub = "m3u".equalsIgnoreCase(pl.type) ? "M3U" : (pl.username != null ? pl.username : "");
            tvHeaderSyncInfo.setText(pl.name + (sub.isEmpty() ? "" : " (" + sub + ")") + exp);
        } else {
            tvHeaderSyncInfo.setText("Aucune offre configurée");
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

    private void refreshPlaylistCacheAndPills() {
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
            tv.setText(isAll ? ("🌐 Toutes (" + enabled.size() + ")") : pl.name);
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
    private long lastSilentSyncMs = 0L;

    private void showCloudSyncDialog() {
        showCloudSyncDialog(-1);
    }

    private void showCloudSyncDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        try {
            final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
            final SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
            final String lastUser = prefs.getString("cloud_username", "");
            final boolean hasSession = CloudSyncManager.hasActiveSession(this);

            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(36, 24, 36, 24);

            TextView tvInfo = new TextView(this);
            String infoText = hasSession
                    ? "Session Cloud active pour : " + lastUser + "\n\nVous pouvez restaurer ou sauvegarder directement, ou saisir vos identifiants pour changer de compte."
                    : "Synchronisez vos abonnements Xtream, favoris, bouquets/chaînes masqués, positions VOD et réglages avec votre compte personnel Supabase Auth.";
            tvInfo.setText(infoText);
            tvInfo.setTextColor(0xFFCBD5E1);
            tvInfo.setTextSize(12);
            tvInfo.setPadding(0, 0, 0, 16);
            layout.addView(tvInfo);

            final EditText etUser = new EditText(this);
            etUser.setHint("Adresse email");
            etUser.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            etUser.setText(lastUser);
            etUser.setTextColor(0xFFFFFFFF);
            etUser.setHintTextColor(0xFF94A3B8);
            etUser.setTextSize(13);
            layout.addView(etUser);

            final EditText etPass = new EditText(this);
            etPass.setHint(hasSession ? "Mot de passe (laisser vide si déjà connecté)" : "Mot de passe (min. 6 caractères)");
            etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etPass.setTextColor(0xFFFFFFFF);
            etPass.setHintTextColor(0xFF94A3B8);
            etPass.setTextSize(13);
            layout.addView(etPass);

            final Button btnSignUp = new Button(this);
            btnSignUp.setText("➕ Créer un compte Cloud");
            btnSignUp.setTextColor(0xFFFFFFFF);
            btnSignUp.setBackgroundColor(0xFF1E293B);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btnLp.topMargin = dpToPx(12);
            btnSignUp.setLayoutParams(btnLp);
            layout.addView(btnSignUp);

            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("☁️ Synchronisation Cloud Sécurisée")
                    .setView(layout)
                    .setPositiveButton("☁️ Connexion & Restaurer", (d, which) -> {
                        String ident = etUser.getText().toString().trim();
                        String pass = etPass.getText().toString().trim();

                        if (!pass.isEmpty()) {
                            if (ident.isEmpty() || !ident.contains("@")) {
                                Toast.makeText(MainActivity.this, "Veuillez entrer une adresse email valide", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            pullAccountsFromCloud(ident, pass);
                        } else if (hasSession) {
                            pullAccountsFromCloud(lastUser, "");
                        } else {
                            Toast.makeText(MainActivity.this, "Veuillez saisir votre email et votre mot de passe", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNeutralButton("⬆️ Sauvegarder vers Cloud", (d, which) -> {
                        final String ident = etUser.getText().toString().trim();
                        final String pass = etPass.getText().toString().trim();
                        if (!pass.isEmpty()) {
                            if (ident.isEmpty() || !ident.contains("@")) {
                                Toast.makeText(MainActivity.this, "Veuillez entrer une adresse email valide", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            Toast.makeText(MainActivity.this, "Connexion et sauvegarde Cloud...", Toast.LENGTH_SHORT).show();
                            CloudSyncManager.runAsync(() -> {
                                String[] authRes = CloudSyncManager.authenticate(MainActivity.this, ident, pass, false);
                                if (authRes[0] == null) {
                                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "❌ Connexion échouée : " + authRes[2], Toast.LENGTH_LONG).show());
                                    return;
                                }
                                pushAccountsToCloud(true);
                            });
                        } else if (hasSession) {
                            Toast.makeText(MainActivity.this, "Envoi de la sauvegarde Cloud...", Toast.LENGTH_SHORT).show();
                            pushAccountsToCloud(true);
                        } else {
                            Toast.makeText(MainActivity.this, "Connectez-vous ou créez un compte Cloud d'abord.", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Annuler", null)
                    .create();

            btnSignUp.setOnClickListener(v -> {
                String ident = etUser.getText().toString().trim();
                String pass = etPass.getText().toString().trim();
                if (ident.isEmpty() || !ident.contains("@")) {
                    Toast.makeText(MainActivity.this, "Veuillez entrer une adresse email valide", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (pass.length() < 6) {
                    Toast.makeText(MainActivity.this, "Le mot de passe doit comporter au moins 6 caractères", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                signUpAndSyncCloud(ident, pass);
            });

            dialog.setOnDismissListener(d -> {
                if (returnToSettingsIndex >= 0) {
                    showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show cloud sync dialog", t);
        }
    }

    private void signUpAndSyncCloud(final String email, final String password) {
        if (tvStatusBadge != null) tvStatusBadge.setText("⏳ Création compte...");
        Toast.makeText(this, "Création du compte Cloud pour '" + email + "'...", Toast.LENGTH_SHORT).show();
        CloudSyncManager.runAsync(() -> {
            String[] authRes = CloudSyncManager.authenticate(MainActivity.this, email, password, true);
            if ("CONFIRM_EMAIL".equals(authRes[2])) {
                runOnUiThread(() -> {
                    if (tvStatusBadge != null) tvStatusBadge.setText("📧 Confirmer email");
                    Toast.makeText(MainActivity.this, "Compte créé ! Vérifiez votre boîte mail pour confirmer puis reconnectez-vous.", Toast.LENGTH_LONG).show();
                });
                return;
            }
            if (authRes[0] == null) {
                final String errMsg = authRes[2];
                runOnUiThread(() -> {
                    if (tvStatusBadge != null) tvStatusBadge.setText("❌ Erreur");
                    Toast.makeText(MainActivity.this, "❌ Création impossible : " + errMsg, Toast.LENGTH_LONG).show();
                });
                return;
            }
            runOnUiThread(() -> {
                if (tvHeaderSyncInfo != null) {
                    tvHeaderSyncInfo.setText("☁️ " + email.trim().toLowerCase());
                }
                Toast.makeText(MainActivity.this, "✅ Compte Cloud créé ! Sauvegarde en cours...", Toast.LENGTH_SHORT).show();
            });
            pushAccountsToCloud(true);
        });
    }

    static List<String> parseIdListFromJson(JsonObject userObj, String field) {
        return CloudSyncManager.parseIdListFromJson(userObj, field);
    }

    static Set<String> mergeCloudAndLocalIds(java.util.Collection<String> local,
                                            java.util.Collection<String> pending,
                                            java.util.Collection<String> cloud) {
        return CloudSyncManager.mergeCloudAndLocalIds(local, pending, cloud);
    }

    private void applyCloudSettingsJson(JsonObject setObj) {
        if (setObj == null) return;
        try {
            SharedPreferences.Editor pe = getSharedPreferences("keotv_player_prefs", MODE_PRIVATE).edit();
            if (setObj.has("hw_accel") && !setObj.get("hw_accel").isJsonNull()) pe.putBoolean("hw_accel", setObj.get("hw_accel").getAsBoolean());
            if (setObj.has("buffer_sec") && !setObj.get("buffer_sec").isJsonNull()) pe.putString("buffer_sec", setObj.get("buffer_sec").getAsString());
            if (setObj.has("osd_timeout_sec") && !setObj.get("osd_timeout_sec").isJsonNull()) pe.putString("osd_timeout_sec", setObj.get("osd_timeout_sec").getAsString());
            if (setObj.has("epg_position") && !setObj.get("epg_position").isJsonNull()) pe.putString("epg_position", setObj.get("epg_position").getAsString());
            pe.apply();

            SharedPreferences.Editor ke = getSharedPreferences("keotv_prefs", MODE_PRIVATE).edit();
            if (setObj.has("font_scale") && !setObj.get("font_scale").isJsonNull()) {
                float fs = setObj.get("font_scale").getAsFloat();
                if (fs >= 0.75f && fs <= 1.5f) {
                    ke.putFloat("pref_font_scale", fs);
                }
            }
            if (setObj.has("show_favorites_category") && !setObj.get("show_favorites_category").isJsonNull()) {
                ke.putBoolean("pref_show_favorites_category", setObj.get("show_favorites_category").getAsBoolean());
            }
            if (setObj.has("show_for_you") && !setObj.get("show_for_you").isJsonNull()) {
                ke.putBoolean("pref_show_for_you", setObj.get("show_for_you").getAsBoolean());
            }
            ke.apply();
        } catch (Exception ignored) {}
    }

    private JsonObject gatherLocalSettingsJson() {
        SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        SharedPreferences playerPrefs = getSharedPreferences("keotv_player_prefs", MODE_PRIVATE);
        JsonObject settingsObj = new JsonObject();
        settingsObj.addProperty("hw_accel", playerPrefs.getBoolean("hw_accel", true));
        settingsObj.addProperty("buffer_sec", playerPrefs.getString("buffer_sec", "15"));
        settingsObj.addProperty("osd_timeout_sec", playerPrefs.getString("osd_timeout_sec", "5000"));
        settingsObj.addProperty("epg_position", playerPrefs.getString("epg_position", "bottom"));
        settingsObj.addProperty("font_scale", prefs.getFloat("pref_font_scale", 1.0f));
        settingsObj.addProperty("show_favorites_category", prefs.getBoolean("pref_show_favorites_category", true));
        settingsObj.addProperty("show_for_you", prefs.getBoolean("pref_show_for_you", true));
        return settingsObj;
    }

    private void pullAccountsFromCloud(final String ident, final String password) {
        if (tvStatusBadge != null) tvStatusBadge.setText("⏳ Connexion...");
        Toast.makeText(this, "Connexion sécurisée pour '" + (ident != null ? ident : "") + "'...", Toast.LENGTH_SHORT).show();

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session;
                if (password != null && !password.trim().isEmpty()) {
                    String[] authRes = CloudSyncManager.authenticate(MainActivity.this, ident, password, false);
                    if (authRes[0] == null) {
                        final String errMsg = authRes[2];
                        runOnUiThread(() -> {
                            if (tvStatusBadge != null) tvStatusBadge.setText("❌ Refusé");
                            Toast.makeText(MainActivity.this, "❌ Connexion échouée : " + errMsg, Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                    session = new String[]{authRes[0], authRes[1]};
                } else {
                    session = CloudSyncManager.ensureValidSession(MainActivity.this, false);
                    if (session == null) {
                        runOnUiThread(() -> {
                            if (tvStatusBadge != null) tvStatusBadge.setText("🔒 Requis");
                            Toast.makeText(MainActivity.this, "Session expirée, veuillez saisir votre mot de passe.", Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                }

                String cleanIdent = getSharedPreferences("keotv_prefs", MODE_PRIVATE).getString("cloud_username", ident != null ? ident.trim().toLowerCase() : "");
                JsonArray arr = CloudSyncManager.fetchUserProfile(MainActivity.this, session);
                if (arr.size() == 0) {
                    final KeoDatabase.PlaylistItem localPl = db != null ? db.getActivePlaylist() : null;
                    runOnUiThread(() -> {
                        if (tvHeaderSyncInfo != null && !cleanIdent.isEmpty()) {
                            tvHeaderSyncInfo.setText("☁️ " + cleanIdent);
                        }
                        if (tvStatusBadge != null) tvStatusBadge.setText("⚠️ Vide");
                        if (localPl != null && localPl.serverUrl != null && !localPl.serverUrl.isEmpty()) {
                            Toast.makeText(MainActivity.this, "Compte vide dans le Cloud : envoi de votre sauvegarde locale...", Toast.LENGTH_LONG).show();
                            pushAccountsToCloud(true);
                        } else {
                            Toast.makeText(MainActivity.this, "Compte connecté, mais aucune sauvegarde n'existe encore dans le Cloud.", Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }

                JsonObject userObj = arr.get(0).getAsJsonObject();

                // 1. Restore All Playlists if present (multi-account support)
                boolean hasRestoredPlaylist = false;
                JsonArray playlists = userObj.has("playlists") && userObj.get("playlists").isJsonArray()
                        ? userObj.getAsJsonArray("playlists") : null;
                if (playlists != null && playlists.size() > 0) {
                    List<KeoDatabase.PlaylistItem> cloudPls = PlaylistManager.fromJsonArray(playlists);
                    if (!cloudPls.isEmpty()) {
                        Set<String> keepIds = new HashSet<>();
                        for (int i = 0; i < cloudPls.size(); i++) {
                            KeoDatabase.PlaylistItem cp = cloudPls.get(i);
                            cp.sortOrder = i;
                            db.savePlaylist(cp);
                            keepIds.add(cp.id);
                        }
                        for (KeoDatabase.PlaylistItem existingPl : db.getAllPlaylists()) {
                            if (existingPl != null && existingPl.id != null && !keepIds.contains(existingPl.id)) {
                                db.deletePlaylist(existingPl.id);
                            }
                        }
                        hasRestoredPlaylist = true;
                    }
                }

                // 2. Restore Favorites (persisted in cloud_pending_favorites if channels not yet downloaded)
                List<String> favList = parseIdListFromJson(userObj, "favorites");
                if (!favList.isEmpty()) {
                    db.restoreFavorites(favList);
                }

                // 3. Restore Hidden Bouquets & Hidden Channels
                List<String> hiddenGroups = parseIdListFromJson(userObj, "hidden_groups");
                if (!hiddenGroups.isEmpty()) {
                    db.restoreHiddenCategories(hiddenGroups);
                }
                List<String> hiddenChannels = parseIdListFromJson(userObj, "hidden_channels");
                if (!hiddenChannels.isEmpty()) {
                    db.restoreHiddenChannels(hiddenChannels);
                }

                // 4. Restore Watched Positions from Cloud (supports JsonObject and JsonArray)
                int restoredPosCount = 0;
                if (userObj.has("watched_positions") && !userObj.get("watched_positions").isJsonNull()) {
                    try {
                        JsonElement wpEl = userObj.get("watched_positions");
                        SharedPreferences posPrefs = getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                        String localJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                        org.json.JSONObject root = new org.json.JSONObject(localJson);

                        if (wpEl.isJsonObject()) {
                            org.json.JSONObject cloudObj = new org.json.JSONObject(wpEl.toString());
                            java.util.Iterator<String> it = cloudObj.keys();
                            while (it.hasNext()) {
                                String key = it.next();
                                root.put(key, cloudObj.get(key));
                                restoredPosCount++;
                            }
                        } else if (wpEl.isJsonArray()) {
                            JsonArray wpArr = wpEl.getAsJsonArray();
                            for (int i = 0; i < wpArr.size(); i++) {
                                if (wpArr.get(i).isJsonObject()) {
                                    JsonObject item = wpArr.get(i).getAsJsonObject();
                                    String u = item.has("url") ? item.get("url").getAsString() : "";
                                    if (!u.isEmpty()) {
                                        root.put(u, new org.json.JSONObject(item.toString()));
                                        restoredPosCount++;
                                    }
                                }
                            }
                        }
                        posPrefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, root.toString()).apply();
                    } catch (Exception posEx) {
                        Log.w(TAG, "Error restoring positions: " + posEx.getMessage());
                    }
                }

                // 5. Restore settings from Cloud
                if (userObj.has("settings") && userObj.get("settings").isJsonObject()) {
                    applyCloudSettingsJson(userObj.getAsJsonObject("settings"));
                }

                final int fFavTotal = favList.size();
                final int fRestoredPos = restoredPosCount;
                final boolean fSyncPlaylist = hasRestoredPlaylist;

                runOnUiThread(() -> {
                    refreshPlaylistCacheAndPills();
                    if (tvHeaderSyncInfo != null && db.getEnabledPlaylists().size() < 2) {
                        tvHeaderSyncInfo.setText("☁️ " + cleanIdent + " (Synchronisé)");
                    }
                    if (tvStatusBadge != null) tvStatusBadge.setText("☁️ Connecté");
                    Toast.makeText(MainActivity.this,
                            "☁️ Cloud restauré (" + fFavTotal + " favoris & " + fRestoredPos + " positions)",
                            Toast.LENGTH_LONG).show();
                    if (fSyncPlaylist) {
                        triggerSync();
                    } else {
                        if (db != null) db.applyPendingCloudState();
                        loadLocalData();
                    }
                });

            } catch (Exception e) {
                final String err = e.getMessage() != null ? e.getMessage() : "Erreur inconnue";
                runOnUiThread(() -> {
                    if (tvStatusBadge != null) tvStatusBadge.setText("❌ Erreur");
                    Toast.makeText(MainActivity.this, "Erreur de rapatriement : " + err, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void pushAccountsToCloud(final boolean showToast) {
        final SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        final String email = prefs.getString("cloud_username", "");
        if (email.isEmpty()) {
            if (showToast) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Connectez-vous d'abord à votre compte Cloud pour sauvegarder.", Toast.LENGTH_SHORT).show());
            }
            return;
        }

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session = CloudSyncManager.ensureValidSession(MainActivity.this, false);
                if (session == null) {
                    if (showToast) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "🔒 Session expirée : reconnectez-vous dans Synchronisation Cloud.", Toast.LENGTH_LONG).show());
                    }
                    return;
                }

                // 1. Gather ALL playlists (multi-account support)
                JsonArray plArr = PlaylistManager.toJsonArray(db.getAllPlaylists());

                // 2. Gather favorites (union with pending favorites so we never overwrite cloud before first sync ends)
                Set<String> favSet = new HashSet<>(db.getFavoriteChannelIds());
                favSet.addAll(db.getPendingFavoriteIds());
                JsonArray favArr = new JsonArray();
                for (String f : favSet) favArr.add(f);

                // 3. Gather hidden bouquets & hidden channels
                Set<String> hiddenGroupSet = new HashSet<>(db.getHiddenCategoryIds());
                hiddenGroupSet.addAll(db.getPendingHiddenCategoryIds());
                JsonArray hiddenGroupArr = new JsonArray();
                for (String g : hiddenGroupSet) hiddenGroupArr.add(g);

                JsonArray hiddenChanArr = new JsonArray();
                for (String chId : db.getHiddenChannelIds()) hiddenChanArr.add(chId);

                // 4. Gather watched positions
                SharedPreferences posPrefs = getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String posJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                JsonObject watchedObj = JsonParser.parseString(posJson).isJsonObject()
                        ? JsonParser.parseString(posJson).getAsJsonObject() : new JsonObject();

                // 5. Gather settings
                JsonObject settingsObj = gatherLocalSettingsJson();

                // 6. Build PostgREST upsert payload (id matches auth.uid())
                String cleanEmail = email.trim().toLowerCase();
                String label = cleanEmail.contains("@") ? cleanEmail.substring(0, cleanEmail.indexOf('@')) : cleanEmail;

                JsonObject payload = new JsonObject();
                payload.addProperty("id", session[1]);
                payload.addProperty("email", cleanEmail);
                payload.addProperty("user_label", label);
                payload.add("playlists", plArr);
                payload.add("favorites", favArr);
                payload.add("hidden_groups", hiddenGroupArr);
                payload.add("hidden_channels", hiddenChanArr);
                payload.add("watched_positions", watchedObj);
                payload.add("settings", settingsObj);
                String isoNow = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
                payload.addProperty("updated_at", isoNow);

                CloudSyncManager.UpsertResult res = CloudSyncManager.upsertUserProfile(MainActivity.this, session, payload);
                if (res.ok) {
                    if (showToast) {
                        final int favCount = favSet.size();
                        final int hiddenGroupCount = hiddenGroupSet.size();
                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                "☁️ Sauvegarde Cloud réussie (" + favCount + " favoris, " + hiddenGroupCount + " bouquets masqués & réglages)",
                                Toast.LENGTH_LONG).show());
                    }
                } else {
                    Log.w(TAG, "Cloud push failed HTTP " + res.httpCode + ": " + res.error);
                    if (showToast) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                "❌ Erreur sauvegarde Cloud (HTTP " + res.httpCode + ") : " + res.error,
                                Toast.LENGTH_LONG).show());
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to push to cloud", e);
                if (showToast) {
                    final String err = e.getMessage() != null ? e.getMessage() : "Erreur réseau";
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "❌ Erreur sauvegarde Cloud : " + err, Toast.LENGTH_LONG).show());
                }
            }
        });
    }

    private void syncCloudSilently() {
        syncCloudSilently(false);
    }

    private void syncCloudSilently(final boolean force) {
        final SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        final String email = prefs.getString("cloud_username", "");
        if (email.isEmpty()) return;

        long now = System.currentTimeMillis();
        if (!force && (now - lastSilentSyncMs) < 30000L) {
            return;
        }
        lastSilentSyncMs = now;

        CloudSyncManager.runAsync(() -> {
            try {
                String[] session = CloudSyncManager.ensureValidSession(MainActivity.this, false);
                if (session == null) return;

                String cleanIdent = email.trim().toLowerCase();
                JsonArray arr = CloudSyncManager.fetchUserProfile(MainActivity.this, session);
                if (arr.size() == 0) {
                    if (force) {
                        pushAccountsToCloud(true);
                    }
                    return;
                }

                JsonObject userObj = arr.get(0).getAsJsonObject();

                // 0. Import new Cloud playlists if added from /sync web portal
                boolean playlistsAddedFromCloud = false;
                if (userObj.has("playlists") && userObj.get("playlists").isJsonArray()) {
                    List<KeoDatabase.PlaylistItem> cloudPls = PlaylistManager.fromJsonArray(userObj.getAsJsonArray("playlists"));
                    List<KeoDatabase.PlaylistItem> localPls = db.getAllPlaylists();
                    Set<String> localIds = new HashSet<>();
                    for (KeoDatabase.PlaylistItem lp : localPls) {
                        if (lp != null && lp.id != null) localIds.add(lp.id);
                    }
                    for (KeoDatabase.PlaylistItem cp : cloudPls) {
                        if (cp != null && cp.id != null && !localIds.contains(cp.id)) {
                            db.savePlaylist(cp);
                            playlistsAddedFromCloud = true;
                        }
                    }
                }

                // 1. Merge Favorites (Union of Cloud & Local + pending)
                Set<String> localFavSet = mergeCloudAndLocalIds(db.getFavoriteChannelIds(), db.getPendingFavoriteIds(), null);
                List<String> cloudFavs = parseIdListFromJson(userObj, "favorites");
                Set<String> mergedFavs = mergeCloudAndLocalIds(localFavSet, null, cloudFavs);
                boolean favsChanged = mergedFavs.size() > localFavSet.size();
                if (favsChanged) {
                    db.restoreFavorites(new ArrayList<>(mergedFavs));
                }

                // 2. Merge Hidden Groups & Hidden Channels
                Set<String> localHiddenGroups = mergeCloudAndLocalIds(db.getHiddenCategoryIds(), db.getPendingHiddenCategoryIds(), null);
                Set<String> mergedHiddenGroups = mergeCloudAndLocalIds(localHiddenGroups, null, parseIdListFromJson(userObj, "hidden_groups"));
                boolean hiddenChanged = mergedHiddenGroups.size() > localHiddenGroups.size();
                if (hiddenChanged) {
                    db.restoreHiddenCategories(new ArrayList<>(mergedHiddenGroups));
                }

                Set<String> mergedHiddenChans = new HashSet<>(db.getHiddenChannelIds());
                boolean hiddenChChanged = false;
                for (String chId : parseIdListFromJson(userObj, "hidden_channels")) {
                    if (mergedHiddenChans.add(chId)) hiddenChChanged = true;
                }
                if (hiddenChChanged) {
                    db.restoreHiddenChannels(new ArrayList<>(mergedHiddenChans));
                }

                // 3. Merge Watched Positions (Take newest updatedAt per URL)
                boolean positionsChanged = false;
                SharedPreferences posPrefs = getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String localPosJson = posPrefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject localRoot = new org.json.JSONObject(localPosJson);

                if (userObj.has("watched_positions") && !userObj.get("watched_positions").isJsonNull()) {
                    JsonElement wpEl = userObj.get("watched_positions");
                    if (wpEl.isJsonObject()) {
                        org.json.JSONObject cloudObj = new org.json.JSONObject(wpEl.toString());
                        java.util.Iterator<String> it = cloudObj.keys();
                        while (it.hasNext()) {
                            String urlKey = it.next();
                            org.json.JSONObject cloudEntry = cloudObj.optJSONObject(urlKey);
                            if (cloudEntry != null) {
                                org.json.JSONObject localEntry = localRoot.optJSONObject(urlKey);
                                long cloudTime = cloudEntry.optLong("updatedAt", 0L);
                                long localTime = localEntry != null ? localEntry.optLong("updatedAt", 0L) : 0L;
                                if (localEntry == null || cloudTime >= localTime) {
                                    localRoot.put(urlKey, cloudEntry);
                                    positionsChanged = true;
                                }
                            }
                        }
                    }
                }
                if (positionsChanged) {
                    posPrefs.edit().putString(PlayerActivity.KEY_POSITIONS_JSON, localRoot.toString()).apply();
                }

                // 4. Restore settings from Cloud
                if (userObj.has("settings") && userObj.get("settings").isJsonObject()) {
                    applyCloudSettingsJson(userObj.getAsJsonObject("settings"));
                }

                final boolean fFavsChanged = favsChanged;
                final boolean fHiddenChanged = hiddenChanged;
                final boolean fPlaylistsAdded = playlistsAddedFromCloud;
                runOnUiThread(() -> {
                    if (fPlaylistsAdded) {
                        refreshPlaylistCacheAndPills();
                    }
                    if (tvHeaderSyncInfo != null && db.getEnabledPlaylists().size() < 2) {
                        tvHeaderSyncInfo.setText("☁️ " + cleanIdent + " (Synchronisé)");
                    }
                    if (fFavsChanged && channelsAdapter != null) {
                        for (KeoDatabase.ChannelItem item : channelsAdapter.items) {
                            item.isFav = mergedFavs.contains(item.id);
                        }
                    }
                    if (fPlaylistsAdded) {
                        triggerSync();
                    } else if (fHiddenChanged) {
                        loadLocalData();
                    }
                    if (force) {
                        Toast.makeText(MainActivity.this, "☁️ Synchronisation Cloud terminée", Toast.LENGTH_SHORT).show();
                    }
                });

                // 5. Push merged union back to Supabase only if local data could add to cloud
                boolean hasLocalAdditions = mergedFavs.size() > cloudFavs.size() || !localFavSet.isEmpty() || localRoot.length() > 0;
                if (force || hasLocalAdditions) {
                    pushAccountsToCloud(false);
                }

            } catch (Exception e) {
                Log.w(TAG, "Silent cloud sync error: " + e.getMessage());
            }
        });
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

    private void openWebUrl(String urlStr) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(urlStr));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Impossible d'ouvrir le lien : " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String getFontScaleLabel(float scale) {
        if (scale <= 0.90f) return "Petit (85%)";
        if (scale >= 1.25f) return "Très grand (130%)";
        if (scale >= 1.10f) return "Grand (115%)";
        return "Normal (100%)";
    }

    private void showDeleteCloudAccountDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle("🗑️ Supprimer mon compte Cloud")
                .setMessage("Cette action supprime définitivement votre compte Cloud et toutes vos données synchronisées (playlists, favoris, réglages).\n\nVos réglages déjà présents sur cet appareil restent conservés localement.")
                .setPositiveButton("Supprimer définitivement", (d, w) -> {
                    Toast.makeText(MainActivity.this, "Suppression du compte Cloud...", Toast.LENGTH_SHORT).show();
                    CloudSyncManager.runAsync(() -> {
                        CloudSyncManager.DeleteResult res = CloudSyncManager.deleteOwnAccount(MainActivity.this);
                        runOnUiThread(() -> {
                            if (res.ok) {
                                if (tvHeaderSyncInfo != null) tvHeaderSyncInfo.setText("");
                                Toast.makeText(MainActivity.this, "Compte Cloud supprimé définitivement.", Toast.LENGTH_LONG).show();
                                showSettingsDialog(Math.max(0, returnToSettingsIndex - 3));
                            } else {
                                Toast.makeText(MainActivity.this, "❌ Suppression impossible : " + res.error, Toast.LENGTH_LONG).show();
                                showSettingsDialog(returnToSettingsIndex);
                            }
                        });
                    });
                })
                .setNegativeButton("Annuler", (d, w) -> showSettingsDialog(returnToSettingsIndex))
                .show();
    }

    private void showSettingsDialog() {
        showSettingsDialog(0);
    }

    private void showSettingsDialog(final int initialFocusIndex) {
        if (isFinishing() || isDestroyed()) return;

        try {
            if (preSettingsSnapshot == null) {
                preSettingsSnapshot = captureCurrentFocusSnapshot();
            }
            final boolean[] openingSubDialog = new boolean[]{false};

            final SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
            final String cloudUser = prefs.getString("cloud_username", "");
            final boolean isCloudConnected = CloudSyncManager.hasActiveSession(this);

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dpToPx(22), dpToPx(18), dpToPx(22), dpToPx(18));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(dpToPx(16));
            rootBg.setStroke(dpToPx(1), 0xFF334155);
            root.setBackground(rootBg);

            // Header Layout
            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(this);
            tvTitle.setText("⚙️ PARAMÈTRES KEOTV");
            tvTitle.setTextSize(17f);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setTextColor(Color.WHITE);
            header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView tvBuild = new TextView(this);
            tvBuild.setText("v1.4 • Build " + UpdateManager.getAppVersionCode(this));
            tvBuild.setTextSize(11f);
            tvBuild.setTypeface(Typeface.DEFAULT_BOLD);
            tvBuild.setTextColor(0xFF38BDF8);
            tvBuild.setPadding(dpToPx(8), dpToPx(3), dpToPx(8), dpToPx(3));
            GradientDrawable bBg = new GradientDrawable();
            bBg.setColor(0xFF0C4A6E);
            bBg.setCornerRadius(dpToPx(12));
            bBg.setStroke(dpToPx(1), 0xFF0284C7);
            tvBuild.setBackground(bBg);
            header.addView(tvBuild);

            root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            root.addView(header);

            TextView tvSub = new TextView(this);
            tvSub.setText("Configuration du lecteur, taille des caractères, synchronisation cloud et réglages système :");
            tvSub.setTextSize(12f);
            tvSub.setTextColor(0xFF94A3B8);
            tvSub.setPadding(0, dpToPx(4), 0, dpToPx(12));
            root.addView(tvSub);

            final ScrollView sv = new ScrollView(this);
            sv.setFocusable(false);
            sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            final LinearLayout listContainer = new LinearLayout(this);
            listContainer.setOrientation(LinearLayout.VERTICAL);

            final AlertDialog dialog = builder.setView(root).create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            // 0. Mes Offres IPTV (Multicompte Xtream & M3U)
            final int idxPlaylists = listContainer.getChildCount();
            List<KeoDatabase.PlaylistItem> allPls = db.getAllPlaylists();
            int enCnt = db.getEnabledPlaylists().size();
            listContainer.addView(createSettingsCard("📡", "Mes Offres IPTV (" + enCnt + "/" + allPls.size() + " actives)",
                    "Ajouter, modifier, activer/désactiver ou supprimer vos abonnements Xtream & M3U", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showPlaylistsManagerDialog(idxPlaylists);
                    }));

            // 1. Organiser les bouquets & chaînes (Custom order & visibility)
            final int idxOrganize = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📁", "Organiser les bouquets & chaînes",
                    "Réorganiser l'ordre d'affichage (▲/▼), masquer ou afficher des bouquets et chaînes", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showCategoryManagerDialog(idxOrganize);
                    }));

            // 1. Taille des caractères (Font Scale)
            final int idxFontSize = listContainer.getChildCount();
            final float currentFontScale = prefs.getFloat("pref_font_scale", 1.0f);
            listContainer.addView(createSettingsCard("🔤", "Taille des caractères : " + getFontScaleLabel(currentFontScale),
                    "Ajuster la taille du texte sur toute l'interface (Petit 85%, Normal 100%, Grand 115%, Très grand 130%)", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showFontSizeDialog(idxFontSize);
                    }));

            // 2. Favoris en tête des bouquets
            final int idxFavs = listContainer.getChildCount();
            final boolean showFavs = prefs.getBoolean("pref_show_favorites_category", true);
            listContainer.addView(createSettingsCard("⭐", "Favoris en tête des bouquets : " + (showFavs ? "ACTIVÉ" : "DÉSACTIVÉ"),
                    showFavs ? "Le bouquet ⭐ Favoris s'affiche au sommet • Cliquer pour masquer" : "Le bouquet ⭐ Favoris est masqué • Cliquer pour activer", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        prefs.edit().putBoolean("pref_show_favorites_category", !showFavs).apply();
                        pushAccountsToCloud(false);
                        loadLocalData();
                        Toast.makeText(this, !showFavs ? "Favoris en tête activés" : "Favoris en tête masqués", Toast.LENGTH_SHORT).show();
                        showSettingsDialog(idxFavs);
                    }));

            // 3. Recommandations 'Pour vous' (VOD & Séries)
            final int idxForYou = listContainer.getChildCount();
            final boolean showForYou = prefs.getBoolean("pref_show_for_you", true);
            listContainer.addView(createSettingsCard("✨", "Recommandations 'Pour vous' : " + (showForYou ? "ACTIVÉ" : "DÉSACTIVÉ"),
                    showForYou ? "Le bouquet ✨ Pour vous s'affiche en tête des films et séries • Cliquer pour masquer" : "Le bouquet ✨ Pour vous est masqué • Cliquer pour activer", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        prefs.edit().putBoolean("pref_show_for_you", !showForYou).apply();
                        pushAccountsToCloud(false);
                        loadLocalData();
                        Toast.makeText(this, !showForYou ? "Recommandations activées" : "Recommandations masquées", Toast.LENGTH_SHORT).show();
                        showSettingsDialog(idxForYou);
                    }));

            // 4. Dons & Feedback
            final int idxDonations = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("💖", "Soutenir le projet & Avis / Feedback",
                    "Faire un don (GitHub Sponsors / PayPal) ou signaler un bug", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showDonationsAndFeedbackDialog(idxDonations);
                    }));

            // 5. Contrôle Parental
            final int idxParental = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("🛡️", "Contrôle Parental & Code PIN",
                    "Verrouiller ou déverrouiller l'accès aux bouquets adultes (PIN)", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showParentalControlDialog(idxParental);
                    }));

            // 6. Compte Cloud & Synchronisation
            if (isCloudConnected) {
                final int idxCloudAcc = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("☁️", "Compte Cloud : " + cloudUser,
                        "Connecté • Synchronisation automatique TV & Mobile", v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            showCloudSyncDialog(idxCloudAcc);
                        }));
                final int idxCloudSyncNow = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🔄", "Synchroniser maintenant",
                        "Fusionner immédiatement favoris, positions VOD et réglages avec le Cloud", v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            Toast.makeText(this, "Synchronisation Cloud en cours...", Toast.LENGTH_SHORT).show();
                            syncCloudSilently(true);
                            showSettingsDialog(idxCloudSyncNow);
                        }));
                final int idxCloudLogout = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🚪", "Déconnexion du compte Cloud",
                        "Déconnecter votre profil Cloud de cet appareil", v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            CloudSyncManager.clearLocalSession(this);
                            if (tvHeaderSyncInfo != null) tvHeaderSyncInfo.setText("");
                            Toast.makeText(this, "Compte Cloud déconnecté", Toast.LENGTH_SHORT).show();
                            showSettingsDialog(Math.max(0, idxCloudLogout - 2));
                        }));
                final int idxCloudDelete = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("🗑️", "Supprimer mon compte Cloud",
                        "Effacer définitivement votre compte et vos données du serveur (RGPD)", v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            showDeleteCloudAccountDialog(idxCloudDelete);
                        }));
            } else {
                final int idxCloudConnect = listContainer.getChildCount();
                listContainer.addView(createSettingsCard("☁️", "Connecter un Compte Cloud",
                        "Synchronisez vos favoris, timecodes VOD et abonnements entre TV et Mobile", v -> {
                            openingSubDialog[0] = true;
                            dialog.dismiss();
                            showCloudSyncDialog(idxCloudConnect);
                        }));
            }

            // Politique de confidentialité
            listContainer.addView(createSettingsCard("📄", "Politique de confidentialité",
                    "Consulter la politique de confidentialité et de gestion des données", v -> {
                        openWebUrl(CloudSyncManager.PRIVACY_POLICY_URL);
                    }));

            // 7. Lecteur Vidéo & Performances
            final int idxPlayerSettings = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📺", "Lecteur Vidéo & Performances",
                    "Accélération matérielle GPU, moteur Media3 ExoPlayer, taille du tampon", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showPlayerSettingsDialog(idxPlayerSettings);
                    }));

            // Chaînes masquées
            final int idxHidden = listContainer.getChildCount();
            int hiddenCount = 0;
            try { hiddenCount = db.getHiddenChannelCount(); } catch (Throwable ignored) {}
            listContainer.addView(createSettingsCard("🙈", "Chaînes masquées",
                    hiddenCount == 0
                            ? "Aucune chaîne masquée — appui long sur OK (ou touche Menu) sur une chaîne pour la masquer"
                            : hiddenCount + " chaîne(s) masquée(s) — sélectionnez pour les réafficher", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showHiddenChannelsDialog(idxHidden);
                    }));

            // 8. Purge Cache
            listContainer.addView(createSettingsCard("🧹", "Vider le Cache & Resynchroniser",
                    "Purger le cache local des chaînes et retélécharger les offres actives", v -> {
                        dialog.dismiss();
                        Toast.makeText(this, "Purge du cache...", Toast.LENGTH_SHORT).show();
                        db.purgeCache(true);
                        refreshPlaylistCacheAndPills();
                        loadLocalData();
                        triggerSync();
                    }));

            // 9. Mise à Jour OTA
            listContainer.addView(createSettingsCard("🔄", "Rechercher des Mises à Jour (OTA)",
                    "Vérifier la dernière version de KeoTV et mettre à jour l'APK", v -> {
                        dialog.dismiss();
                        UpdateManager.checkForUpdates(this, true);
                    }));

            // 10. Diagnostic Système
            final int idxDiag = listContainer.getChildCount();
            listContainer.addView(createSettingsCard("📊", "Diagnostic & État du Système",
                    "Statistiques du catalogue, mémoire RAM et base SQLite", v -> {
                        openingSubDialog[0] = true;
                        dialog.dismiss();
                        showDiagnosticDialog(idxDiag);
                    }));

            // 11. Réinitialisation Usine
            listContainer.addView(createSettingsCard("⚠️", "Réinitialisation Usine Complète",
                    "Effacer toutes les playlists locales, comptes et réinitialiser l'app", v -> {
                        dialog.dismiss();
                        performFactoryReset();
                    }));

            sv.addView(listContainer);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
            svLp.height = dpToPx(380);
            root.addView(sv, svLp);

            // Bottom Close button
            TextView btnClose = new TextView(this);
            btnClose.setText("Fermer");
            btnClose.setTextSize(13f);
            btnClose.setTypeface(Typeface.DEFAULT_BOLD);
            btnClose.setTextColor(0xFF94A3B8);
            btnClose.setGravity(Gravity.CENTER);
            btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
            btnClose.setFocusable(true);
            GradientDrawable closeBg = new GradientDrawable();
            closeBg.setColor(0xFF1E293B);
            closeBg.setCornerRadius(dpToPx(8));
            btnClose.setBackground(closeBg);
            btnClose.setOnClickListener(v -> dialog.dismiss());
            btnClose.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = (GradientDrawable) btnClose.getBackground();
                if (hasFocus) {
                    d.setColor(0xFF334155);
                    d.setStroke(dpToPx(2), Color.WHITE);
                    btnClose.setTextColor(Color.WHITE);
                } else {
                    d.setColor(0xFF1E293B);
                    d.setStroke(0, Color.TRANSPARENT);
                    btnClose.setTextColor(0xFF94A3B8);
                }
            });
            LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            closeLp.topMargin = dpToPx(10);
            root.addView(btnClose, closeLp);

            dialog.setOnDismissListener(d -> {
                if (!openingSubDialog[0]) {
                    FocusSnapshot snap = preSettingsSnapshot;
                    preSettingsSnapshot = null;
                    if (snap != null) {
                        restoreFocusSnapshot(snap);
                    }
                }
            });

            dialog.setOnShowListener(d -> {
                listContainer.post(() -> {
                    int count = listContainer.getChildCount();
                    if (count > 0) {
                        int idx = Math.max(0, Math.min(initialFocusIndex, count - 1));
                        View target = listContainer.getChildAt(idx);
                        if (target != null) {
                            sv.smoothScrollTo(0, Math.max(0, target.getTop() - dpToPx(40)));
                            target.requestFocus();
                        }
                    }
                });
            });
            dialog.show();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show settings dialog", t);
        }
    }

    private void showFontSizeDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        final SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        final float currentScale = prefs.getFloat("pref_font_scale", 1.0f);
        final float[] scales = new float[]{0.85f, 1.0f, 1.15f, 1.30f};
        final String[] titles = new String[]{
                "Petit (85%)",
                "Normal (100% — Par défaut)",
                "Grand (115%)",
                "Très grand (130%)"
        };
        final String[] subtitles = new String[]{
                "Texte plus compact pour afficher plus d'informations à l'écran",
                "Taille équilibrée recommandée pour la plupart des téléviseurs",
                "Texte agrandi pour une lecture plus confortable à distance",
                "Lisibilité maximale sur grand écran (bouquets, chaînes, EPG et fiches)"
        };

        final boolean[] applyingScale = new boolean[]{false};

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpToPx(22), dpToPx(18), dpToPx(22), dpToPx(18));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(dpToPx(16));
        rootBg.setStroke(dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("🔤 TAILLE DES CARACTÈRES");
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Choisissez la taille d'affichage des textes dans toute l'application :");
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF94A3B8);
        tvSub.setPadding(0, dpToPx(4), 0, dpToPx(12));
        root.addView(tvSub);

        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        int activeIdx = 1;
        for (int i = 0; i < scales.length; i++) {
            if (Math.abs(currentScale - scales[i]) < 0.06f) {
                activeIdx = i;
                break;
            }
        }
        final int initialIdx = activeIdx;

        for (int i = 0; i < scales.length; i++) {
            final float targetScale = scales[i];
            final boolean isSelected = (i == initialIdx);
            String icon = isSelected ? "✅" : "🔤";
            View card = createSettingsCard(icon, titles[i], subtitles[i], v -> {
                if (Math.abs(currentScale - targetScale) < 0.02f) {
                    dialog.dismiss();
                    return;
                }
                applyingScale[0] = true;
                prefs.edit().putFloat("pref_font_scale", targetScale).apply();
                pushAccountsToCloud(false);
                Toast.makeText(MainActivity.this, "Taille des caractères : " + getFontScaleLabel(targetScale), Toast.LENGTH_SHORT).show();
                if (preSettingsSnapshot != null) {
                    restoredCategoryId = preSettingsSnapshot.categoryId;
                    restoredChannelId = preSettingsSnapshot.channelId;
                    lastValidFocusZone = preSettingsSnapshot.focusZone;
                }
                preSettingsSnapshot = null;
                dialog.dismiss();
                recreate();
            });
            listContainer.addView(card);
        }

        root.addView(listContainer);

        TextView btnClose = new TextView(this);
        btnClose.setText("Retour aux paramètres");
        btnClose.setTextSize(13f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(0xFF94A3B8);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
        btnClose.setFocusable(true);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xFF1E293B);
        closeBg.setCornerRadius(dpToPx(8));
        btnClose.setBackground(closeBg);
        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnClose.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btnClose.getBackground();
            if (hasFocus) {
                d.setColor(0xFF334155);
                d.setStroke(dpToPx(2), Color.WHITE);
                btnClose.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(0, Color.TRANSPARENT);
                btnClose.setTextColor(0xFF94A3B8);
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dpToPx(10);
        root.addView(btnClose, closeLp);

        dialog.setOnDismissListener(d -> {
            if (!applyingScale[0] && returnToSettingsIndex >= 0) {
                showSettingsDialog(returnToSettingsIndex);
            }
        });

        dialog.setOnShowListener(d -> {
            listContainer.post(() -> {
                if (initialIdx >= 0 && initialIdx < listContainer.getChildCount()) {
                    listContainer.getChildAt(initialIdx).requestFocus();
                }
            });
        });

        dialog.show();
    }

    private View createSettingsCard(String icon, String title, String subtitle, View.OnClickListener onClick) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dpToPx(14), dpToPx(11), dpToPx(14), dpToPx(11));
        card.setFocusable(true);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, dpToPx(4), 0, dpToPx(4));
        card.setLayoutParams(cardLp);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF1E293B);
        cardBg.setCornerRadius(dpToPx(10));
        cardBg.setStroke(dpToPx(1), 0xFF334155);
        card.setBackground(cardBg);

        // Icon badge
        TextView tvIcon = new TextView(this);
        tvIcon.setText(icon);
        tvIcon.setTextSize(16f);
        tvIcon.setGravity(Gravity.CENTER);
        card.addView(tvIcon, new LinearLayout.LayoutParams(dpToPx(36), dpToPx(36)));

        // Texts
        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(dpToPx(10), 0, dpToPx(8), 0);

        final TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(13.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        textCol.addView(tvTitle);

        final TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(11f);
        tvSub.setTextColor(0xFF94A3B8);
        textCol.addView(tvSub);

        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Chevron
        final TextView tvChevron = new TextView(this);
        tvChevron.setText("›");
        tvChevron.setTextSize(18f);
        tvChevron.setTextColor(0xFF64748B);
        card.addView(tvChevron);

        card.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) card.getBackground();
            if (hasFocus) {
                d.setColor(0xFF0284C7);
                d.setStroke(dpToPx(2), Color.WHITE);
                card.setScaleX(1.02f);
                card.setScaleY(1.02f);
                tvTitle.setTextColor(Color.WHITE);
                tvSub.setTextColor(0xFFE0F2FE);
                tvChevron.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(dpToPx(1), 0xFF334155);
                card.setScaleX(1.0f);
                card.setScaleY(1.0f);
                tvTitle.setTextColor(Color.WHITE);
                tvSub.setTextColor(0xFF94A3B8);
                tvChevron.setTextColor(0xFF64748B);
            }
        });

        card.setOnClickListener(onClick);
        card.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                card.performClick();
                return true;
            }
            return false;
        });

        return card;
    }

    // =============================================================================================
    // CATEGORY & CHANNEL ORDER MANAGER
    // =============================================================================================
    private String activeManagerType = "live";

    private void showCategoryManagerDialog() {
        showCategoryManagerDialog(-1);
    }

    private void showCategoryManagerDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(16));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(dpToPx(16));
        rootBg.setStroke(dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        // Header Title
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("📁 ORGANISER LES BOUQUETS & CHAÎNES");
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        header.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Reset button
        TextView btnReset = new TextView(this);
        btnReset.setText("🔄 Réinitialiser l'ordre");
        btnReset.setTextSize(12f);
        btnReset.setTypeface(Typeface.DEFAULT_BOLD);
        btnReset.setTextColor(0xFF38BDF8);
        btnReset.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
        btnReset.setFocusable(true);
        GradientDrawable rBg = new GradientDrawable();
        rBg.setColor(0xFF0C4A6E);
        rBg.setCornerRadius(dpToPx(8));
        rBg.setStroke(dpToPx(1), 0xFF0284C7);
        btnReset.setBackground(rBg);
        header.addView(btnReset);

        root.addView(header);

        // Tabs Row: Direct TV / Films VOD / Séries TV
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setPadding(0, dpToPx(12), 0, dpToPx(12));

        final TextView tabLive = createManagerTab("📺 Direct TV", "live".equals(activeManagerType));
        final TextView tabVod = createManagerTab("🎬 Films VOD", "vod".equals(activeManagerType));
        final TextView tabSeries = createManagerTab("🍿 Séries TV", "series".equals(activeManagerType));

        tabsRow.addView(tabLive);
        tabsRow.addView(tabVod);
        tabsRow.addView(tabSeries);
        root.addView(tabsRow);

        // Scrollable List Container
        ScrollView sv = new ScrollView(this);
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(380));
        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listContainer);
        root.addView(sv, svLp);

        // Bottom Close button
        TextView btnClose = new TextView(this);
        btnClose.setText("Fermer & Appliquer");
        btnClose.setTextSize(13f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(0xFF94A3B8);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
        btnClose.setFocusable(true);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xFF1E293B);
        closeBg.setCornerRadius(dpToPx(8));
        btnClose.setBackground(closeBg);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dpToPx(10);
        root.addView(btnClose, closeLp);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnClose.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btnClose.getBackground();
            if (hasFocus) {
                d.setColor(0xFF334155);
                d.setStroke(dpToPx(2), Color.WHITE);
                btnClose.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(0, Color.TRANSPARENT);
                btnClose.setTextColor(0xFF94A3B8);
            }
        });

        dialog.setOnDismissListener(d -> {
            loadLocalData();
            if (returnToSettingsIndex >= 0) {
                showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                restoreFocusSnapshot(snap);
            }
        });

        // Refresh List logic
        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                updateManagerTabStyle(tabLive, "live".equals(activeManagerType));
                updateManagerTabStyle(tabVod, "vod".equals(activeManagerType));
                updateManagerTabStyle(tabSeries, "series".equals(activeManagerType));

                new Thread(() -> {
                    final List<KeoDatabase.CategoryItem> categories = db.getAllCategoriesForManager(activeManagerType);
                    runOnUiThread(() -> {
                        listContainer.removeAllViews();
                        if (categories.isEmpty()) {
                            TextView emptyTv = new TextView(MainActivity.this);
                            emptyTv.setText("Aucun bouquet trouvé dans cette section");
                            emptyTv.setTextColor(0xFF94A3B8);
                            emptyTv.setPadding(dpToPx(16), dpToPx(20), dpToPx(16), dpToPx(20));
                            listContainer.addView(emptyTv);
                            return;
                        }

                        for (int i = 0; i < categories.size(); i++) {
                            final int index = i;
                            final KeoDatabase.CategoryItem cat = categories.get(i);
                            final KeoDatabase.CategoryItem prevCat = (i > 0) ? categories.get(i - 1) : null;
                            final KeoDatabase.CategoryItem nextCat = (i < categories.size() - 1) ? categories.get(i + 1) : null;

                            LinearLayout row = new LinearLayout(MainActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
                            row.setFocusable(false);

                            GradientDrawable rowBg = new GradientDrawable();
                            rowBg.setColor(cat.isHidden ? 0x221E293B : 0xFF1E293B);
                            rowBg.setCornerRadius(dpToPx(8));
                            rowBg.setStroke(dpToPx(1), cat.isHidden ? 0xFF1E293B : 0xFF334155);
                            row.setBackground(rowBg);

                            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            rowLp.setMargins(0, dpToPx(3), 0, dpToPx(3));
                            row.setLayoutParams(rowLp);

                            // Category Name + Count
                            TextView tvCatName = new TextView(MainActivity.this);
                            tvCatName.setText((index + 1) + ". " + cat.name + (cat.count > 0 ? " (" + cat.count + ")" : ""));
                            tvCatName.setTextSize(13f);
                            tvCatName.setTypeface(Typeface.DEFAULT_BOLD);
                            tvCatName.setTextColor(cat.isHidden ? 0xFF64748B : Color.WHITE);
                            row.addView(tvCatName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                            // Action: Move Up ▲
                            TextView btnUp = createManagerMiniBtn("▲", v -> {
                                if (prevCat != null) {
                                    db.swapCategoryOrder(cat.id, cat.customOrder, prevCat.id, prevCat.customOrder);
                                    run();
                                }
                            });
                            btnUp.setEnabled(prevCat != null);
                            btnUp.setAlpha(prevCat != null ? 1.0f : 0.3f);
                            row.addView(btnUp);

                            // Action: Move Down ▼
                            TextView btnDown = createManagerMiniBtn("▼", v -> {
                                if (nextCat != null) {
                                    db.swapCategoryOrder(cat.id, cat.customOrder, nextCat.id, nextCat.customOrder);
                                    run();
                                }
                            });
                            btnDown.setEnabled(nextCat != null);
                            btnDown.setAlpha(nextCat != null ? 1.0f : 0.3f);
                            row.addView(btnDown);

                            // Action: Hide / Show 👁️
                            TextView btnEye = createManagerMiniBtn(cat.isHidden ? "🙈" : "👁️", v -> {
                                db.toggleCategoryHidden(cat.id, !cat.isHidden);
                                pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnEye);

                            // Action: Channels 📋
                            TextView btnChannels = createManagerMiniBtn("📋 Chaînes", v -> {
                                showChannelManagerDialog(cat);
                            });
                            row.addView(btnChannels);

                            listContainer.addView(row);
                        }
                    });
                }).start();
            }
        };

        tabLive.setOnClickListener(v -> { activeManagerType = "live"; refreshList.run(); });
        tabVod.setOnClickListener(v -> { activeManagerType = "vod"; refreshList.run(); });
        tabSeries.setOnClickListener(v -> { activeManagerType = "series"; refreshList.run(); });

        btnReset.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Réinitialiser l'ordre")
                    .setMessage("Voulez-vous rétablir l'ordre d'origine pour ces bouquets ?")
                    .setPositiveButton("Réinitialiser", (d, w) -> {
                        db.resetCategoryOrder(activeManagerType);
                        Toast.makeText(MainActivity.this, "Ordre réinitialisé", Toast.LENGTH_SHORT).show();
                        refreshList.run();
                    })
                    .setNegativeButton("Annuler", null)
                    .show();
        });

        dialog.show();
        refreshList.run();
        dialog.setOnShowListener(d -> {
            tabLive.post(() -> tabLive.requestFocus());
        });
    }

    private TextView createManagerTab(String title, boolean active) {
        TextView tab = new TextView(this);
        tab.setText(title);
        tab.setTextSize(13f);
        tab.setTypeface(Typeface.DEFAULT_BOLD);
        tab.setFocusable(true);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(dpToPx(14), dpToPx(8), dpToPx(14), dpToPx(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp.setMargins(dpToPx(4), 0, dpToPx(4), 0);
        tab.setLayoutParams(lp);
        updateManagerTabStyle(tab, active);
        tab.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                tab.setScaleX(1.05f);
                tab.setScaleY(1.05f);
            } else {
                tab.setScaleX(1.0f);
                tab.setScaleY(1.0f);
            }
        });
        return tab;
    }

    private void updateManagerTabStyle(TextView tab, boolean active) {
        GradientDrawable d = new GradientDrawable();
        if (active) {
            d.setColor(0xFF0284C7);
            d.setStroke(dpToPx(2), Color.WHITE);
            tab.setTextColor(Color.WHITE);
        } else {
            d.setColor(0xFF1E293B);
            d.setStroke(dpToPx(1), 0xFF334155);
            tab.setTextColor(0xFF94A3B8);
        }
        d.setCornerRadius(dpToPx(8));
        tab.setBackground(d);
    }

    private TextView createManagerMiniBtn(String text, View.OnClickListener onClick) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(12f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(0xFFE2E8F0);
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF334155);
        bg.setCornerRadius(dpToPx(6));
        btn.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dpToPx(3), 0, dpToPx(3), 0);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(onClick);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btn.getBackground();
            if (hasFocus) {
                d.setColor(0xFF0284C7);
                d.setStroke(dpToPx(2), Color.WHITE);
                btn.setTextColor(Color.WHITE);
                btn.setScaleX(1.1f);
                btn.setScaleY(1.1f);
            } else {
                d.setColor(0xFF334155);
                d.setStroke(0, Color.TRANSPARENT);
                btn.setTextColor(0xFFE2E8F0);
                btn.setScaleX(1.0f);
                btn.setScaleY(1.0f);
            }
        });
        btn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                btn.performClick();
                return true;
            }
            return false;
        });
        return btn;
    }

    private void showChannelManagerDialog(final KeoDatabase.CategoryItem cat) {
        if (cat == null || isFinishing() || isDestroyed()) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(16));
        root.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(dpToPx(16));
        rootBg.setStroke(dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("📋 CHAÎNES : " + cat.name.toUpperCase());
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setPadding(0, 0, 0, dpToPx(10));
        root.addView(tvTitle);

        ScrollView sv = new ScrollView(this);
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(380));
        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listContainer);
        root.addView(sv, svLp);

        TextView btnClose = new TextView(this);
        btnClose.setText("Retour aux bouquets");
        btnClose.setTextSize(13f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(0xFF94A3B8);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
        btnClose.setFocusable(true);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xFF1E293B);
        closeBg.setCornerRadius(dpToPx(8));
        btnClose.setBackground(closeBg);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dpToPx(10);
        root.addView(btnClose, closeLp);

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnClose.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btnClose.getBackground();
            if (hasFocus) {
                d.setColor(0xFF334155);
                d.setStroke(dpToPx(2), Color.WHITE);
                btnClose.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(0, Color.TRANSPARENT);
                btnClose.setTextColor(0xFF94A3B8);
            }
        });

        final int[] pendingFocusIndex = new int[]{-1};
        final Runnable refreshChannels = new Runnable() {
            @Override
            public void run() {
                new Thread(() -> {
                    final List<KeoDatabase.ChannelItem> channels = db.getChannelsByGroupIncludeHidden(cat.id);
                    final Set<String> hiddenIds = db.getHiddenChannelIds();
                    runOnUiThread(() -> {
                        listContainer.removeAllViews();
                        if (channels.isEmpty()) {
                            TextView emptyTv = new TextView(MainActivity.this);
                            emptyTv.setText("Aucune chaîne trouvée dans ce bouquet");
                            emptyTv.setTextColor(0xFF94A3B8);
                            emptyTv.setPadding(dpToPx(16), dpToPx(20), dpToPx(16), dpToPx(20));
                            listContainer.addView(emptyTv);
                            return;
                        }

                        for (int i = 0; i < channels.size(); i++) {
                            final int index = i;
                            final KeoDatabase.ChannelItem ch = channels.get(i);
                            final KeoDatabase.ChannelItem prevCh = (i > 0) ? channels.get(i - 1) : null;
                            final KeoDatabase.ChannelItem nextCh = (i < channels.size() - 1) ? channels.get(i + 1) : null;
                            final boolean isHidden = hiddenIds.contains(ch.id);

                            LinearLayout row = new LinearLayout(MainActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
                            row.setFocusable(false);

                            GradientDrawable rowBg = new GradientDrawable();
                            rowBg.setColor(isHidden ? 0x221E293B : 0xFF1E293B);
                            rowBg.setCornerRadius(dpToPx(8));
                            rowBg.setStroke(dpToPx(1), isHidden ? 0xFF1E293B : 0xFF334155);
                            row.setBackground(rowBg);

                            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            rowLp.setMargins(0, dpToPx(3), 0, dpToPx(3));
                            row.setLayoutParams(rowLp);

                            TextView tvChName = new TextView(MainActivity.this);
                            tvChName.setText((index + 1) + ". " + ch.name + (isHidden ? " (Masquée)" : ""));
                            tvChName.setTextSize(13f);
                            tvChName.setTypeface(Typeface.DEFAULT_BOLD);
                            tvChName.setTextColor(isHidden ? 0xFF64748B : Color.WHITE);
                            row.addView(tvChName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                            // Action: Move Up ▲
                            TextView btnUp = createManagerMiniBtn("▲", v -> {
                                if (prevCh != null) {
                                    db.swapChannelOrder(ch.id, ch.num, prevCh.id, prevCh.num);
                                    run();
                                }
                            });
                            btnUp.setEnabled(prevCh != null);
                            btnUp.setAlpha(prevCh != null ? 1.0f : 0.3f);
                            row.addView(btnUp);

                            // Action: Move Down ▼
                            TextView btnDown = createManagerMiniBtn("▼", v -> {
                                if (nextCh != null) {
                                    db.swapChannelOrder(ch.id, ch.num, nextCh.id, nextCh.num);
                                    run();
                                }
                            });
                            btnDown.setEnabled(nextCh != null);
                            btnDown.setAlpha(nextCh != null ? 1.0f : 0.3f);
                            row.addView(btnDown);

                            // Action: Hide / Show 👁️
                            TextView btnEye = createManagerMiniBtn(isHidden ? "🙈" : "👁️", v -> {
                                if (isHidden) {
                                    db.unhideChannel(ch.id);
                                } else {
                                    db.hideChannel(ch.id, cat.id);
                                }
                                pendingFocusIndex[0] = index;
                                pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnEye);

                            // Action: Favorite Star
                            TextView btnStar = createManagerMiniBtn(ch.isFav ? "⭐" : "☆", v -> {
                                db.toggleFavorite(ch.id);
                                pushAccountsToCloud(false);
                                run();
                            });
                            row.addView(btnStar);

                            if (pendingFocusIndex[0] == index) {
                                pendingFocusIndex[0] = -1;
                                btnEye.post(btnEye::requestFocus);
                            }

                            listContainer.addView(row);
                        }
                    });
                }).start();
            }
        };

        dialog.setOnDismissListener(d -> loadLocalData());
        dialog.show();
        refreshChannels.run();
    }

    private void showDonationsAndFeedbackDialog() {
        showDonationsAndFeedbackDialog(-1);
    }

    private void showDonationsAndFeedbackDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpToPx(22), dpToPx(18), dpToPx(22), dpToPx(18));
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(0xFF0F172A);
        rootBg.setCornerRadius(dpToPx(16));
        rootBg.setStroke(dpToPx(1), 0xFF334155);
        root.setBackground(rootBg);

        // Header
        TextView tvTitle = new TextView(this);
        tvTitle.setText("💖 SOUTENIR LE PROJET KEOTV");
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("KeoTV est entièrement gratuit, open-source et sans publicité.\nUn don symbolique aide grandement à financer l'infrastructure et encourager le développement !");
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF94A3B8);
        tvSub.setPadding(0, dpToPx(6), 0, dpToPx(16));
        root.addView(tvSub);

        ScrollView sv = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // Card 1: Soutenir / Dons
        LinearLayout cardDons = new LinearLayout(this);
        cardDons.setOrientation(LinearLayout.VERTICAL);
        cardDons.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(14));
        GradientDrawable cardDonsBg = new GradientDrawable();
        cardDonsBg.setColor(0xFF1E293B);
        cardDonsBg.setCornerRadius(dpToPx(12));
        cardDonsBg.setStroke(dpToPx(1), 0xFFE11D48); // Rose border
        cardDons.setBackground(cardDonsBg);

        TextView tvDonsHead = new TextView(this);
        tvDonsHead.setText("💝 Faire un Don / Soutenir");
        tvDonsHead.setTextSize(14f);
        tvDonsHead.setTypeface(Typeface.DEFAULT_BOLD);
        tvDonsHead.setTextColor(0xFFFB7185);
        cardDons.addView(tvDonsHead);

        TextView tvDonsDesc = new TextView(this);
        tvDonsDesc.setText("Votre contribution permet de payer l'hébergement du cloud et encourage les nouvelles fonctionnalités.");
        tvDonsDesc.setTextSize(11.5f);
        tvDonsDesc.setTextColor(0xFFCBD5E1);
        tvDonsDesc.setPadding(0, dpToPx(4), 0, dpToPx(12));
        cardDons.addView(tvDonsDesc);

        LinearLayout donsButtonsRow = new LinearLayout(this);
        donsButtonsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnSponsors = createDialogActionButton("💖 GitHub Sponsors", 0xFFE11D48, v -> openWebUrl("https://github.com/sponsors/heyhacene"));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        spLp.setMarginEnd(dpToPx(8));
        donsButtonsRow.addView(btnSponsors, spLp);

        TextView btnPaypal = createDialogActionButton("☕ PayPal", 0xFF0284C7, v -> openWebUrl("https://paypal.me/hacenebouk"));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        donsButtonsRow.addView(btnPaypal, ppLp);

        cardDons.addView(donsButtonsRow);
        content.addView(cardDons);

        // Spacer
        View spacer = new View(this);
        content.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(14)));

        // Card 2: Feedback & Bugs
        LinearLayout cardFeedback = new LinearLayout(this);
        cardFeedback.setOrientation(LinearLayout.VERTICAL);
        cardFeedback.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(14));
        GradientDrawable cardFbBg = new GradientDrawable();
        cardFbBg.setColor(0xFF1E293B);
        cardFbBg.setCornerRadius(dpToPx(12));
        cardFbBg.setStroke(dpToPx(1), 0xFF0284C7); // Cyan border
        cardFeedback.setBackground(cardFbBg);

        TextView tvFbHead = new TextView(this);
        tvFbHead.setText("💬 Retours & Signalement de Bugs");
        tvFbHead.setTextSize(14f);
        tvFbHead.setTypeface(Typeface.DEFAULT_BOLD);
        tvFbHead.setTextColor(0xFF38BDF8);
        cardFeedback.addView(tvFbHead);

        TextView tvFbDesc = new TextView(this);
        tvFbDesc.setText("Vous avez rencontré un bug ou vous souhaitez suggérer une amélioration ? Faites-le nous savoir :");
        tvFbDesc.setTextSize(11.5f);
        tvFbDesc.setTextColor(0xFFCBD5E1);
        tvFbDesc.setPadding(0, dpToPx(4), 0, dpToPx(12));
        cardFeedback.addView(tvFbDesc);

        LinearLayout fbButtonsRow = new LinearLayout(this);
        fbButtonsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnGithubIssues = createDialogActionButton("🐞 GitHub Issues", 0xFF334155, v -> openWebUrl("https://github.com/heyhacene/keotv/issues"));
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        ghLp.setMarginEnd(dpToPx(8));
        fbButtonsRow.addView(btnGithubIssues, ghLp);

        TextView btnEmail = createDialogActionButton("📧 Par Email", 0xFF047857, v -> {
            try {
                Intent emailIntent = new Intent(Intent.ACTION_SENDTO);
                emailIntent.setData(Uri.parse("mailto:heyhacene@gmail.com"));
                emailIntent.putExtra(Intent.EXTRA_SUBJECT, "[KeoTV Android] Retour & Suggestions");
                startActivity(Intent.createChooser(emailIntent, "Envoyer un email"));
            } catch (Exception e) {
                openWebUrl("mailto:heyhacene@gmail.com");
            }
        });
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        fbButtonsRow.addView(btnEmail, emLp);

        cardFeedback.addView(fbButtonsRow);
        content.addView(cardFeedback);

        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        final AlertDialog dialog = builder.setView(root).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        // Bottom Close button
        TextView btnClose = new TextView(this);
        btnClose.setText("Fermer");
        btnClose.setTextSize(13f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(0xFF94A3B8);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dpToPx(16), dpToPx(10), dpToPx(16), dpToPx(10));
        btnClose.setFocusable(true);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xFF1E293B);
        closeBg.setCornerRadius(dpToPx(8));
        btnClose.setBackground(closeBg);
        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnClose.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btnClose.getBackground();
            if (hasFocus) {
                d.setColor(0xFF334155);
                d.setStroke(dpToPx(2), Color.WHITE);
                btnClose.setTextColor(Color.WHITE);
            } else {
                d.setColor(0xFF1E293B);
                d.setStroke(0, Color.TRANSPARENT);
                btnClose.setTextColor(0xFF94A3B8);
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dpToPx(12);
        root.addView(btnClose, closeLp);

        dialog.setOnDismissListener(d -> {
            if (returnToSettingsIndex >= 0) {
                showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private TextView createDialogActionButton(String label, int bgColor, View.OnClickListener onClick) {
        final TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(11.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Color.WHITE);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dpToPx(8));
        btn.setBackground(bg);
        btn.setOnClickListener(onClick);

        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) btn.getBackground();
            if (hasFocus) {
                d.setStroke(dpToPx(2), Color.WHITE);
                btn.setScaleX(1.05f);
                btn.setScaleY(1.05f);
            } else {
                d.setStroke(0, Color.TRANSPARENT);
                btn.setScaleX(1.0f);
                btn.setScaleY(1.0f);
            }
        });
        btn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                btn.performClick();
                return true;
            }
            return false;
        });
        return btn;
    }

    private long getParentalLockoutRemainingSec() {
        SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        long until = prefs.getLong("parental_lockout_until", 0L);
        long diff = until - System.currentTimeMillis();
        return diff > 0 ? ((diff + 999L) / 1000L) : 0L;
    }

    private String recordParentalFailure() {
        SharedPreferences prefs = getSharedPreferences("keotv_prefs", MODE_PRIVATE);
        int fails = prefs.getInt("parental_failed_attempts", 0) + 1;
        SharedPreferences.Editor ed = prefs.edit().putInt("parental_failed_attempts", fails);
        if (fails >= 5) {
            int power = Math.min(fails - 5, 4);
            long lockSec = 30L * (1L << power); // 30s, 60s, 120s, 240s, max 480s
            ed.putLong("parental_lockout_until", System.currentTimeMillis() + (lockSec * 1000L));
            ed.apply();
            return "Trop d'essais incorrects. Réessayez dans " + lockSec + " secondes.";
        }
        ed.apply();
        int left = 5 - fails;
        return "Code PIN incorrect (" + left + " essai" + (left > 1 ? "s" : "") + " restant" + (left > 1 ? "s" : "") + ").";
    }

    private void resetParentalFailures() {
        getSharedPreferences("keotv_prefs", MODE_PRIVATE).edit()
                .putInt("parental_failed_attempts", 0)
                .putLong("parental_lockout_until", 0L)
                .apply();
    }

    private void showParentalControlDialog() {
        showParentalControlDialog(-1);
    }

    private void showParentalControlDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;
        final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
        final String savedPin = db.getSetting("parental_pin", "");
        final boolean isLocked = "true".equals(db.getSetting("parental_locked", "false"));
        final boolean[] openingPinDialog = new boolean[]{false};

        if (savedPin.isEmpty()) {
            // Première configuration : obliger à définir un PIN personnel (jamais 0000)
            LinearLayout setupLayout = new LinearLayout(this);
            setupLayout.setOrientation(LinearLayout.VERTICAL);
            setupLayout.setPadding(32, 24, 32, 24);

            TextView tvSetupInfo = new TextView(this);
            tvSetupInfo.setText("Choisissez votre code PIN parental personnel (4 à 8 chiffres, autre que 0000) pour verrouiller les bouquets adultes :");
            tvSetupInfo.setTextColor(0xFFCBD5E1);
            tvSetupInfo.setTextSize(12);
            tvSetupInfo.setPadding(0, 0, 0, 16);
            setupLayout.addView(tvSetupInfo);

            final EditText etPin1 = new EditText(this);
            etPin1.setHint("Nouveau code PIN (4 à 8 chiffres)");
            etPin1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            setupLayout.addView(etPin1);

            final EditText etPin2 = new EditText(this);
            etPin2.setHint("Confirmer le code PIN");
            etPin2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            setupLayout.addView(etPin2);

            AlertDialog setupDialog = new AlertDialog.Builder(this)
                    .setTitle("🛡️ Configurer le Code PIN Parental")
                    .setView(setupLayout)
                    .setPositiveButton("Enregistrer & Verrouiller", (d, w) -> {
                        String p1 = etPin1.getText().toString().trim();
                        String p2 = etPin2.getText().toString().trim();
                        if (p1.length() < 4 || p1.length() > 8 || !p1.matches("\\d+")) {
                            Toast.makeText(this, "Le code PIN doit contenir entre 4 et 8 chiffres.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if ("0000".equals(p1)) {
                            Toast.makeText(this, "Par sécurité, 0000 n'est pas autorisé.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!p1.equals(p2)) {
                            Toast.makeText(this, "Les deux codes PIN ne correspondent pas.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        db.setSetting("parental_pin", SecureVault.hashPin(p1));
                        db.setSetting("parental_locked", "true");
                        resetParentalFailures();
                        Toast.makeText(this, "Code PIN enregistré et bouquets adultes verrouillés.", Toast.LENGTH_SHORT).show();
                        loadLocalData();
                    })
                    .setNegativeButton("Annuler", null)
                    .create();
            setupDialog.setOnDismissListener(d -> {
                if (returnToSettingsIndex >= 0) {
                    showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    restoreFocusSnapshot(snap);
                }
            });
            setupDialog.show();
            return;
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 24, 32, 24);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Statut actuel : " + (isLocked ? "🔒 BOUQUETS ADULTES VERROUILLÉS" : "🔓 DÉVERROUILLÉ") + "\n\nEntrez votre code PIN parental :");
        tvInfo.setTextColor(0xFFCBD5E1);
        tvInfo.setTextSize(12);
        tvInfo.setPadding(0, 0, 0, 16);
        layout.addView(tvInfo);

        final EditText etPin = new EditText(this);
        etPin.setHint("Code PIN");
        etPin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etPin);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("🛡️ Contrôle Parental")
                .setView(layout)
                .setPositiveButton(isLocked ? "Déverrouiller" : "Verrouiller", (d, w) -> {
                    long remainSec = getParentalLockoutRemainingSec();
                    if (remainSec > 0) {
                        Toast.makeText(this, "Accès bloqué temporairement. Réessayez dans " + remainSec + " s.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String entered = etPin.getText().toString().trim();
                    if (SecureVault.verifyPin(entered, savedPin)) {
                        resetParentalFailures();
                        if (!SecureVault.isHashedPin(savedPin)) {
                            db.setSetting("parental_pin", SecureVault.hashPin(entered));
                        }
                        boolean newLocked = !isLocked;
                        db.setSetting("parental_locked", String.valueOf(newLocked));
                        Toast.makeText(this, newLocked ? "Bouquets adultes verrouillés" : "Bouquets adultes déverrouillés", Toast.LENGTH_SHORT).show();
                        loadLocalData();
                    } else {
                        Toast.makeText(this, recordParentalFailure(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("Changer le PIN", (d, w) -> {
                    openingPinDialog[0] = true;
                    showChangePinDialog(returnToSettingsIndex);
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (openingPinDialog[0]) return;
            if (returnToSettingsIndex >= 0) {
                showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private void showChangePinDialog() {
        showChangePinDialog(-1);
    }

    private void showChangePinDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;
        final String savedPin = db.getSetting("parental_pin", "");
        if (savedPin.isEmpty()) {
            showParentalControlDialog(returnToSettingsIndex);
            return;
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 24, 32, 24);

        final EditText etOld = new EditText(this);
        etOld.setHint("Ancien code PIN");
        etOld.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etOld);

        final EditText etNew = new EditText(this);
        etNew.setHint("Nouveau code PIN (4 à 8 chiffres)");
        etNew.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etNew);

        final EditText etConfirm = new EditText(this);
        etConfirm.setHint("Confirmer le nouveau code PIN");
        etConfirm.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        layout.addView(etConfirm);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Modifier le Code PIN Parental")
                .setView(layout)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    long remainSec = getParentalLockoutRemainingSec();
                    if (remainSec > 0) {
                        Toast.makeText(this, "Accès bloqué temporairement. Réessayez dans " + remainSec + " s.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String oldP = etOld.getText().toString().trim();
                    String newP = etNew.getText().toString().trim();
                    String confP = etConfirm.getText().toString().trim();
                    if (!SecureVault.verifyPin(oldP, savedPin)) {
                        Toast.makeText(this, recordParentalFailure(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (newP.length() < 4 || newP.length() > 8 || !newP.matches("\\d+")) {
                        Toast.makeText(this, "Le nouveau PIN doit contenir 4 à 8 chiffres.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if ("0000".equals(newP)) {
                        Toast.makeText(this, "Par sécurité, 0000 n'est pas autorisé.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!newP.equals(confP)) {
                        Toast.makeText(this, "La confirmation ne correspond pas.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    resetParentalFailures();
                    db.setSetting("parental_pin", SecureVault.hashPin(newP));
                    Toast.makeText(this, "Code PIN mis à jour avec succès !", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (returnToSettingsIndex >= 0) {
                showParentalControlDialog(returnToSettingsIndex);
            }
        });
        dialog.show();
    }

    // Appui long sur OK (ou touche Menu) sur une chaîne : proposer de la masquer
    private void showChannelOptionsDialog(final KeoDatabase.ChannelItem item) {
        if (item == null || item.id == null || isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle(item.name != null ? item.name : "Chaîne")
                .setMessage("Masquer cette chaîne ? Elle n'apparaîtra plus dans les listes.\n\nPour la réafficher : Paramètres > Chaînes masquées.")
                .setPositiveButton("🙈 Masquer", (d, w) -> {
                    final String hideId = item.id;
                    final String hideGroup = item.groupId;
                    final String hideName = item.name;
                    new Thread(() -> {
                        try {
                            db.hideChannel(hideId, hideGroup);
                            pushAccountsToCloud(false);
                        } catch (Throwable t) {
                            Log.e(TAG, "hideChannel failed", t);
                        }
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            pendingPostLoadFocusZone = "channels";
                            Toast.makeText(MainActivity.this, "Chaîne masquée : " + (hideName != null ? hideName : ""), Toast.LENGTH_SHORT).show();
                            loadLocalData();
                        });
                    }).start();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    // Paramètres > Chaînes masquées : liste des chaînes masquées, sélection = réafficher
    private void showHiddenChannelsDialog(final int returnToSettingsIndex) {
        final List<String[]> hidden = db.getHiddenChannels();
        if (hidden.isEmpty()) {
            Toast.makeText(this, "Aucune chaîne masquée", Toast.LENGTH_SHORT).show();
            showSettingsDialog(returnToSettingsIndex);
            return;
        }
        final String[] labels = new String[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) {
            String[] h = hidden.get(i);
            String name = (h[1] != null && !h[1].isEmpty()) ? h[1] : "(chaîne absente de la playlist)";
            labels[i] = "👁 " + name + ((h[2] != null && !h[2].isEmpty()) ? "  —  " + h[2] : "");
        }
        final boolean[] keepOpen = new boolean[]{false};
        AlertDialog hDialog = new AlertDialog.Builder(this)
                .setTitle("🙈 Chaînes masquées (" + hidden.size() + ") — sélectionnez pour réafficher")
                .setItems(labels, (d, which) -> {
                    keepOpen[0] = true;
                    db.unhideChannel(hidden.get(which)[0]);
                    pushAccountsToCloud(false);
                    loadLocalData();
                    Toast.makeText(this, "Chaîne réaffichée", Toast.LENGTH_SHORT).show();
                    showHiddenChannelsDialog(returnToSettingsIndex);
                })
                .setNeutralButton("Tout réafficher", (d, w) -> {
                    keepOpen[0] = true;
                    db.unhideAllChannels();
                    pushAccountsToCloud(false);
                    loadLocalData();
                    Toast.makeText(this, "Toutes les chaînes sont réaffichées", Toast.LENGTH_SHORT).show();
                    showSettingsDialog(returnToSettingsIndex);
                })
                .setNegativeButton("Retour", null)
                .create();
        hDialog.setOnDismissListener(d -> {
            if (!keepOpen[0]) showSettingsDialog(returnToSettingsIndex);
        });
        hDialog.show();
    }

    private static String osdTimeoutLabel(String ms) {
        if ("0".equals(ms)) return "Toujours affichées";
        try {
            int sec = Integer.parseInt(ms.trim()) / 1000;
            return sec + " secondes" + (sec == 5 ? " (Standard)" : "");
        } catch (Exception e) {
            return "5 secondes (Standard)";
        }
    }

    private void showPlayerSettingsDialog() {
        showPlayerSettingsDialog(-1);
    }

    private void showPlayerSettingsDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;
        final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
        final SharedPreferences prefs = getSharedPreferences("keotv_player_prefs", MODE_PRIVATE);
        boolean hwAccel = prefs.getBoolean("hw_accel", true);
        String bufferSize = prefs.getString("buffer_sec", "15");
        final boolean[] openingBufferDialog = new boolean[]{false};
        final String osdMs = prefs.getString("osd_timeout_sec", "5000");

        String[] options = {
                "Accélération Matérielle : " + (hwAccel ? "✅ Activée" : "❌ Désactivée"),
                "Tampon de diffusion : " + bufferSize + " secondes (Recommandé: 15s)",
                "Durée d'affichage des infos : " + osdTimeoutLabel(osdMs)
        };

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("📺 Préférences Lecteur Vidéo (Media3 ExoPlayer)")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        prefs.edit().putBoolean("hw_accel", !hwAccel).apply();
                        pushAccountsToCloud(false);
                        Toast.makeText(this, "Accélération matérielle : " + (!hwAccel ? "Activée" : "Désactivée"), Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        openingBufferDialog[0] = true;
                        String[] buffers = {"5 secondes (Faible latence)", "15 secondes (Standard)", "30 secondes (Connexion lente)"};
                        AlertDialog bDialog = new AlertDialog.Builder(this)
                                .setTitle("Taille du Tampon Vidéo")
                                .setItems(buffers, (bd, bw) -> {
                                    String val = bw == 0 ? "5" : (bw == 1 ? "15" : "30");
                                    prefs.edit().putString("buffer_sec", val).apply();
                                    pushAccountsToCloud(false);
                                    Toast.makeText(this, "Tampon défini à " + val + " secondes", Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton("Retour", null)
                                .create();
                        bDialog.setOnDismissListener(bd -> showPlayerSettingsDialog(returnToSettingsIndex));
                        bDialog.show();
                    } else if (which == 2) {
                        openingBufferDialog[0] = true;
                        final String[] osdLabels = {"3 secondes", "5 secondes (Standard)", "10 secondes", "15 secondes", "30 secondes", "Toujours affichées"};
                        final String[] osdValues = {"3000", "5000", "10000", "15000", "30000", "0"};
                        AlertDialog oDialog = new AlertDialog.Builder(this)
                                .setTitle("Durée d'affichage des infos du lecteur")
                                .setItems(osdLabels, (od, ow) -> {
                                    prefs.edit().putString("osd_timeout_sec", osdValues[ow]).apply();
                                    pushAccountsToCloud(false);
                                    Toast.makeText(this, "Durée d'affichage : " + osdLabels[ow], Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton("Retour", null)
                                .create();
                        oDialog.setOnDismissListener(od -> showPlayerSettingsDialog(returnToSettingsIndex));
                        oDialog.show();
                    }
                })
                .setNegativeButton("Fermer", null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (openingBufferDialog[0]) return;
            if (returnToSettingsIndex >= 0) {
                showSettingsDialog(returnToSettingsIndex);
            } else if (snap != null) {
                restoreFocusSnapshot(snap);
            }
        });
        dialog.show();
    }

    private void showDiagnosticDialog() {
        showDiagnosticDialog(-1);
    }

    private void showDiagnosticDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        try {
            final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
            int liveCount = db.getChannelCount("live");
            int vodCount = db.getChannelCount("vod");
            int seriesCount = db.getChannelCount("series");
            int favCount = db.getFavoriteCount();
            List<KeoDatabase.PlaylistItem> allPls = db.getAllPlaylists();
            Map<String, int[]> countsByPl = db.getChannelCountsByPlaylist();

            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
            long maxMb = rt.maxMemory() / (1024 * 1024);

            StringBuilder msg = new StringBuilder();
            msg.append("📊 DIAGNOSTIC & SANTÉ DU SYSTÈME KEOTV\n\n");
            msg.append("• Version : Build ").append(UpdateManager.getAppVersionCode(this)).append(" (100% Natif Android)\n");
            msg.append("• Chaînes TV en direct : ").append(liveCount).append("\n");
            msg.append("• Films (VOD) : ").append(vodCount).append("\n");
            msg.append("• Séries : ").append(seriesCount).append("\n");
            msg.append("• Favoris enregistrés : ").append(favCount).append("\n");
            msg.append("• Offres IPTV configurées : ").append(allPls.size()).append("\n");
            for (KeoDatabase.PlaylistItem p : allPls) {
                int[] c = countsByPl.get(p.id);
                msg.append("   - ").append(p.name)
                        .append(" [").append("m3u".equalsIgnoreCase(p.type) ? "M3U" : "XTREAM").append("]")
                        .append(p.enabled ? " ✅" : " ⏸")
                        .append(c != null ? (" (" + c[0] + " TV, " + c[1] + " films, " + c[2] + " séries)") : "")
                        .append("\n");
            }
            msg.append("• Mémoire RAM : ").append(usedMb).append(" Mo / ").append(maxMb).append(" Mo\n");

            final boolean[] suppressRestore = new boolean[]{false};
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Diagnostic KeoTV")
                    .setMessage(msg.toString())
                    .setPositiveButton("Fermer", null)
                    .setNeutralButton("Purger Cache TV", (d, which) -> {
                        suppressRestore[0] = true;
                        db.purgeCache(true);
                        loadLocalData();
                        triggerSync();
                    })
                    .setNegativeButton("Réinitialisation Usine", (d, which) -> {
                        suppressRestore[0] = true;
                        performFactoryReset();
                    })
                    .create();
            dialog.setOnDismissListener(d -> {
                if (suppressRestore[0]) return;
                if (returnToSettingsIndex >= 0) {
                    showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show diagnostic dialog", t);
        }
    }

    private void performFactoryReset() {
        if (isFinishing() || isDestroyed()) return;

        try {
            new AlertDialog.Builder(this)
                    .setTitle("⚠️ Nettoyage et Réinitialisation Complète")
                    .setMessage("Voulez-vous réinitialiser complètement KeoTV à zéro ?\n\nToutes les chaînes, films, séries, comptes et paramètres en mémoire seront entièrement effacés.")
                    .setPositiveButton("Oui, tout effacer", (dialog, which) -> {
                        try {
                            db.purgeCache(false);
                            getSharedPreferences("keotv_prefs", MODE_PRIVATE).edit().clear().apply();
                            TlsTrust.clear(MainActivity.this);
                            selectedPlaylistFilterId = null;
                            activeChannel = null;
                            selectedCategory = null;
                            refreshPlaylistCacheAndPills();
                            loadLocalData();
                            if (tvHeaderSyncInfo != null) tvHeaderSyncInfo.setText("Aucun compte configuré");
                            if (tvStatusBadge != null) {
                                tvStatusBadge.setText("⚪ Réinitialisé");
                                tvStatusBadge.setBackgroundColor(0xFF1E293B);
                            }
                            Toast.makeText(MainActivity.this, "KeoTV a été remis à zéro avec succès.", Toast.LENGTH_LONG).show();
                            mainHandler.postDelayed(this::showCloudSyncDialog, 400);
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Erreur réinitialisation : " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Annuler", null)
                    .show();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show reset dialog", t);
        }
    }

    private void showLoginDialog() {
        showPlaylistsManagerDialog(-1);
    }

    private void showPlaylistsManagerDialog() {
        showPlaylistsManagerDialog(-1);
    }

    private void showPlaylistsManagerDialog(final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;

        try {
            final FocusSnapshot snap = returnToSettingsIndex < 0 ? captureCurrentFocusSnapshot() : null;
            final boolean[] suppressRestore = new boolean[]{false};

            List<KeoDatabase.PlaylistItem> playlists = db.getAllPlaylists();
            Map<String, int[]> countsMap = db.getChannelCountsByPlaylist();

            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dpToPx(20), dpToPx(18), dpToPx(20), dpToPx(16));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(dpToPx(16));
            rootBg.setStroke(dpToPx(1), 0xFF334155);
            root.setBackground(rootBg);

            // Header Row
            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(this);
            tvTitle.setText("📡 MES OFFRES IPTV (" + playlists.size() + ")");
            tvTitle.setTextSize(16.5f);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setTextColor(Color.WHITE);
            headerRow.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            Button btnSyncAll = createSmallActionButton("🔄 Tout synchro", 0xFF0284C7, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                triggerSync();
            });
            headerRow.addView(btnSyncAll);

            Button btnCloud = createSmallActionButton("☁️ Cloud", 0xFF1E293B, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                showCloudSyncDialog(returnToSettingsIndex);
            });
            LinearLayout.LayoutParams cloudLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cloudLp.setMarginStart(dpToPx(8));
            headerRow.addView(btnCloud, cloudLp);
            root.addView(headerRow);

            TextView tvSub = new TextView(this);
            tvSub.setText("Gérez plusieurs abonnements Xtream ou playlists M3U. Les favoris sont partagés entre toutes vos offres actives.");
            tvSub.setTextColor(0xFF94A3B8);
            tvSub.setTextSize(11.5f);
            tvSub.setPadding(0, dpToPx(4), 0, dpToPx(12));
            root.addView(tvSub);

            ScrollView sv = new ScrollView(this);
            LinearLayout listLayout = new LinearLayout(this);
            listLayout.setOrientation(LinearLayout.VERTICAL);

            if (playlists.isEmpty()) {
                TextView emptyTv = new TextView(this);
                emptyTv.setText("Aucune offre IPTV enregistrée pour le moment.\nAjoutez un abonnement Xtream ou une URL M3U ci-dessous, ou connectez-vous à votre compte Cloud.");
                emptyTv.setTextColor(0xFFCBD5E1);
                emptyTv.setTextSize(12.5f);
                emptyTv.setPadding(dpToPx(12), dpToPx(18), dpToPx(12), dpToPx(18));
                listLayout.addView(emptyTv);
            } else {
                for (final KeoDatabase.PlaylistItem pl : playlists) {
                    int accent = PlaylistManager.parseColorSafe(pl.colorHex);
                    boolean isM3u = "m3u".equalsIgnoreCase(pl.type);
                    int[] c = countsMap.get(pl.id);

                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));
                    GradientDrawable cardBg = new GradientDrawable();
                    cardBg.setColor(pl.enabled ? 0xFF162238 : 0xFF111827);
                    cardBg.setCornerRadius(dpToPx(12));
                    cardBg.setStroke(dpToPx(1), pl.enabled ? PlaylistManager.withAlpha(accent, 140) : 0xFF334155);
                    card.setBackground(cardBg);

                    // Top info row
                    LinearLayout topInfo = new LinearLayout(this);
                    topInfo.setOrientation(LinearLayout.HORIZONTAL);
                    topInfo.setGravity(Gravity.CENTER_VERTICAL);

                    View dot = new View(this);
                    GradientDrawable dotBg = new GradientDrawable();
                    dotBg.setShape(GradientDrawable.OVAL);
                    dotBg.setColor(accent);
                    dot.setBackground(dotBg);
                    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpToPx(10), dpToPx(10));
                    dotLp.setMarginEnd(dpToPx(8));
                    topInfo.addView(dot, dotLp);

                    TextView tvName = new TextView(this);
                    tvName.setText((pl.name != null && !pl.name.isEmpty()) ? pl.name : "Offre IPTV");
                    tvName.setTextColor(pl.enabled ? Color.WHITE : 0xFF94A3B8);
                    tvName.setTextSize(14f);
                    tvName.setTypeface(Typeface.DEFAULT_BOLD);
                    topInfo.addView(tvName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                    TextView tvTypeBadge = new TextView(this);
                    tvTypeBadge.setText(isM3u ? "M3U" : "XTREAM");
                    tvTypeBadge.setTextColor(accent);
                    tvTypeBadge.setTextSize(10f);
                    tvTypeBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    tvTypeBadge.setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2));
                    tvTypeBadge.setBackgroundColor(PlaylistManager.withAlpha(accent, 40));
                    topInfo.addView(tvTypeBadge);

                    TextView tvStateBadge = new TextView(this);
                    tvStateBadge.setText(pl.enabled ? "● Active" : "⏸ Désactivée");
                    tvStateBadge.setTextColor(pl.enabled ? 0xFF34D399 : 0xFF94A3B8);
                    tvStateBadge.setTextSize(10.5f);
                    tvStateBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    stLp.setMarginStart(dpToPx(8));
                    topInfo.addView(tvStateBadge, stLp);
                    card.addView(topInfo);

                    // Details line
                    String urlShown = isM3u ? (pl.m3uUrl != null && !pl.m3uUrl.isEmpty() ? pl.m3uUrl : pl.serverUrl) : pl.serverUrl;
                    StringBuilder sub = new StringBuilder();
                    sub.append(urlShown != null ? urlShown : "");
                    if (c != null) {
                        sub.append("  •  ").append(c[0]).append(" TV, ").append(c[1]).append(" films");
                        if (!isM3u) sub.append(", ").append(c[2]).append(" séries");
                    }
                    if (!isM3u && pl.expDate != null && !pl.expDate.isEmpty()) {
                        sub.append("  •  Exp: ").append(pl.expDate);
                    } else if (isM3u && pl.epgUrl != null && !pl.epgUrl.isEmpty()) {
                        sub.append("  •  EPG XMLTV configuré");
                    }
                    TextView tvMeta = new TextView(this);
                    tvMeta.setText(sub.toString());
                    tvMeta.setTextColor(0xFF94A3B8);
                    tvMeta.setTextSize(11f);
                    tvMeta.setMaxLines(2);
                    tvMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    tvMeta.setPadding(0, dpToPx(4), 0, dpToPx(8));
                    card.addView(tvMeta);

                    // Actions row
                    LinearLayout actRow = new LinearLayout(this);
                    actRow.setOrientation(LinearLayout.HORIZONTAL);
                    actRow.setGravity(Gravity.CENTER_VERTICAL);

                    Button btnSyncOne = createSmallActionButton("🔄 Synchro", 0xFF0369A1, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        if (!pl.enabled) {
                            db.setPlaylistEnabled(pl.id, true);
                        }
                        triggerSyncSingle(pl);
                    });
                    actRow.addView(btnSyncOne);

                    Button btnEdit = createSmallActionButton("✏️ Modifier", 0xFF1E293B, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        showAddOrEditPlaylistDialog(pl, returnToSettingsIndex);
                    });
                    LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    mLp.setMarginStart(dpToPx(6));
                    actRow.addView(btnEdit, mLp);

                    Button btnToggle = createSmallActionButton(pl.enabled ? "⏸ Désactiver" : "▶ Activer", 0xFF1E293B, v -> {
                        suppressRestore[0] = true;
                        dialog.dismiss();
                        db.setPlaylistEnabled(pl.id, !pl.enabled);
                        refreshPlaylistCacheAndPills();
                        loadLocalData();
                        pushAccountsToCloud(false);
                        showPlaylistsManagerDialog(returnToSettingsIndex);
                    });
                    actRow.addView(btnToggle, new LinearLayout.LayoutParams(mLp));

                    Button btnDel = createSmallActionButton("🗑 Supprimer", 0xFF7F1D1D, v -> {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Supprimer « " + pl.name + " » ?")
                                .setMessage("Les chaînes et bouquets en cache de cette offre seront retirés de l'appareil.")
                                .setPositiveButton("Supprimer", (d2, w2) -> {
                                    suppressRestore[0] = true;
                                    dialog.dismiss();
                                    db.deletePlaylist(pl.id);
                                    if (pl.id.equals(selectedPlaylistFilterId)) selectedPlaylistFilterId = null;
                                    refreshPlaylistCacheAndPills();
                                    loadLocalData();
                                    pushAccountsToCloud(false);
                                    showPlaylistsManagerDialog(returnToSettingsIndex);
                                })
                                .setNegativeButton("Annuler", null)
                                .show();
                    });
                    actRow.addView(btnDel, new LinearLayout.LayoutParams(mLp));
                    card.addView(actRow);

                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cLp.bottomMargin = dpToPx(10);
                    listLayout.addView(card, cLp);
                }
            }

            sv.addView(listLayout);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
            root.addView(sv, svLp);

            // Bottom Footer Buttons
            LinearLayout footer = new LinearLayout(this);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.topMargin = dpToPx(10);

            Button btnAdd = createSmallActionButton("➕ Ajouter une offre IPTV", 0xFF0284C7, v -> {
                suppressRestore[0] = true;
                dialog.dismiss();
                showAddOrEditPlaylistDialog(null, returnToSettingsIndex);
            });
            footer.addView(btnAdd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            Button btnClose = createSmallActionButton("Fermer", 0xFF1E293B, v -> dialog.dismiss());
            LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clLp.setMarginStart(dpToPx(10));
            footer.addView(btnClose, clLp);
            root.addView(footer, fLp);

            dialog.setOnDismissListener(d -> {
                if (suppressRestore[0]) return;
                if (returnToSettingsIndex >= 0) {
                    showSettingsDialog(returnToSettingsIndex);
                } else if (snap != null) {
                    restoreFocusSnapshot(snap);
                }
            });
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setLayout(
                        Math.min(getResources().getDisplayMetrics().widthPixels - dpToPx(32), dpToPx(720)),
                        Math.min(getResources().getDisplayMetrics().heightPixels - dpToPx(32), dpToPx(560)));
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show playlists manager dialog", t);
        }
    }

    private Button createSmallActionButton(String text, final int bgColor, View.OnClickListener listener) {
        final Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(11f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setAllCaps(false);
        btn.setMinHeight(dpToPx(34));
        btn.setMinimumHeight(dpToPx(34));
        btn.setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
        btn.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dpToPx(8));
        bg.setStroke(dpToPx(1), 0xFF334155);
        btn.setBackground(bg);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable d = (GradientDrawable) v.getBackground();
            d.setStroke(dpToPx(hasFocus ? 2 : 1), hasFocus ? Color.WHITE : 0xFF334155);
        });
        btn.setOnClickListener(listener);
        return btn;
    }

    private void showAddOrEditPlaylistDialog(final KeoDatabase.PlaylistItem existing, final int returnToSettingsIndex) {
        if (isFinishing() || isDestroyed()) return;
        try {
            final boolean isEdit = (existing != null);
            final String[] selectedType = new String[]{(isEdit && "m3u".equalsIgnoreCase(existing.type)) ? "m3u" : "xtream"};
            final String[] selectedColor = new String[]{isEdit && existing.colorHex != null
                    ? existing.colorHex : PlaylistManager.pickNextColor(db.getAllPlaylists())};
            final boolean[] suppressReturn = new boolean[]{false};

            ScrollView sv = new ScrollView(this);
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(dpToPx(22), dpToPx(18), dpToPx(22), dpToPx(16));
            GradientDrawable rootBg = new GradientDrawable();
            rootBg.setColor(0xFF0F172A);
            rootBg.setCornerRadius(dpToPx(14));
            layout.setBackground(rootBg);
            sv.addView(layout);

            // Type toggle row: Xtream Codes vs Playlist M3U
            LinearLayout typeRow = new LinearLayout(this);
            typeRow.setOrientation(LinearLayout.HORIZONTAL);
            final Button btnTypeXtream = createSmallActionButton("📡 Xtream Codes", 0xFF0284C7, null);
            final Button btnTypeM3u = createSmallActionButton("🔗 Playlist M3U (URL)", 0xFF1E293B, null);
            LinearLayout.LayoutParams tLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tLp1.setMarginEnd(dpToPx(6));
            LinearLayout.LayoutParams tLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            typeRow.addView(btnTypeXtream, tLp1);
            typeRow.addView(btnTypeM3u, tLp2);
            layout.addView(typeRow);

            final EditText etName = new EditText(this);
            etName.setHint("Nom de l'offre (ex: Offre Maison, Backup Sport)");
            etName.setText(isEdit && existing.name != null ? existing.name : "");
            etName.setTextColor(Color.WHITE);
            etName.setHintTextColor(0xFF94A3B8);
            etName.setTextSize(13f);
            layout.addView(etName);

            // Color swatch picker
            TextView tvColorLbl = new TextView(this);
            tvColorLbl.setText("Couleur d'identification :");
            tvColorLbl.setTextColor(0xFF94A3B8);
            tvColorLbl.setTextSize(11f);
            tvColorLbl.setPadding(0, dpToPx(8), 0, dpToPx(4));
            layout.addView(tvColorLbl);

            LinearLayout colorRow = new LinearLayout(this);
            colorRow.setOrientation(LinearLayout.HORIZONTAL);
            final List<View> swatchViews = new ArrayList<>();
            for (final String hex : PlaylistManager.PALETTE) {
                final View swatch = new View(this);
                swatch.setFocusable(true);
                swatch.setClickable(true);
                final int cInt = PlaylistManager.parseColorSafe(hex);
                GradientDrawable swBg = new GradientDrawable();
                swBg.setShape(GradientDrawable.OVAL);
                swBg.setColor(cInt);
                swBg.setStroke(dpToPx(hex.equalsIgnoreCase(selectedColor[0]) ? 3 : 1),
                        hex.equalsIgnoreCase(selectedColor[0]) ? Color.WHITE : 0xFF334155);
                swatch.setBackground(swBg);
                swatch.setTag(hex);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dpToPx(26), dpToPx(26));
                sLp.setMarginEnd(dpToPx(10));
                swatch.setOnClickListener(v -> {
                    selectedColor[0] = hex;
                    for (View svItem : swatchViews) {
                        boolean sel = hex.equalsIgnoreCase((String) svItem.getTag());
                        GradientDrawable d = (GradientDrawable) svItem.getBackground();
                        d.setStroke(dpToPx(sel ? 3 : 1), sel ? Color.WHITE : 0xFF334155);
                    }
                });
                swatch.setOnFocusChangeListener((v, hasFocus) -> {
                    boolean sel = hex.equalsIgnoreCase(selectedColor[0]);
                    GradientDrawable d = (GradientDrawable) v.getBackground();
                    d.setStroke(dpToPx(hasFocus || sel ? 3 : 1), (hasFocus || sel) ? Color.WHITE : 0xFF334155);
                });
                swatchViews.add(swatch);
                colorRow.addView(swatch, sLp);
            }
            layout.addView(colorRow);

            // Xtream fields container
            final LinearLayout xtreamContainer = new LinearLayout(this);
            xtreamContainer.setOrientation(LinearLayout.VERTICAL);

            final EditText etUrl = new EditText(this);
            etUrl.setHint("URL du serveur (ex: http://domaine.xyz:8080)");
            etUrl.setText(isEdit && existing.serverUrl != null && !"m3u".equalsIgnoreCase(existing.type) ? existing.serverUrl : "");
            etUrl.setTextColor(Color.WHITE);
            etUrl.setHintTextColor(0xFF94A3B8);
            etUrl.setTextSize(13f);
            xtreamContainer.addView(etUrl);

            final EditText etUser = new EditText(this);
            etUser.setHint("Identifiant Xtream");
            etUser.setText(isEdit && existing.username != null ? existing.username : "");
            etUser.setTextColor(Color.WHITE);
            etUser.setHintTextColor(0xFF94A3B8);
            etUser.setTextSize(13f);
            xtreamContainer.addView(etUser);

            final EditText etPass = new EditText(this);
            etPass.setHint("Mot de passe Xtream");
            etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etPass.setText(isEdit && existing.password != null ? existing.password : "");
            etPass.setTextColor(Color.WHITE);
            etPass.setHintTextColor(0xFF94A3B8);
            etPass.setTextSize(13f);
            xtreamContainer.addView(etPass);
            layout.addView(xtreamContainer);

            // M3U fields container
            final LinearLayout m3uContainer = new LinearLayout(this);
            m3uContainer.setOrientation(LinearLayout.VERTICAL);

            final EditText etM3uUrl = new EditText(this);
            etM3uUrl.setHint("URL du fichier M3U (ex: https://.../playlist.m3u)");
            String preM3u = "";
            if (isEdit && "m3u".equalsIgnoreCase(existing.type)) {
                preM3u = (existing.m3uUrl != null && !existing.m3uUrl.isEmpty()) ? existing.m3uUrl : (existing.serverUrl != null ? existing.serverUrl : "");
            }
            etM3uUrl.setText(preM3u);
            etM3uUrl.setTextColor(Color.WHITE);
            etM3uUrl.setHintTextColor(0xFF94A3B8);
            etM3uUrl.setTextSize(13f);
            m3uContainer.addView(etM3uUrl);

            final EditText etEpgUrl = new EditText(this);
            etEpgUrl.setHint("URL EPG XMLTV (facultatif)");
            etEpgUrl.setText(isEdit && existing.epgUrl != null ? existing.epgUrl : "");
            etEpgUrl.setTextColor(Color.WHITE);
            etEpgUrl.setHintTextColor(0xFF94A3B8);
            etEpgUrl.setTextSize(13f);
            m3uContainer.addView(etEpgUrl);
            layout.addView(m3uContainer);

            // HTTP Security warning
            final TextView tvHttpWarn = new TextView(this);
            tvHttpWarn.setText("⚠️ Connexion non chiffrée (http) : utilisez https si votre fournisseur le propose.");
            tvHttpWarn.setTextColor(0xFFFBBF24);
            tvHttpWarn.setTextSize(11f);
            tvHttpWarn.setPadding(0, dpToPx(6), 0, dpToPx(6));
            layout.addView(tvHttpWarn);

            final Runnable syncModeUi = () -> {
                boolean isM3uMode = "m3u".equals(selectedType[0]);
                xtreamContainer.setVisibility(isM3uMode ? View.GONE : View.VISIBLE);
                m3uContainer.setVisibility(isM3uMode ? View.VISIBLE : View.GONE);
                ((GradientDrawable) btnTypeXtream.getBackground()).setColor(isM3uMode ? 0xFF1E293B : 0xFF0284C7);
                ((GradientDrawable) btnTypeM3u.getBackground()).setColor(isM3uMode ? 0xFF0284C7 : 0xFF1E293B);
                String u = (isM3uMode ? etM3uUrl.getText() : etUrl.getText()).toString().trim().toLowerCase(Locale.ROOT);
                tvHttpWarn.setVisibility(!u.isEmpty() && !u.startsWith("https://") ? View.VISIBLE : View.GONE);
            };
            syncModeUi.run();

            btnTypeXtream.setOnClickListener(v -> {
                selectedType[0] = "xtream";
                syncModeUi.run();
            });
            btnTypeM3u.setOnClickListener(v -> {
                selectedType[0] = "m3u";
                syncModeUi.run();
            });
            TextWatcher httpWatcher = new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) { syncModeUi.run(); }
            };
            etUrl.addTextChangedListener(httpWatcher);
            etM3uUrl.addTextChangedListener(httpWatcher);

            AlertDialog dlg = new AlertDialog.Builder(this)
                    .setTitle(isEdit ? "✏️ Modifier l'offre IPTV" : "➕ Ajouter une offre IPTV")
                    .setView(sv)
                    .setPositiveButton("Enregistrer & Synchro", (d, w) -> {
                        boolean isM3uMode = "m3u".equals(selectedType[0]);
                        String name = etName.getText().toString().trim();
                        KeoDatabase.PlaylistItem item = new KeoDatabase.PlaylistItem();
                        item.id = isEdit ? existing.id : (db.getAllPlaylists().isEmpty() && !isM3uMode ? "active_xtream" : PlaylistManager.generatePlaylistId());
                        item.type = selectedType[0];
                        item.colorHex = selectedColor[0];
                        item.enabled = !isEdit || existing.enabled;
                        item.sortOrder = isEdit ? existing.sortOrder : db.getAllPlaylists().size();

                        if (isM3uMode) {
                            String m3u = etM3uUrl.getText().toString().trim();
                            if (m3u.isEmpty()) {
                                Toast.makeText(MainActivity.this, "L'URL M3U est requise", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            item.name = name.isEmpty() ? "Playlist M3U" : name;
                            item.serverUrl = m3u;
                            item.m3uUrl = m3u;
                            item.epgUrl = etEpgUrl.getText().toString().trim();
                            item.username = "";
                            item.password = "";
                        } else {
                            String url = etUrl.getText().toString().trim();
                            String user = etUser.getText().toString().trim();
                            String pass = etPass.getText().toString().trim();
                            if (url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                                Toast.makeText(MainActivity.this, "Serveur, identifiant et mot de passe requis", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            item.name = name.isEmpty() ? "Abonnement Xtream" : name;
                            item.serverUrl = url;
                            item.username = user;
                            item.password = pass;
                        }

                        suppressReturn[0] = true;
                        db.savePlaylist(item);
                        refreshPlaylistCacheAndPills();
                        pushAccountsToCloud(false);
                        triggerSyncSingle(item);
                    })
                    .setNegativeButton("Retour", null)
                    .create();
            dlg.setOnDismissListener(d -> {
                if (!suppressReturn[0]) {
                    showPlaylistsManagerDialog(returnToSettingsIndex);
                }
            });
            dlg.show();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show add/edit playlist dialog", t);
        }
    }

    // --- RECYCLER VIEW ADAPTERS ---

    private String formatCategoryNameWithIcon(String name, String type) {
        if (name == null) return "";
        if (name.startsWith("⭐") || name.startsWith("📺") || name.startsWith("🎬") ||
            name.startsWith("🍿") || name.startsWith("⚽") || name.startsWith("🔄") || name.startsWith("🇫🇷")) {
            return name;
        }

        String upper = name.toUpperCase(Locale.ROOT);
        String icon;

        if (upper.contains("FAVORI")) {
            icon = "⭐ ";
        } else if (upper.contains("SPORT") || upper.contains("FOOT") || upper.contains("BEIN") ||
                   upper.contains("CANAL+ SPORT") || upper.contains("RMC") || upper.contains("LIGUE") ||
                   upper.contains("EUROSPORT") || upper.contains("DAZN") || upper.contains("FORMULA") ||
                   upper.contains("F1") || upper.contains("MOTO") || upper.contains("NBA")) {
            icon = "⚽ ";
        } else if (upper.contains("CINEMA") || upper.contains("FILM") || upper.contains("ACTION") ||
                   upper.contains("COMEDIE") || upper.contains("THRILLER") || upper.contains("HORREUR") ||
                   upper.contains("BOX OFFICE") || upper.contains("MARVEL") || upper.contains("DISNEY+ FILM")) {
            icon = "🎬 ";
        } else if (upper.contains("SERIE") || upper.contains("NETFLIX") || upper.contains("AMAZON") ||
                   upper.contains("DISNEY") || upper.contains("HBO") || upper.contains("APPLE") ||
                   upper.contains("PARAMOUNT") || upper.contains("CANAL+ SERIES")) {
            icon = "🍿 ";
        } else if (upper.contains("ENFANT") || upper.contains("JEUNESSE") || upper.contains("KIDS") ||
                   upper.contains("CARTOON") || upper.contains("ANIMATION") || upper.contains("GULLI") ||
                   upper.contains("DISNEY JR") || upper.contains("NICKELODEON")) {
            icon = "🧒 ";
        } else if (upper.contains("DOC") || upper.contains("DISCOVERY") || upper.contains("PLANETE") ||
                   upper.contains("NATIONAL GEO") || upper.contains("HISTOIRE") || upper.contains("SCIENCE")) {
            icon = "🌍 ";
        } else if (upper.contains("NEWS") || upper.contains("INFO") || upper.contains("BFM") ||
                   upper.contains("LCI") || upper.contains("CNEWS") || upper.contains("FRANCE 24")) {
            icon = "📰 ";
        } else if (upper.contains("MUSIC") || upper.contains("MTV") || upper.contains("TRACE") ||
                   upper.contains("MEZZO") || upper.contains("CONCERT") || upper.contains("RADIO")) {
            icon = "🎵 ";
        } else if (upper.contains("FRANCE") || upper.contains("FR |") || upper.contains("TNT") ||
                   upper.contains("GENERALISTE")) {
            icon = "🇫🇷 ";
        } else if (upper.contains("BELGIQUE") || upper.contains("BE |")) {
            icon = "🇧🇪 ";
        } else if (upper.contains("SUISSE") || upper.contains("CH |")) {
            icon = "🇨🇭 ";
        } else if (upper.contains("ESPAGNE") || upper.contains("ES |")) {
            icon = "🇪🇸 ";
        } else if (upper.contains("ITALIE") || upper.contains("IT |")) {
            icon = "🇮🇹 ";
        } else if (upper.contains("PORTUGAL") || upper.contains("PT |")) {
            icon = "🇵🇹 ";
        } else if (upper.contains("ARAB") || upper.contains("AR |")) {
            icon = "🇸🇦 ";
        } else if (upper.contains("4K") || upper.contains("UHD")) {
            icon = "💎 ";
        } else if ("vod".equals(type)) {
            icon = "🎬 ";
        } else if ("series".equals(type)) {
            icon = "🍿 ";
        } else if ("replay".equals(type)) {
            icon = "🔄 ";
        } else {
            icon = "📺 ";
        }

        return icon + name;
    }

    private class CategoriesAdapter extends RecyclerView.Adapter<CategoriesAdapter.ViewHolder> {
        private final List<KeoDatabase.CategoryItem> items = new ArrayList<>();
        private int selectedPos = 0;

        public void setItems(List<KeoDatabase.CategoryItem> newItems) {
            items.clear();
            items.addAll(newItems);
            selectedPos = 0;
            notifyDataSetChanged();
        }

        public int getSelectedPos() {
            return selectedPos;
        }

        public void setSelectedPos(int pos) {
            int old = this.selectedPos;
            this.selectedPos = pos;
            if (recyclerCategories != null) {
                if (old >= 0 && old != pos) {
                    RecyclerView.ViewHolder oldVh = recyclerCategories.findViewHolderForAdapterPosition(old);
                    if (oldVh != null) oldVh.itemView.setSelected(false);
                }
                if (pos >= 0) {
                    RecyclerView.ViewHolder newVh = recyclerCategories.findViewHolderForAdapterPosition(pos);
                    if (newVh != null) newVh.itemView.setSelected(true);
                }
            }
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_category, parent, false);
            v.setMinimumHeight(dpToPx(40));
            if (parent instanceof RecyclerView) {
                RecyclerView.LayoutManager lm = ((RecyclerView) parent).getLayoutManager();
                if (lm != null && lm.canScrollHorizontally()) {
                    ViewGroup.LayoutParams lp = v.getLayoutParams();
                    if (lp != null) {
                        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                        v.setLayoutParams(lp);
                    }
                }
            }
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            KeoDatabase.CategoryItem item = items.get(position);
            holder.tvName.setText(formatCategoryNameWithIcon(item.name, item.type));
            holder.tvCount.setText(String.valueOf(item.count));
            holder.itemView.setSelected(selectedPos == position);
            if (holder.dotPlaylist != null) {
                KeoDatabase.PlaylistItem pl = (item.playlistId != null) ? playlistLookup.get(item.playlistId) : null;
                boolean showDot = enabledPlaylistsCount >= 2 && selectedPlaylistFilterId == null
                        && pl != null && !"grp_favs".equals(item.id)
                        && !"cat_vod_for_you".equals(item.id) && !"cat_series_for_you".equals(item.id);
                if (showDot) {
                    holder.dotPlaylist.setVisibility(View.VISIBLE);
                    holder.dotDrawable.setColor(PlaylistManager.parseColorSafe(pl.colorHex));
                } else {
                    holder.dotPlaylist.setVisibility(View.GONE);
                }
            }

            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    setSelectedPos(pos);
                    pendingCategoryToLoad = null;
                    mainHandler.removeCallbacks(categoryDebounceRunnable);
                    wantFocusChannelsOnCategoryLoad = true;
                    selectCategory(item);
                }
            });

            holder.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        setSelectedPos(pos);
                        selectCategoryDebounced(item);
                    }
                }
            });

            holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) pos = position;
                    int total = items.size();

                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        return handleCategoryCarouselDown(pos, total);
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        return handleCategoryCarouselUp(pos, total);
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        focusActiveSidebarButton();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (event.getRepeatCount() == 0) {
                            if (pendingCategoryToLoad != null) {
                                KeoDatabase.CategoryItem catToLoad = pendingCategoryToLoad;
                                pendingCategoryToLoad = null;
                                mainHandler.removeCallbacks(categoryDebounceRunnable);
                                wantFocusChannelsOnCategoryLoad = true;
                                selectCategory(catToLoad);
                            } else if (channelsAdapter != null && channelsAdapter.getItemCount() > 0) {
                                focusChannelsList();
                            } else {
                                wantFocusChannelsOnCategoryLoad = true;
                            }
                        }
                        return true;
                    }
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            View dotPlaylist;
            final GradientDrawable dotDrawable = new GradientDrawable();
            TextView tvName, tvCount;
            ViewHolder(View v) {
                super(v);
                dotPlaylist = v.findViewById(R.id.view_category_playlist_dot);
                dotDrawable.setShape(GradientDrawable.OVAL);
                if (dotPlaylist != null) {
                    dotPlaylist.setBackground(dotDrawable);
                }
                tvName = v.findViewById(R.id.tv_category_name);
                tvCount = v.findViewById(R.id.tv_category_count);
            }
        }
    }

    private class ChannelsAdapter extends RecyclerView.Adapter<ChannelsAdapter.ViewHolder> {
        public static final int VIEW_TYPE_LIVE = 0;
        public static final int VIEW_TYPE_VOD_GRID = 1;

        private final List<KeoDatabase.ChannelItem> items = new ArrayList<>();
        private int selectedPos = 0;
        private boolean isVodGrid = false;
        private int gridSpanCount = 5;
        private RecyclerView attachedRecyclerView = null;

        @Override
        public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
            super.onAttachedToRecyclerView(recyclerView);
            this.attachedRecyclerView = recyclerView;
        }

        public RecyclerView getTargetRecyclerView() {
            if (attachedRecyclerView != null) return attachedRecyclerView;
            if ("search".equals(currentType)) return recyclerSearchResults;
            return recyclerChannels;
        }

        public void setVodGridMode(boolean enabled, int spanCount) {
            int newSpan = spanCount > 0 ? spanCount : 5;
            if (this.isVodGrid == enabled && this.gridSpanCount == newSpan) {
                return;
            }
            this.isVodGrid = enabled;
            this.gridSpanCount = newSpan;
            notifyDataSetChanged();
        }

        public boolean isVodGrid() {
            return isVodGrid;
        }

        public void setItems(List<KeoDatabase.ChannelItem> newItems) {
            items.clear();
            items.addAll(newItems);
            selectedPos = 0;
            notifyDataSetChanged();
        }

        public void appendItems(List<KeoDatabase.ChannelItem> moreItems) {
            if (moreItems == null || moreItems.isEmpty()) return;
            int startPos = items.size();
            items.addAll(moreItems);
            notifyItemRangeInserted(startPos, moreItems.size());
        }

        public void notifyItemChangedById(String channelId) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id.equals(channelId)) {
                    notifyItemChanged(i);
                    break;
                }
            }
        }

        public int getPositionForId(String channelId) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id.equals(channelId)) {
                    return i;
                }
            }
            return -1;
        }

        public int getSelectedPos() {
            return selectedPos;
        }

        public void setSelectedPos(int pos) {
            int old = this.selectedPos;
            this.selectedPos = pos;
            RecyclerView rv = getTargetRecyclerView();
            if (rv != null) {
                if (old >= 0 && old != pos) {
                    RecyclerView.ViewHolder oldVh = rv.findViewHolderForAdapterPosition(old);
                    if (oldVh != null) oldVh.itemView.setSelected(false);
                }
                if (pos >= 0) {
                    RecyclerView.ViewHolder newVh = rv.findViewHolderForAdapterPosition(pos);
                    if (newVh != null) newVh.itemView.setSelected(true);
                }
            }
        }

        public List<KeoDatabase.ChannelItem> getItems() {
            return items;
        }

        @Override
        public int getItemViewType(int position) {
            if (isVodGrid) {
                return VIEW_TYPE_VOD_GRID;
            }
            return VIEW_TYPE_LIVE;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == VIEW_TYPE_VOD_GRID) {
                View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_vod_card, parent, false);
                return new ViewHolder(v, true);
            } else {
                View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_channel, parent, false);
                return new ViewHolder(v, false);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            KeoDatabase.ChannelItem item = items.get(position);
            holder.isTimelineMode = false;
            holder.pendingActivatePast = false;
            holder.pendingActivateFuture = false;
            holder.leftLongPressTriggered = false;
            if (holder.leftLongPressRunnable != null) {
                holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                holder.leftLongPressRunnable = null;
            }

            if (holder.isVod) {
                // --- VOD / SERIES POSTER CARD (TiviMate 7-Poster Grid) ---
                if (holder.tvTitle != null) {
                    holder.tvTitle.setText(item.name != null ? item.name : "");
                }
                if (holder.tvBadge != null) {
                    holder.tvBadge.setText(item.resolution != null && !item.resolution.isEmpty() ? item.resolution : "HD");
                }
                if (holder.tvFav != null) {
                    holder.tvFav.setVisibility(item.isFav ? View.VISIBLE : View.GONE);
                }
                if (holder.ivPoster != null) {
                    if (item.logo != null && !item.logo.isEmpty()) {
                        ImageLoader.load(holder.itemView.getContext(), item.logo, holder.ivPoster, R.drawable.bg_poster_placeholder);
                    } else {
                        holder.ivPoster.setImageResource(R.drawable.bg_poster_placeholder);
                    }
                }

                holder.itemView.setSelected(selectedPos == position);

                holder.itemView.setOnClickListener(v -> {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        selectedPos = pos;
                        selectChannel(item);
                        if ("series".equals(item.streamType)) {
                            showSeriesDetailDialog(item);
                        } else {
                            showMovieDetailDialog(item);
                        }
                    }
                });

                holder.itemView.setOnLongClickListener(v -> {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        selectedPos = pos;
                        selectChannel(item);
                        if ("series".equals(item.streamType)) {
                            showSeriesDetailDialog(item);
                        } else {
                            showMovieDetailDialog(item);
                        }
                        return true;
                    }
                    return false;
                });

                holder.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus) {
                        int pos = holder.getBindingAdapterPosition();
                        if (pos != RecyclerView.NO_POSITION) {
                            setSelectedPos(pos);
                            selectChannel(item);
                            updateVodHeroBanner(item, pos, items.size());
                        }
                    }
                });

                holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        int pos = holder.getBindingAdapterPosition();
                        if (pos == RecyclerView.NO_POSITION) return false;

                        int span = gridSpanCount > 0 ? gridSpanCount : 5;
                        int total = items.size();

                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            if (pos + 1 < total) {
                                focusRecyclerViewItem(getTargetRecyclerView(), pos + 1);
                            }
                            return true; // Strictly consume! Never let focus escape
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            if ("search".equals(currentType) || getTargetRecyclerView() == recyclerSearchResults) {
                                focusActiveSidebarButton();
                                return true;
                            }
                            if ((pos % span) == 0) {
                                // 1st item in row: return directly to bouquet list!
                                focusCategoriesList();
                            } else if (pos - 1 >= 0) {
                                focusRecyclerViewItem(getTargetRecyclerView(), pos - 1);
                            }
                            return true; // Strictly consume!
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            return handleCarouselDown(getTargetRecyclerView(), pos, total, true);
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            return handleCarouselUp(getTargetRecyclerView(), pos, total, true);
                        }
                    }
                    return false;
                });

            } else {
                // --- LIVE CHANNEL ROW (TiviMate Horizontal Timeline Row) ---
                holder.tvNum.setText(String.valueOf(position + 1));
                holder.tvName.setText(item.name);
                holder.tvRes.setText(item.resolution != null ? item.resolution : "HD");

                // Logo
                if (holder.ivLogo != null) {
                    if (item.logo != null && !item.logo.trim().isEmpty()) {
                        holder.ivLogo.setVisibility(View.VISIBLE);
                        ImageLoader.load(holder.itemView.getContext(), item.logo, holder.ivLogo);
                    } else {
                        holder.ivLogo.setVisibility(View.GONE);
                    }
                }

                // Favorite star badge
                if (holder.tvFavStar != null) {
                    holder.tvFavStar.setVisibility(item.isFav ? View.VISIBLE : View.GONE);
                }

                // Replay badge
                if (holder.tvReplayBadge != null) {
                    holder.tvReplayBadge.setVisibility(item.tvArchive == 1 ? View.VISIBLE : View.GONE);
                }

                // Resolution styling
                if ("4K".equalsIgnoreCase(item.resolution) || "UHD".equalsIgnoreCase(item.resolution)) {
                    holder.tvRes.setTextColor(0xFFF59E0B);
                    holder.tvRes.setBackgroundColor(0xFF332005);
                } else if ("FHD".equalsIgnoreCase(item.resolution)) {
                    holder.tvRes.setTextColor(0xFF38BDF8);
                    holder.tvRes.setBackgroundColor(0xFF0F243A);
                } else {
                    holder.tvRes.setTextColor(0xFF94A3B8);
                    holder.tvRes.setBackgroundColor(0xFF1E293B);
                }

                // Multi-offer source badge
                if (holder.tvSourceBadge != null) {
                    KeoDatabase.PlaylistItem srcPl = (item.playlistId != null) ? playlistLookup.get(item.playlistId) : null;
                    boolean showBadge = enabledPlaylistsCount >= 2 && srcPl != null
                            && (selectedPlaylistFilterId == null || "favs".equals(currentType) || "search".equals(currentType));
                    if (showBadge) {
                        int accent = PlaylistManager.parseColorSafe(srcPl.colorHex);
                        holder.tvSourceBadge.setText("● " + srcPl.name);
                        holder.tvSourceBadge.setTextColor(accent);
                        holder.sourceBadgeDrawable.setColor(PlaylistManager.withAlpha(accent, 38));
                        holder.sourceBadgeDrawable.setStroke(dpToPx(1), PlaylistManager.withAlpha(accent, 110));
                        holder.tvSourceBadge.setVisibility(View.VISIBLE);
                    } else {
                        holder.tvSourceBadge.setVisibility(View.GONE);
                    }
                }

                boolean isSearchList = (getTargetRecyclerView() == recyclerSearchResults) || "search".equals(currentType);
                boolean isLiveOrReplay = !isSearchList && ("live".equals(item.streamType) || "replay".equals(currentType));

                if (isLiveOrReplay && holder.layoutEpgTimeline != null) {
                    holder.layoutEpgTimeline.setVisibility(View.VISIBLE);
                    if (holder.tvEpg != null) holder.tvEpg.setVisibility(View.GONE);

                    holder.itemView.setFocusable(true);
                    holder.itemView.setClickable(true);
                    holder.itemView.setSelected(selectedPos == position);

                    // Fetch and bind timeline
                    List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(item.id);
                    if (progs != null && !progs.isEmpty()) {
                        XtreamClient.EpgProgram cur = getCurrentProgram(item);
                        holder.bindTimeline(item, progs, cur != null ? cur.title : item.name);
                    } else {
                        holder.bindTimeline(item, null, item.name);
                    }

                    final int pos = position;
                    final int total = items.size();

                    holder.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                        if (hasFocus) {
                            int curPos = holder.getBindingAdapterPosition();
                            if (curPos != RecyclerView.NO_POSITION) {
                                setSelectedPos(curPos);
                            }
                            selectChannel(item);
                            if (!holder.isTimelineMode) {
                                XtreamClient.EpgProgram cur = getCurrentProgram(item);
                                updateLiveHeroBanner(item, cur, false, true, false);
                                holder.scrollToProgram(holder.currentProgramIndex, false);
                            }
                        } else {
                            if (holder.leftLongPressRunnable != null) {
                                holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                            }
                            holder.leftLongPressTriggered = false;
                            if (holder.isTimelineMode) {
                                holder.deactivateTimeline();
                            }
                        }
                    });

                    holder.itemView.setOnClickListener(v -> {
                        if (holder.isTimelineMode) {
                            XtreamClient.EpgProgram p = holder.getSelectedProgram();
                            long nowSec = System.currentTimeMillis() / 1000L;
                            if (p != null && p.stopTimestamp > 0 && p.stopTimestamp < nowSec) {
                                // Past program -> Launch Replay!
                                KeoDatabase.PlaylistItem pl = db.getPlaylistForChannel(item);
                                if (pl != null && "xtream".equalsIgnoreCase(pl.type)) {
                                    playCatchupStream(item, p, pl);
                                } else {
                                    Toast.makeText(MainActivity.this, "Replay disponible uniquement sur les offres Xtream compatibles", Toast.LENGTH_SHORT).show();
                                }
                            } else {
                                // Current or future program -> deactivate timeline and launch live channel!
                                holder.deactivateTimeline();
                                selectChannel(item);
                                launchPlayerFullscreen();
                            }
                        } else {
                            selectChannel(item);
                            launchPlayerFullscreen();
                        }
                    });

                    holder.itemView.setOnLongClickListener(v -> {
                        showChannelOptionsDialog(item);
                        return true;
                    });

                    holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                        int curPos = holder.getBindingAdapterPosition();
                        if (curPos == RecyclerView.NO_POSITION) curPos = pos;

                        if (keyCode == KeyEvent.KEYCODE_MENU) {
                            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                                showChannelOptionsDialog(item);
                            }
                            return true;
                        }

                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            if (!holder.isTimelineMode) {
                                // NORMAL CHANNEL BROWSING MODE
                                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                    return handleCarouselUp(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                    return handleCarouselDown(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                    if ("search".equals(currentType) || getTargetRecyclerView() == recyclerSearchResults) {
                                        return true;
                                    }
                                    if (event.getRepeatCount() == 0) {
                                        // DPAD_RIGHT: Explore future programs on timeline
                                        holder.activateTimelineFuture();
                                    }
                                    return true;
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                    if ("search".equals(currentType) || getTargetRecyclerView() == recyclerSearchResults) {
                                        focusActiveSidebarButton();
                                        return true;
                                    }
                                    if (event.getRepeatCount() == 0) {
                                        holder.leftLongPressTriggered = false;
                                        if (holder.leftLongPressRunnable != null) {
                                            holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                                        }
                                        holder.leftLongPressRunnable = () -> {
                                            holder.leftLongPressTriggered = true;
                                            holder.activateTimelinePast();
                                        };
                                        holder.itemView.postDelayed(holder.leftLongPressRunnable, 350);
                                        return true; // Consume so focus doesn't immediately leave channel row
                                    } else if (event.getRepeatCount() >= 1) {
                                        if (!holder.leftLongPressTriggered) {
                                            holder.leftLongPressTriggered = true;
                                            if (holder.leftLongPressRunnable != null) {
                                                holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                                            }
                                            holder.activateTimelinePast();
                                        }
                                        return true;
                                    }
                                    return true;
                                }
                            } else {
                                // TIMELINE EXPLORATION MODE (TiviMate horizontal ribbon navigation)
                                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                    return holder.timelineStepRight();
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                    return holder.timelineStepLeft();
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                    holder.deactivateTimeline();
                                    return handleCarouselUp(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                    holder.deactivateTimeline();
                                    return handleCarouselDown(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_BACK) {
                                    holder.deactivateTimeline();
                                    return true;
                                }
                            }
                        } else if (event.getAction() == KeyEvent.ACTION_UP) {
                            if (!holder.isTimelineMode && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                if ("search".equals(currentType) || getTargetRecyclerView() == recyclerSearchResults) {
                                    return true;
                                }
                                if (holder.leftLongPressRunnable != null) {
                                    holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                                }
                                if (!holder.leftLongPressTriggered) {
                                    // Short tap: return to bouquets list!
                                    focusCategoriesList();
                                }
                                holder.leftLongPressTriggered = false;
                                return true;
                            }
                        }
                        return false;
                    });

                } else {
                    // Fallback when timeline not active (e.g. non-live list in live mode, or search results)
                    holder.itemView.setFocusable(true);
                    holder.itemView.setClickable(true);
                    holder.itemView.setSelected(selectedPos == position);
                    if (holder.layoutEpgTimeline != null) holder.layoutEpgTimeline.setVisibility(View.GONE);
                    if (holder.tvEpg != null) {
                        holder.tvEpg.setVisibility(View.VISIBLE);
                        String typeLabel = "📺 DIRECT";
                        if ("vod".equals(item.streamType)) typeLabel = "🎬 FILM";
                        else if ("series".equals(item.streamType)) typeLabel = "🍿 SÉRIE";
                        String grp = (item.groupName != null && !item.groupName.isEmpty()) ? (" • " + item.groupName) : "";
                        holder.tvEpg.setText(typeLabel + grp);
                    }
                    holder.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                        if (hasFocus) {
                            int curPos = holder.getBindingAdapterPosition();
                            if (curPos != RecyclerView.NO_POSITION) {
                                setSelectedPos(curPos);
                            }
                            selectChannel(item);
                        }
                    });
                    holder.itemView.setOnClickListener(v -> {
                        selectChannel(item);
                        launchPlayerFullscreen();
                    });
                    holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            int curPos = holder.getBindingAdapterPosition();
                            if (curPos == RecyclerView.NO_POSITION) return false;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                return handleCarouselUp(getTargetRecyclerView(), curPos, items.size(), false);
                            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                return handleCarouselDown(getTargetRecyclerView(), curPos, items.size(), false);
                            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                if ("search".equals(currentType) || getTargetRecyclerView() == recyclerSearchResults) {
                                    focusActiveSidebarButton();
                                } else {
                                    focusCategoriesList();
                                }
                                return true;
                            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                return true;
                            }
                        }
                        return false;
                    });
                }
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            super.onViewRecycled(holder);
            if (holder.isVod && holder.ivPoster != null) {
                ImageLoader.clear(holder.ivPoster);
            } else if (holder.ivLogo != null) {
                ImageLoader.clear(holder.ivLogo);
            }
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            final boolean isVod;

            // Live fields
            TextView tvNum, tvName, tvRes, tvSourceBadge, tvFavStar, tvReplayBadge, tvEpg;
            final GradientDrawable sourceBadgeDrawable = new GradientDrawable();
            ImageView ivLogo;
            HorizontalScrollView layoutEpgTimeline;
            LinearLayout layoutEpgSlots;

            // Timeline navigation state
            boolean isTimelineMode = false;
            int selectedTimelineIndex = -1;
            int currentProgramIndex = -1;
            boolean pendingActivatePast = false;
            boolean pendingActivateFuture = false;
            Runnable leftLongPressRunnable = null;
            boolean leftLongPressTriggered = false;
            final List<XtreamClient.EpgProgram> cachedPrograms = new ArrayList<>();
            final List<View> slotViews = new ArrayList<>();
            KeoDatabase.ChannelItem boundChannel = null;

            // VOD fields
            ImageView ivPoster;
            TextView tvBadge;
            TextView tvFav;
            TextView tvTitle;

            ViewHolder(View v, boolean isVod) {
                super(v);
                this.isVod = isVod;
                if (isVod) {
                    ivPoster = v.findViewById(R.id.iv_vod_poster);
                    tvBadge = v.findViewById(R.id.tv_vod_badge);
                    tvFav = v.findViewById(R.id.tv_vod_fav);
                    tvTitle = v.findViewById(R.id.tv_vod_title);
                } else {
                    tvNum = v.findViewById(R.id.tv_channel_num);
                    ivLogo = v.findViewById(R.id.iv_channel_logo);
                    tvName = v.findViewById(R.id.tv_channel_name);
                    tvRes = v.findViewById(R.id.tv_channel_res);
                    tvSourceBadge = v.findViewById(R.id.tv_channel_source_badge);
                    sourceBadgeDrawable.setCornerRadius(dpToPx(4));
                    if (tvSourceBadge != null) {
                        tvSourceBadge.setBackground(sourceBadgeDrawable);
                    }
                    tvFavStar = v.findViewById(R.id.tv_channel_fav_star);
                    tvReplayBadge = v.findViewById(R.id.tv_channel_replay_badge);
                    tvEpg = v.findViewById(R.id.tv_channel_epg);
                    layoutEpgTimeline = v.findViewById(R.id.layout_epg_timeline);
                    layoutEpgSlots = v.findViewById(R.id.layout_epg_slots);
                }
            }

            public void bindTimeline(KeoDatabase.ChannelItem ch, List<XtreamClient.EpgProgram> progs, String fallbackTitle) {
                this.boundChannel = ch;
                if (layoutEpgTimeline == null || layoutEpgSlots == null) return;
                layoutEpgSlots.removeAllViews();
                slotViews.clear();
                cachedPrograms.clear();

                long nowSec = System.currentTimeMillis() / 1000L;
                currentProgramIndex = -1;

                if (progs != null && !progs.isEmpty()) {
                    int rawCurIdx = -1;
                    long closestDiff = Long.MAX_VALUE;
                    for (int i = 0; i < progs.size(); i++) {
                        XtreamClient.EpgProgram p = progs.get(i);
                        if (nowSec >= p.startTimestamp && nowSec <= p.stopTimestamp) {
                            rawCurIdx = i;
                            break;
                        }
                        long diff = Math.abs(nowSec - p.startTimestamp);
                        if (diff < closestDiff) {
                            closestDiff = diff;
                            rawCurIdx = i;
                        }
                    }
                    if (rawCurIdx == -1) rawCurIdx = 0;

                    // Window: up to 10 past programs, current, and up to 6 future programs
                    int startWindow = Math.max(0, rawCurIdx - 10);
                    int endWindow = Math.min(progs.size(), rawCurIdx + 7);
                    for (int i = startWindow; i < endWindow; i++) {
                        cachedPrograms.add(progs.get(i));
                    }
                    currentProgramIndex = rawCurIdx - startWindow;
                } else {
                    XtreamClient.EpgProgram directProg = new XtreamClient.EpgProgram();
                    directProg.title = fallbackTitle != null ? fallbackTitle : (ch != null ? ch.name : "Direct");
                    directProg.start = "Direct";
                    directProg.startTimestamp = nowSec - 1800;
                    directProg.stopTimestamp = nowSec + 1800;
                    directProg.startMs = directProg.startTimestamp * 1000L;
                    directProg.stopMs = directProg.stopTimestamp * 1000L;
                    cachedPrograms.add(directProg);
                    currentProgramIndex = 0;
                }

                boolean channelHasReplay = (ch != null && ch.tvArchive == 1) || "replay".equals(currentType);

                LayoutInflater inflater = LayoutInflater.from(itemView.getContext());
                for (int i = 0; i < cachedPrograms.size(); i++) {
                    XtreamClient.EpgProgram p = cachedPrograms.get(i);
                    View slot = inflater.inflate(R.layout.item_epg_slot, layoutEpgSlots, false);
                    slot.setFocusable(false);
                    slot.setClickable(false);

                    TextView tvTime = slot.findViewById(R.id.tv_slot_time);
                    TextView tvTitle = slot.findViewById(R.id.tv_slot_title);
                    TextView tvBadge = slot.findViewById(R.id.tv_slot_badge);
                    ProgressBar pb = slot.findViewById(R.id.pb_slot_progress);

                    String t = p.getFormattedTime();
                    if (t != null && !t.isEmpty()) {
                        tvTime.setText(t);
                    } else if (p.start != null && p.start.length() >= 16) {
                        tvTime.setText(p.start.substring(11, 16));
                    } else {
                        tvTime.setText(p.start != null ? p.start : "");
                    }

                    tvTitle.setText(p.title != null ? p.title : "");

                    boolean isCurrent = (i == currentProgramIndex);
                    boolean isPast = (p.stopTimestamp > 0 && p.stopTimestamp < nowSec);
                    boolean hasReplay = channelHasReplay || p.hasArchive;

                    if (isCurrent) {
                        tvBadge.setVisibility(View.VISIBLE);
                        tvBadge.setText("● DIRECT");
                        tvBadge.setTextColor(0xFF38BDF8);
                        pb.setVisibility(View.VISIBLE);
                        long totalSec = p.stopTimestamp - p.startTimestamp;
                        if (totalSec > 0) {
                            int pct = (int) Math.max(0, Math.min(100, ((nowSec - p.startTimestamp) * 100) / totalSec));
                            pb.setProgress(pct);
                        }
                    } else if (isPast && hasReplay) {
                        tvBadge.setVisibility(View.VISIBLE);
                        tvBadge.setText("🔄 REPLAY");
                        tvBadge.setTextColor(0xFF10B981);
                        pb.setVisibility(View.GONE);
                    } else {
                        tvBadge.setVisibility(View.GONE);
                        pb.setVisibility(View.GONE);
                    }

                    layoutEpgSlots.addView(slot);
                    slotViews.add(slot);
                }

                if (!isTimelineMode) {
                    selectedTimelineIndex = currentProgramIndex;
                }
                updateTimelineCardHighlights();
                scrollToProgram(selectedTimelineIndex, false);
            }

            public void updateTimelineCardHighlights() {
                long nowSec = System.currentTimeMillis() / 1000L;
                boolean channelHasReplay = (boundChannel != null && boundChannel.tvArchive == 1) || "replay".equals(currentType);
                for (int i = 0; i < slotViews.size(); i++) {
                    View slot = slotViews.get(i);
                    TextView tvTitle = slot.findViewById(R.id.tv_slot_title);
                    TextView tvTime = slot.findViewById(R.id.tv_slot_time);
                    XtreamClient.EpgProgram p = (i >= 0 && i < cachedPrograms.size()) ? cachedPrograms.get(i) : null;
                    boolean isPast = p != null && p.stopTimestamp > 0 && p.stopTimestamp < nowSec;
                    boolean isReplay = isPast && (channelHasReplay || (p != null && p.hasArchive));

                    if (isTimelineMode && i == selectedTimelineIndex) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dpToPx(6));
                        if (isReplay) {
                            bg.setColor(0xFF064E3B); // Deep emerald for replay
                            bg.setStroke(dpToPx(2), 0xFF10B981); // Bright emerald border
                        } else {
                            bg.setColor(0xFF1E3A8A); // Blue for future / direct
                            bg.setStroke(dpToPx(2), 0xFF38BDF8);
                        }
                        slot.setBackground(bg);
                        slot.setScaleX(1.05f);
                        slot.setScaleY(1.05f);
                        if (tvTitle != null) tvTitle.setTextColor(0xFFFFFFFF);
                        if (tvTime != null) tvTime.setTextColor(isReplay ? 0xFFA7F3D0 : 0xFFBAE6FD);
                    } else if (!isTimelineMode && i == currentProgramIndex) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dpToPx(6));
                        bg.setColor(0xFF1E293B);
                        bg.setStroke(dpToPx(1), 0xFF38BDF8);
                        slot.setBackground(bg);
                        slot.setScaleX(1.0f);
                        slot.setScaleY(1.0f);
                        if (tvTitle != null) tvTitle.setTextColor(0xFFF8FAFC);
                        if (tvTime != null) tvTime.setTextColor(0xFF94A3B8);
                    } else {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dpToPx(6));
                        bg.setColor(0xFF0F172A);
                        bg.setStroke(dpToPx(1), 0xFF1E293B);
                        slot.setBackground(bg);
                        slot.setScaleX(1.0f);
                        slot.setScaleY(1.0f);
                        if (tvTitle != null) tvTitle.setTextColor(0xFFCBD5E1);
                        if (tvTime != null) tvTime.setTextColor(0xFF64748B);
                    }
                }
            }

            public void scrollToProgram(int index, boolean smooth) {
                if (layoutEpgTimeline == null || index < 0 || index >= slotViews.size()) return;
                layoutEpgTimeline.post(() -> {
                    if (layoutEpgTimeline == null || index < 0 || index >= slotViews.size()) return;
                    View targetView = slotViews.get(index);
                    if (targetView != null) {
                        int scrollX = targetView.getLeft() - (layoutEpgTimeline.getWidth() / 3);
                        if (smooth) {
                            layoutEpgTimeline.smoothScrollTo(Math.max(0, scrollX), 0);
                        } else {
                            layoutEpgTimeline.scrollTo(Math.max(0, scrollX), 0);
                        }
                    }
                });
            }

            public void activateTimelinePast() {
                if (boundChannel != null) {
                    List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(boundChannel.id);
                    if (progs != null && !progs.isEmpty() && cachedPrograms.size() <= 1) {
                        bindTimeline(boundChannel, progs, boundChannel.name);
                    } else if (cachedPrograms.size() <= 1) {
                        pendingActivatePast = true;
                        fetchEpgForChannel(boundChannel);
                        Toast.makeText(itemView.getContext(), "Chargement du Replay...", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                isTimelineMode = true;
                if (currentProgramIndex > 0) {
                    selectedTimelineIndex = currentProgramIndex - 1;
                } else {
                    selectedTimelineIndex = 0;
                }
                updateTimelineCardHighlights();
                scrollToProgram(selectedTimelineIndex, true);
                notifyProgramSelection();
            }

            public void activateTimelineFuture() {
                if (boundChannel != null) {
                    List<XtreamClient.EpgProgram> progs = epgProgramsCache.get(boundChannel.id);
                    if (progs != null && !progs.isEmpty() && cachedPrograms.size() <= 1) {
                        bindTimeline(boundChannel, progs, boundChannel.name);
                    } else if (cachedPrograms.size() <= 1) {
                        pendingActivateFuture = true;
                        fetchEpgForChannel(boundChannel);
                        Toast.makeText(itemView.getContext(), "Chargement du guide TV...", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                isTimelineMode = true;
                if (currentProgramIndex < cachedPrograms.size() - 1) {
                    selectedTimelineIndex = currentProgramIndex + 1;
                } else {
                    selectedTimelineIndex = currentProgramIndex;
                }
                updateTimelineCardHighlights();
                scrollToProgram(selectedTimelineIndex, true);
                notifyProgramSelection();
            }

            public boolean timelineStepRight() {
                if (!isTimelineMode || cachedPrograms.isEmpty()) return false;
                if (selectedTimelineIndex < cachedPrograms.size() - 1) {
                    selectedTimelineIndex++;
                    updateTimelineCardHighlights();
                    scrollToProgram(selectedTimelineIndex, true);
                    notifyProgramSelection();
                }
                return true;
            }

            public boolean timelineStepLeft() {
                if (!isTimelineMode || cachedPrograms.isEmpty()) return false;
                if (selectedTimelineIndex > 0) {
                    selectedTimelineIndex--;
                    updateTimelineCardHighlights();
                    scrollToProgram(selectedTimelineIndex, true);
                    notifyProgramSelection();
                    return true;
                } else if (selectedTimelineIndex == 0) {
                    deactivateTimeline();
                    focusCategoriesList();
                    return true;
                }
                return true;
            }

            public void deactivateTimeline() {
                if (!isTimelineMode) return;
                isTimelineMode = false;
                selectedTimelineIndex = currentProgramIndex;
                updateTimelineCardHighlights();
                scrollToProgram(currentProgramIndex, true);
                if (boundChannel != null) {
                    XtreamClient.EpgProgram cur = getCurrentProgram(boundChannel);
                    updateLiveHeroBanner(boundChannel, cur, false, true, false);
                }
            }

            public XtreamClient.EpgProgram getSelectedProgram() {
                if (selectedTimelineIndex >= 0 && selectedTimelineIndex < cachedPrograms.size()) {
                    return cachedPrograms.get(selectedTimelineIndex);
                }
                return null;
            }

            private void notifyProgramSelection() {
                if (boundChannel == null) return;
                XtreamClient.EpgProgram p = getSelectedProgram();
                if (p != null) {
                    long nowSec = System.currentTimeMillis() / 1000L;
                    boolean isPast = (p.stopTimestamp > 0 && p.stopTimestamp < nowSec);
                    boolean isNext = (p.startTimestamp > nowSec);
                    boolean isCurrent = !isPast && !isNext;
                    updateLiveHeroBanner(boundChannel, p, isPast, isCurrent, isNext);
                }
            }
        }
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
}
