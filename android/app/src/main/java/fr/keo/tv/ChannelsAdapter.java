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

    class ChannelsAdapter extends RecyclerView.Adapter<ChannelsAdapter.ViewHolder> {

    private final MainActivity host;

    ChannelsAdapter(MainActivity host) {
        this.host = host;
    }
        public static final int VIEW_TYPE_LIVE = 0;
        public static final int VIEW_TYPE_VOD_GRID = 1;
    final List<KeoDatabase.ChannelItem> items = new ArrayList<>();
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
            if ("search".equals(host.currentType)) return host.recyclerSearchResults;
            return host.recyclerChannels;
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
                        host.selectChannel(item);
                        if ("series".equals(item.streamType)) {
                            host.showSeriesDetailDialog(item);
                        } else {
                            host.showMovieDetailDialog(item);
                        }
                    }
                });

                holder.itemView.setOnLongClickListener(v -> {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        selectedPos = pos;
                        host.selectChannel(item);
                        if ("series".equals(item.streamType)) {
                            host.showSeriesDetailDialog(item);
                        } else {
                            host.showMovieDetailDialog(item);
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
                            host.selectChannel(item);
                            host.updateVodHeroBanner(item, pos, items.size());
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
                                host.focusRecyclerViewItem(getTargetRecyclerView(), pos + 1);
                            }
                            return true; // Strictly consume! Never let focus escape
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            if ("search".equals(host.currentType) || getTargetRecyclerView() == host.recyclerSearchResults) {
                                host.focusActiveSidebarButton();
                                return true;
                            }
                            if ((pos % span) == 0) {
                                // 1st item in row: return directly to bouquet list!
                                host.focusCategoriesList();
                            } else if (pos - 1 >= 0) {
                                host.focusRecyclerViewItem(getTargetRecyclerView(), pos - 1);
                            }
                            return true; // Strictly consume!
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            return host.handleCarouselDown(getTargetRecyclerView(), pos, total, true);
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            return host.handleCarouselUp(getTargetRecyclerView(), pos, total, true);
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
                    KeoDatabase.PlaylistItem srcPl = (item.playlistId != null) ? host.playlistLookup.get(item.playlistId) : null;
                    boolean showBadge = host.enabledPlaylistsCount >= 2 && srcPl != null
                            && (host.selectedPlaylistFilterId == null || "favs".equals(host.currentType) || "search".equals(host.currentType));
                    if (showBadge) {
                        int accent = PlaylistManager.parseColorSafe(srcPl.colorHex);
                        holder.tvSourceBadge.setText("● " + srcPl.name);
                        holder.tvSourceBadge.setTextColor(accent);
                        holder.sourceBadgeDrawable.setColor(PlaylistManager.withAlpha(accent, 38));
                        holder.sourceBadgeDrawable.setStroke(host.dpToPx(1), PlaylistManager.withAlpha(accent, 110));
                        holder.tvSourceBadge.setVisibility(View.VISIBLE);
                    } else {
                        holder.tvSourceBadge.setVisibility(View.GONE);
                    }
                }

                boolean isSearchList = (getTargetRecyclerView() == host.recyclerSearchResults) || "search".equals(host.currentType);
                boolean isLiveOrReplay = !isSearchList && ("live".equals(item.streamType) || "replay".equals(host.currentType));

                if (isLiveOrReplay && holder.layoutEpgTimeline != null) {
                    holder.layoutEpgTimeline.setVisibility(View.VISIBLE);
                    if (holder.tvEpg != null) holder.tvEpg.setVisibility(View.GONE);

                    holder.itemView.setFocusable(true);
                    holder.itemView.setClickable(true);
                    holder.itemView.setSelected(selectedPos == position);

                    // Fetch and bind timeline
                    List<XtreamClient.EpgProgram> progs = host.epgProgramsCache.get(item.id);
                    if (progs != null && !progs.isEmpty()) {
                        XtreamClient.EpgProgram cur = host.getCurrentProgram(item);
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
                            host.selectChannel(item);
                            if (!holder.isTimelineMode) {
                                XtreamClient.EpgProgram cur = host.getCurrentProgram(item);
                                host.updateLiveHeroBanner(item, cur, false, true, false);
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
                                KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(item);
                                if (pl != null && "xtream".equalsIgnoreCase(pl.type)) {
                                    host.playCatchupStream(item, p, pl);
                                } else {
                                    Toast.makeText(host, "Replay disponible uniquement sur les offres Xtream compatibles", Toast.LENGTH_SHORT).show();
                                }
                            } else {
                                // Current or future program -> deactivate timeline and launch live channel!
                                holder.deactivateTimeline();
                                host.selectChannel(item);
                                host.launchPlayerFullscreenLive();
                            }
                        } else if ("replay".equals(host.currentType)) {
                            host.selectChannel(item);
                            host.showCatchupDialog(item);
                        } else {
                            host.selectChannel(item);
                            host.launchPlayerFullscreen();
                        }
                    });

                    holder.itemView.setOnLongClickListener(v -> {
                        host.showChannelOptionsDialog(item);
                        return true;
                    });

                    holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                        int curPos = holder.getBindingAdapterPosition();
                        if (curPos == RecyclerView.NO_POSITION) curPos = pos;

                        if (keyCode == KeyEvent.KEYCODE_MENU) {
                            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                                host.showChannelOptionsDialog(item);
                            }
                            return true;
                        }

                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            if (!holder.isTimelineMode) {
                                // NORMAL CHANNEL BROWSING MODE
                                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                    return host.handleCarouselUp(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                    return host.handleCarouselDown(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                    if ("search".equals(host.currentType) || getTargetRecyclerView() == host.recyclerSearchResults) {
                                        return true;
                                    }
                                    if (event.getRepeatCount() == 0) {
                                        // DPAD_RIGHT: Explore future programs on timeline
                                        holder.activateTimelineFuture();
                                    }
                                    return true;
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                    if ("search".equals(host.currentType) || getTargetRecyclerView() == host.recyclerSearchResults) {
                                        host.focusActiveSidebarButton();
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
                                    return host.handleCarouselUp(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                    holder.deactivateTimeline();
                                    return host.handleCarouselDown(getTargetRecyclerView(), curPos, total, false);
                                } else if (keyCode == KeyEvent.KEYCODE_BACK) {
                                    holder.deactivateTimeline();
                                    return true;
                                }
                            }
                        } else if (event.getAction() == KeyEvent.ACTION_UP) {
                            if (!holder.isTimelineMode && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                if ("search".equals(host.currentType) || getTargetRecyclerView() == host.recyclerSearchResults) {
                                    return true;
                                }
                                if (holder.leftLongPressRunnable != null) {
                                    holder.itemView.removeCallbacks(holder.leftLongPressRunnable);
                                }
                                if (!holder.leftLongPressTriggered) {
                                    // Short tap: return to bouquets list!
                                    host.focusCategoriesList();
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
                            host.selectChannel(item);
                        }
                    });
                    holder.itemView.setOnClickListener(v -> {
                        host.selectChannel(item);
                        host.launchPlayerFullscreen();
                    });
                    holder.itemView.setOnKeyListener((v, keyCode, event) -> {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            int curPos = holder.getBindingAdapterPosition();
                            if (curPos == RecyclerView.NO_POSITION) return false;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                return host.handleCarouselUp(getTargetRecyclerView(), curPos, items.size(), false);
                            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                return host.handleCarouselDown(getTargetRecyclerView(), curPos, items.size(), false);
                            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                if ("search".equals(host.currentType) || getTargetRecyclerView() == host.recyclerSearchResults) {
                                    host.focusActiveSidebarButton();
                                } else {
                                    host.focusCategoriesList();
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
                    sourceBadgeDrawable.setCornerRadius(host.dpToPx(4));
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

                    // Window: up to 24 past programs, current, and up to 6 future programs
                    int startWindow = Math.max(0, rawCurIdx - 24);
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

                boolean channelHasReplay = (ch != null && ch.tvArchive == 1) || "replay".equals(host.currentType);

                LayoutInflater inflater = LayoutInflater.from(itemView.getContext());
                if (channelHasReplay && ch != null) {
                    final KeoDatabase.ChannelItem replayCh = ch;
                    int archiveDays = ch.tvArchiveDuration;
                    View allReplayCard = inflater.inflate(R.layout.item_epg_slot, layoutEpgSlots, false);
                    allReplayCard.setFocusable(false);
                    allReplayCard.setClickable(true);
                    GradientDrawable allBg = new GradientDrawable();
                    allBg.setColor(0xFF064E3B);
                    allBg.setCornerRadius(host.dpToPx(6));
                    allBg.setStroke(host.dpToPx(1), 0xFF10B981);
                    allReplayCard.setBackground(allBg);
                    TextView tvAllTime = allReplayCard.findViewById(R.id.tv_slot_time);
                    TextView tvAllTitle = allReplayCard.findViewById(R.id.tv_slot_title);
                    TextView tvAllBadge = allReplayCard.findViewById(R.id.tv_slot_badge);
                    ProgressBar pbAll = allReplayCard.findViewById(R.id.pb_slot_progress);
                    if (tvAllTime != null) {
                        tvAllTime.setText(host.getString(R.string.timeline_replay_card_kicker));
                        tvAllTime.setTextColor(0xFFA7F3D0);
                    }
                    if (tvAllTitle != null) {
                        tvAllTitle.setText(archiveDays > 0
                                ? host.getString(R.string.timeline_all_replays_days, archiveDays)
                                : host.getString(R.string.timeline_all_replays));
                        tvAllTitle.setTextColor(Color.WHITE);
                    }
                    if (tvAllBadge != null) tvAllBadge.setVisibility(View.GONE);
                    if (pbAll != null) pbAll.setVisibility(View.GONE);
                    allReplayCard.setOnClickListener(v -> {
                        host.selectChannel(replayCh);
                        host.showCatchupDialog(replayCh);
                    });
                    layoutEpgSlots.addView(allReplayCard);
                }

                for (int i = 0; i < cachedPrograms.size(); i++) {
                    XtreamClient.EpgProgram p = cachedPrograms.get(i);
                    View slot = inflater.inflate(R.layout.item_epg_slot, layoutEpgSlots, false);
                    slot.setFocusable(false);
                    slot.setClickable(true);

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
                        tvBadge.setText(host.getString(R.string.timeline_badge_live));
                        tvBadge.setTextColor(0xFF38BDF8);
                        pb.setVisibility(View.VISIBLE);
                        long totalSec = p.stopTimestamp - p.startTimestamp;
                        if (totalSec > 0) {
                            int pct = (int) Math.max(0, Math.min(100, ((nowSec - p.startTimestamp) * 100) / totalSec));
                            pb.setProgress(pct);
                        }
                    } else if (isPast && hasReplay) {
                        tvBadge.setVisibility(View.VISIBLE);
                        tvBadge.setText(host.getString(R.string.timeline_badge_replay));
                        tvBadge.setTextColor(0xFF10B981);
                        pb.setVisibility(View.GONE);
                    } else {
                        tvBadge.setVisibility(View.GONE);
                        pb.setVisibility(View.GONE);
                    }

                    final XtreamClient.EpgProgram clickedProg = p;
                    final KeoDatabase.ChannelItem clickedCh = ch;
                    final boolean clickedPast = isPast;
                    final boolean clickedCurrent = isCurrent;
                    final boolean clickedHasReplay = hasReplay;
                    slot.setOnClickListener(v -> {
                        if (clickedCh == null) return;
                        host.selectChannel(clickedCh);
                        if (clickedPast && clickedHasReplay) {
                            KeoDatabase.PlaylistItem pl = host.db.getPlaylistForChannel(clickedCh);
                            if (pl != null && "xtream".equalsIgnoreCase(pl.type)) {
                                host.playCatchupStream(clickedCh, clickedProg, pl);
                            } else {
                                Toast.makeText(host, host.getString(R.string.replay_only_xtream), Toast.LENGTH_SHORT).show();
                            }
                        } else if (clickedCurrent) {
                            host.launchPlayerFullscreenLive();
                        } else {
                            host.showProgramDetailDialog(clickedCh, clickedProg);
                        }
                    });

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
                boolean channelHasReplay = (boundChannel != null && boundChannel.tvArchive == 1) || "replay".equals(host.currentType);
                for (int i = 0; i < slotViews.size(); i++) {
                    View slot = slotViews.get(i);
                    TextView tvTitle = slot.findViewById(R.id.tv_slot_title);
                    TextView tvTime = slot.findViewById(R.id.tv_slot_time);
                    XtreamClient.EpgProgram p = (i >= 0 && i < cachedPrograms.size()) ? cachedPrograms.get(i) : null;
                    boolean isPast = p != null && p.stopTimestamp > 0 && p.stopTimestamp < nowSec;
                    boolean isReplay = isPast && (channelHasReplay || (p != null && p.hasArchive));

                    if (isTimelineMode && i == selectedTimelineIndex) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(host.dpToPx(6));
                        if (isReplay) {
                            bg.setColor(0xFF064E3B); // Deep emerald for replay
                            bg.setStroke(host.dpToPx(2), 0xFF10B981); // Bright emerald border
                        } else {
                            bg.setColor(0xFF1E3A8A); // Blue for future / direct
                            bg.setStroke(host.dpToPx(2), 0xFF38BDF8);
                        }
                        slot.setBackground(bg);
                        slot.setScaleX(1.05f);
                        slot.setScaleY(1.05f);
                        if (tvTitle != null) tvTitle.setTextColor(0xFFFFFFFF);
                        if (tvTime != null) tvTime.setTextColor(isReplay ? 0xFFA7F3D0 : 0xFFBAE6FD);
                    } else if (!isTimelineMode && i == currentProgramIndex) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(host.dpToPx(6));
                        bg.setColor(0xFF1E293B);
                        bg.setStroke(host.dpToPx(1), 0xFF38BDF8);
                        slot.setBackground(bg);
                        slot.setScaleX(1.0f);
                        slot.setScaleY(1.0f);
                        if (tvTitle != null) tvTitle.setTextColor(0xFFF8FAFC);
                        if (tvTime != null) tvTime.setTextColor(0xFF94A3B8);
                    } else {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(host.dpToPx(6));
                        bg.setColor(0xFF0F172A);
                        bg.setStroke(host.dpToPx(1), 0xFF1E293B);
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
                    List<XtreamClient.EpgProgram> progs = host.epgProgramsCache.get(boundChannel.id);
                    if (progs != null && !progs.isEmpty() && cachedPrograms.size() <= 1) {
                        bindTimeline(boundChannel, progs, boundChannel.name);
                    } else if (cachedPrograms.size() <= 1) {
                        pendingActivatePast = true;
                        host.fetchEpgForChannel(boundChannel);
                        Toast.makeText(itemView.getContext(), host.getString(R.string.replay_loading), Toast.LENGTH_SHORT).show();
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
                    List<XtreamClient.EpgProgram> progs = host.epgProgramsCache.get(boundChannel.id);
                    if (progs != null && !progs.isEmpty() && cachedPrograms.size() <= 1) {
                        bindTimeline(boundChannel, progs, boundChannel.name);
                    } else if (cachedPrograms.size() <= 1) {
                        pendingActivateFuture = true;
                        host.fetchEpgForChannel(boundChannel);
                        Toast.makeText(itemView.getContext(), host.getString(R.string.epg_future_loading), Toast.LENGTH_SHORT).show();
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
                    host.focusCategoriesList();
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
                    XtreamClient.EpgProgram cur = host.getCurrentProgram(boundChannel);
                    host.updateLiveHeroBanner(boundChannel, cur, false, true, false);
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
                    host.updateLiveHeroBanner(boundChannel, p, isPast, isCurrent, isNext);
                }
            }
        }
    }
