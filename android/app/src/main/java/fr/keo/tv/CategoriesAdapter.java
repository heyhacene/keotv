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

    class CategoriesAdapter extends RecyclerView.Adapter<CategoriesAdapter.ViewHolder> {

    private final MainActivity host;

    CategoriesAdapter(MainActivity host) {
        this.host = host;
    }

    static String formatCategoryNameWithIcon(String name, String type) {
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
            if (host.recyclerCategories != null) {
                if (old >= 0 && old != pos) {
                    RecyclerView.ViewHolder oldVh = host.recyclerCategories.findViewHolderForAdapterPosition(old);
                    if (oldVh != null) oldVh.itemView.setSelected(false);
                }
                if (pos >= 0) {
                    RecyclerView.ViewHolder newVh = host.recyclerCategories.findViewHolderForAdapterPosition(pos);
                    if (newVh != null) newVh.itemView.setSelected(true);
                }
            }
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_category, parent, false);
            v.setMinimumHeight(host.dpToPx(40));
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
                KeoDatabase.PlaylistItem pl = (item.playlistId != null) ? host.playlistLookup.get(item.playlistId) : null;
                boolean showDot = host.enabledPlaylistsCount >= 2 && host.selectedPlaylistFilterId == null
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
                    host.pendingCategoryToLoad = null;
                    host.mainHandler.removeCallbacks(host.categoryDebounceRunnable);
                    host.wantFocusChannelsOnCategoryLoad = true;
                    host.selectCategory(item);
                }
            });

            holder.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        setSelectedPos(pos);
                        host.selectCategoryDebounced(item);
                    }
                }
            });

            holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) pos = position;
                    int total = items.size();

                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        return host.handleCategoryCarouselDown(pos, total);
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        return host.handleCategoryCarouselUp(pos, total);
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        host.focusActiveSidebarButton();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (event.getRepeatCount() == 0) {
                            if (host.pendingCategoryToLoad != null) {
                                KeoDatabase.CategoryItem catToLoad = host.pendingCategoryToLoad;
                                host.pendingCategoryToLoad = null;
                                host.mainHandler.removeCallbacks(host.categoryDebounceRunnable);
                                host.wantFocusChannelsOnCategoryLoad = true;
                                host.selectCategory(catToLoad);
                            } else if (host.channelsAdapter != null && host.channelsAdapter.getItemCount() > 0) {
                                host.focusChannelsList();
                            } else {
                                host.wantFocusChannelsOnCategoryLoad = true;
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
