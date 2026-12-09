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

final class TmdbSearchHelper {

    private final MainActivity host;

    TmdbSearchHelper(MainActivity host) {
        this.host = host;
    }

    void performGlobalSearch(String query, String filter) {
        host.performGlobalSearch(query, filter, null, false, true);
    }
    void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex) {
        host.performGlobalSearch(query, filter, sourceItemToIndex, sourceItemToIndex != null, true);
    }
    static final Map<String, JsonObject> tmdbPersonSearchCache = new ConcurrentHashMap<>();
    static final Map<Integer, JsonObject> tmdbPersonCreditsCache = new ConcurrentHashMap<>();
    void performGlobalSearch(String query, String filter, final KeoDatabase.ChannelItem sourceItemToIndex, final boolean forcePersonSearch, final boolean allowTmdbPersonEnrichment) {
        final String q = query != null ? query.replace('\u00A0', ' ').trim() : "";
        if (host.pendingInputSearchRunnable != null) {
            host.searchHandler.removeCallbacks(host.pendingInputSearchRunnable);
            host.pendingInputSearchRunnable = null;
        }
        if (host.pendingTmdbSearchRunnable != null) {
            host.searchHandler.removeCallbacks(host.pendingTmdbSearchRunnable);
            host.pendingTmdbSearchRunnable = null;
        }
        final int myGen = host.globalSearchGeneration.incrementAndGet();

        if (q.length() < 2) {
            if (host.tvSearchResultsCount != null) {
                host.tvSearchResultsCount.setText(q.isEmpty()
                        ? "Saisissez un texte pour rechercher dans tous les catalogues."
                        : "Saisissez au moins 2 caractères pour lancer la recherche.");
            }
            if (host.searchResultsAdapter != null) {
                host.searchResultsAdapter.setItems(new ArrayList<>());
            }
            return;
        }

        if (host.tvSearchResultsCount != null) {
            host.tvSearchResultsCount.setText("Recherche en cours pour '" + q + "'...");
        }

        if (sourceItemToIndex != null && sourceItemToIndex.id != null) {
            host.db.updateChannelMetadataInMemoryOnly(sourceItemToIndex.id, sourceItemToIndex.cast, sourceItemToIndex.director);
            host.bgExecutor.execute(() -> {
                try {
                    host.db.updateChannelMetadata(
                            sourceItemToIndex.id,
                            sourceItemToIndex.cast,
                            sourceItemToIndex.director,
                            sourceItemToIndex.plot,
                            sourceItemToIndex.genre,
                            sourceItemToIndex.releaseDate,
                            sourceItemToIndex.rating
                    );
                } catch (Exception ignored) { Log.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
            });
        }

        host.bgExecutor.execute(() -> {
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
            final String streamTypeFilter = "all".equals(filter) ? null : filter;
            final List<KeoDatabase.ChannelItem> results = host.db.searchChannels(q, streamTypeFilter, host.selectedPlaylistFilterId);
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
            final List<KeoDatabase.ChannelItem> currentResults = new ArrayList<>(results);

            host.runOnUiThread(() -> {
                if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
                boolean resultsHadFocus = (host.recyclerSearchResults != null && host.recyclerSearchResults.hasFocus());
                if (host.tvSearchResultsCount != null) {
                    host.tvSearchResultsCount.setText(currentResults.size() + " résultat(s) trouvé(s) pour '" + q + "'");
                }
                if (host.searchResultsAdapter != null) {
                    host.searchResultsAdapter.setItems(new ArrayList<>(currentResults));
                    if (resultsHadFocus && !currentResults.isEmpty()) {
                        host.focusRecyclerViewItem(host.recyclerSearchResults, 0);
                    }
                }
            });

            if (allowTmdbPersonEnrichment && q.length() >= 3 && !"live".equals(streamTypeFilter)) {
                enrichSearchResultsWithActorCredits(q, streamTypeFilter, currentResults, myGen, forcePersonSearch);
            }
        });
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
            } catch (Exception ignored) { Log.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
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
            } catch (Exception ignored) { Log.w(MainActivity.TAG, "Non-fatal error caught", ignored); }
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
    void enrichSearchResultsWithActorCredits(String query, String streamTypeFilter, List<KeoDatabase.ChannelItem> currentResults, final int myGen, final boolean forcePersonSearch) {
        if (query == null || query.trim().length() < 3) return;
        if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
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
                if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
                searchObj = JsonParser.parseString(searchJson).getAsJsonObject();
                tmdbPersonSearchCache.put(qLower, searchObj);
            }
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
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
                if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
                creditsObj = JsonParser.parseString(creditsJson).getAsJsonObject();
                tmdbPersonCreditsCache.put(personId, creditsObj);
            }
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;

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

            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;

            // Combine:
            // 1) Local person search by resolved full personName
            // 2) Full in-memory catalog title + year search across all TMDB credits
            List<KeoDatabase.ChannelItem> personDbChannels = host.db.searchChannelsByPersonName(personName, streamTypeFilter);
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
            List<KeoDatabase.ChannelItem> creditChannels = titles.isEmpty()
                    ? new ArrayList<>()
                    : host.db.searchChannelsByTitles(titles, normTitleYears, streamTypeFilter);
            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;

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

            if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;

            sortSearchChannelItemsDeterministically(mergedResults);
            synchronized (currentResults) {
                currentResults.clear();
                currentResults.addAll(mergedResults);
            }

            if (myGen == host.globalSearchGeneration.get() && "search".equals(host.currentType)) {
                final int totalCount = mergedResults.size();
                final String roleLabel = (!directorTitles.isEmpty() && isDirector) ? "réalisateur" : "filmographie complète";
                host.runOnUiThread(() -> {
                    if (myGen != host.globalSearchGeneration.get() || !"search".equals(host.currentType)) return;
                    boolean resultsHadFocus = (host.recyclerSearchResults != null && host.recyclerSearchResults.hasFocus());
                    String prevFocusedId = (resultsHadFocus && host.activeChannel != null) ? host.activeChannel.id : null;
                    int prevPos = host.searchResultsAdapter != null ? host.searchResultsAdapter.getSelectedPos() : 0;

                    if (host.tvSearchResultsCount != null) {
                        host.tvSearchResultsCount.setText(totalCount + " résultat(s) pour '" + personName + "' (" + roleLabel + ")");
                    }
                    if (host.searchResultsAdapter != null) {
                        host.searchResultsAdapter.setItems(new ArrayList<>(mergedResults));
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
                            host.searchResultsAdapter.setSelectedPos(targetIdx);
                            host.focusRecyclerViewItem(host.recyclerSearchResults, targetIdx);
                        }
                    }
                });
            }

            // Persist person indexing in background AFTER UI is already updated!
            if (!directedBatch.isEmpty()) {
                host.db.indexPersonForChannels(directedBatch, personName, true, false);
            }
            if (!actedBatch.isEmpty()) {
                host.db.indexPersonForChannels(actedBatch, personName, false, true);
            }
        } catch (Exception e) {
            Log.e(MainActivity.TAG, "enrichSearchResultsWithActorCredits error: " + e.getMessage());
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

}
