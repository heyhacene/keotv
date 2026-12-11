# Plan de découpage — `KeoDatabase.java` et `PlayerActivity.java`

> **Branche** : `decoupage-fichiers` (créée depuis `main` `40905a1`)  
> **Objectif** : découper `KeoDatabase.java` (**3 191 lignes**) et `PlayerActivity.java` (**3 332 lignes**) en petites classes spécialisées (**< 1 500 lignes par fichier**), **sans aucun changement fonctionnel**.

---

## 1. Principes & garanties (zéro régression)

1. **Aucune modification visible de l'extérieur** :
   - Les noms d'activités (`fr.keo.tv.MainActivity`, `fr.keo.tv.PlayerActivity`), l'`AndroidManifest.xml`, les extras / champs statiques `PlayerActivity.pending*`, le nom de la base SQLite (`keotv_native.db`), les tables, les index, et les clés `SharedPreferences` (`keotv_playback_positions` / `positions_json`, `keotv_series_prefs`, `keotv_player`, `keotv_player_prefs`) restent **strictement inchangés**.
   - `KeoDatabase` reste une **façade publique** qui conserve **toutes** ses signatures publiques et délègue aux DAO internes : aucun autre fichier appelant (`MainActivity`, `XtreamClient`, `M3uClient`, `CloudSyncController`, `TmdbSearchHelper`, `VodDetailDialogs`, tests unitaires, etc.) n'a besoin d'être modifié.
2. **Vérification ProGuard / R8 (`minifyEnabled true`) & `AndroidManifest.xml`** :
   - `android/app/proguard-rules.pro` protège déjà `-keep class fr.keo.tv.KeoDatabase$* { *; }` et `-keep class fr.keo.tv.XtreamClient$* { *; }`.
   - Par sécurité, toutes les classes modèles internes de `KeoDatabase` (`CategoryItem`, `ChannelItem`, `PlaylistItem`, `VodCatalogEntry`) ainsi que `PlayerActivity.EpgItem` restent **à l'intérieur de `KeoDatabase` / `PlayerActivity`**.
   - `PlayerActivity` reste l'`AppCompatActivity` déclarée dans `AndroidManifest.xml`.
   - Les nouveaux DAO et contrôleurs seront package-private dans `fr.keo.tv`, référencés directement (sans réflexion ni sérialisation Gson), donc R8/ProGuard n'a besoin d'aucune règle supplémentaire.
3. **Fichiers intouchés par ce chantier** :
   - `.github/workflows/build-apk.yml` (dont la signature), `.github/workflows/codeql.yml`, `TlsTrust.java`, `SecureVault.java`, `UpdateManager.java`, `network_security_config.xml`.
4. **Périmètre des gros fichiers Java** :
   - Ce chantier vise `PlayerActivity.java` (3 332 L) et `KeoDatabase.java` (3 191 L).
   - Pour information transparente, deux autres fichiers dépassent aussi 1 500 lignes (`MainActivity.java` : 2 916 L, `SettingsDialogs.java` : 2 043 L) et restent hors périmètre pour ce lot afin d'éviter un refactoring massif risqué.

---

## 2. Plan de découpage de `KeoDatabase.java` (3 191 lignes → ~900 lignes)

`KeoDatabase` conserve : le cycle de vie `SQLiteOpenHelper` (`getInstance`, `onConfigure`, `onOpen`, `onCreate`, `onUpgrade`, `ensureColumnsExist`, `purgeCache`), la définition des 4 modèles internes (`CategoryItem`, `ChannelItem`, `PlaylistItem`, `VodCatalogEntry`), `CHANNEL_COLUMNS`, `cursorToChannel`, et les **façades publiques 1-ligne** qui délèguent aux 6 nouvelles classes spécialisées.

| # | Nouvelle classe cible | Domaine & méthodes déplacées | Lignes déplacées (env.) | Niveau de risque |
|---|---|---|---:|---|
| 1 | `KeoTitleNormalizer.java` | Normalisation VOD, accents, années, chiffres romains, mots-vides, utilitaires mots-clés : `parseFourDigitYear`, `extractYear`, `splitSubtitleFast`, `hasPreferredLangTagFast`, `stripAccentsLowerFast`, `stripAccents`, `extractCleanTitle`, `normalizeCleanedTitle`, `replaceStandaloneRomanNumeralsFast`, `normalizeTitleForMatch`, `stripLeadingArticle`, `containsWholeWordOrPrefix`, `containsAllWordsInMetadata`, `containsAllWholeWords`, `stripTrailingSingleDigit`, `registerTitleYear`, `addYearToKey`, `isAllDigits` | ~480 L | **Très faible** (fonctions pures `static` sans état ni SQLite) |
| 2 | `KeoSettingsDao.java` | Table `settings` : `getSetting`, `setSetting` | ~45 L | **Très faible** (2 requêtes autonomes) |
| 3 | `KeoPlaylistDao.java` | Offres IPTV multi-comptes : `cursorToPlaylist`, `getAllPlaylists`, `getEnabledPlaylists`, `getPlaylistById`, `getPlaylistForChannel`, `getActivePlaylist`, `savePlaylist`, `setPlaylistEnabled`, `deletePlaylist`, `getChannelCountsByPlaylist`, `appendPlaylistFilter` | ~210 L | **Faible** (bien isolé, délègue juste le chiffrement à `SecureVault`) |
| 4 | `KeoUserStateDao.java` | Favoris, masquages, historique "Pour vous" & reprise Cloud : `getFavoriteChannels` (3 surcharges), `getFavoriteCount` (3 surcharges), `getFavoriteChannelIds`, `toggleFavorite` (2 surcharges), `restoreFavorites`, `getPendingFavoriteIds`, `getHiddenCategoryIds`, `getPendingHiddenCategoryIds`, `restoreHiddenCategories`, `restoreHiddenChannels`, `applyPendingCloudState`, `hideChannel`, `unhideChannel`, `unhideAllChannels`, `getHiddenChannelCount`, `getHiddenChannelIds`, `getHiddenChannels`, `refreshCategoryCount`, `getForYouVodCount`, `getForYouSeriesCount`, `getForYouVod`, `getForYouSeries` | ~500 L | **Faible à moyen** (cohérence entre `hidden_channels`, compteurs de catégories et `PREFS_POSITIONS`) |
| 5 | `KeoCatalogDao.java` | Bouquets, chaînes, replay & synchronisation : `getCategories` (3 surcharges), `getAllCategoriesForManager`, `updateCategoryOrder`, `swapCategoryOrder`, `toggleCategoryHidden`, `resetCategoryOrder`, `swapChannelOrder`, `getReplayCategories` (2 surcharges), `getReplayChannelsByGroup`, `getChannelsByGroup`, `getChannelsByGroupIncludeHidden`, `getChannelsByGroupInternal`, `bulkInsertCategories`, `doBulkInsertCategories`, `bulkInsertChannels`, `doBaseBulkInsertChannels`, `doBulkInsertChannels`, `updateCategoryCounts`, `getChannelCount` (2 surcharges), `getCategoryCount` | ~480 L | **Moyen** (transactions SQLite massives et préservation des favoris / métadonnées existantes lors des resynchros) |
| 6 | `KeoVodSearchDao.java` | Index mémoire VOD & recherche multi-critères : `vodCatalogCache`, `vodByExactNorm`, `vodByFirstWord`, `vodSearchLock`, `invalidateVodCatalogCache`, `warmUpSearchIndexAsync`, `ensureVodCatalogIndex`, `addEntryToMultiMap`, `extractFirstWord`, `indexVodEntryInMaps`, `fetchChannelsByIdsOrdered`, `searchChannels` (2 surcharges), `searchChannelsRaw`, `searchChannelsByPersonName`, `isEntryYearCompatible`, `incrementRootCount`, `searchChannelsByTitles` (2 surcharges), `indexPersonForChannels`, `saveActorsForChannel`, `updateChannelMetadataInMemoryOnly`, `updateChannelMetadata` | ~540 L | **Moyen** (verrou `vodSearchLock` et invalidation du cache partagée avec `KeoPlaylistDao` et `KeoCatalogDao`) |

### Risques identifiés pour `KeoDatabase` et mesures de sécurité
- **Invalidation du cache VOD (`vodSearchLock`)** : `purgeCache`, `ensureColumnsExist` (nettoyage v6), `setPlaylistEnabled` et `deletePlaylist` doivent continuer à appeler l'invalidation du cache de `KeoVodSearchDao`. Solution : injecter la même référence `KeoVodSearchDao` dans `KeoPlaylistDao` et conserver `KeoDatabase.invalidateVodCatalogCache()` comme point d'entrée unique.
- **Migration chiffrement dans `cursorToPlaylist`** : lors de la lecture d'une ancienne playlist non chiffrée, `cursorToPlaylist` chiffre opportunément via `SecureVault.encrypt` sans toucher à `SecureVault.java`. Ce comportement est conservé à l'identique dans `KeoPlaylistDao`.
- **Façades publiques** : les appels existants à `KeoDatabase.normalizeTitleForMatch(...)`, `KeoDatabase.stripAccents(...)`, `db.getCategories(...)`, etc., dans `TmdbSearchHelper`, `VodDetailDialogs`, `CloudSyncController` et les 105 tests continuent de passer par `KeoDatabase` sans aucune modification d'appelant.

**Taille finale estimée de `KeoDatabase.java`** : **~850–950 lignes** (< 1 500).

---

## 3. Plan de découpage de `PlayerActivity.java` (3 332 lignes → ~900 lignes)

`PlayerActivity` reste l'`Activity` Android qui porte le cycle de vie (`onCreate`, `onStop`, `onDestroy`, `attachBaseContext`, `hideSystemUi`), les champs de transfert statiques (`pending*`, `PREFS_POSITIONS`, `KEY_POSITIONS_JSON`, `isPlayerActivityActive`), la classe `EpgItem`, les méthodes `static` pures déjà testées par `PlayerLogicTest` et `ReplayAndLocaleTest` (`getReplayUrlType`, `computeZapTargetIndex`, `resolvePreferredAudioLanguages`, etc.), l'instanciation d'`ExoPlayer`/`MediaSession`, et le câblage entre les contrôleurs ci-dessous.

| # | Nouvelle classe cible | Responsabilité & méthodes déplacées | Lignes déplacées (env.) | Niveau de risque |
|---|---|---|---:|---|
| 1 | `PlayerPositionController.java` | Reprise VOD/Séries, Skip Intro & compte à rebours épisode suivant : `getSavedPositionForUrl`, `clearSavedPositionForUrl`, `saveCurrentPlaybackPosition`, `getCurrentPlayingUrl`, `checkPlaybackProgress`, `performSkipIntro`, `startNextEpisodeCountdown`, `launchNextEpisode`, `dismissNextEpisodeCountdown`, `stopCountdown`, `countdownTickRunnable`, `progressRunnable`, état (`introSkippedForCurrent`, `introAutoHiddenForCurrent`, `introShownAtMs`, `nextEpisodeDismissed`, `nextEpisodeCountdownSeconds`, `isCountdownActive`, `lastSavedPositionAtMs`) | ~220 L | **Faible** (logique autonome écrite dans `keotv_playback_positions`) |
| 2 | `PlayerEpgOverlayController.java` | Incrustation du guide des programmes (Live TV) : `updateEpgOverlayForIndex`, `applyEpgToViews`, `fetchEpgForIndexAsync`, `decodeBase64IfNeeded`, `parseEpgJson`, `parseTimestamp`, `dynamicEpgCache`, `epgFetchExecutor` | ~230 L | **Faible** (lecture cache / requête HTTP courte pour bannière Live + arrêt propre de l'exécuteur dans `onDestroy`) |
| 3 | `PlayerErrorRetryController.java` | Erreurs de lecture, bascule `.m3u8`↔`.ts` et cascade Replay / retries mi-flux : `buildItem`, `handlePlayerError`, `handleReplayReady`, `handleReplayEnded`, `resetReplayForItemTransition`, état (`triedTsFallback`, `replayPlaybackEstablished`, `lastGoodReplayPos`, `replayMidStreamRetries`, `replayPrematureEndRetries`) | ~160 L | **Moyen** (coordination fine avec les événements `Player.Listener` dans `onPlaybackStateChanged` et `onPlayerError`) |
| 4 | `PlayerTrackController.java` | Choix et persistance des pistes audio et sous-titres : `applyLanguagePreferences`, `applyExactTrackOverridesIfSaved`, `updateTrackButtonLabels`, `showStyledTrackSelectionDialog`, `showAudioTrackDialog`, `showSubtitlesDialog`, `TrackSelectCallback` | ~580 L | **Faible à moyen** (code volumineux mais très cohésif autour de `keotv_series_prefs` et de la boîte de dialogue de choix de pistes) |
| 5 | `PlayerZappingController.java` | Zapping circulaire et préchargement silencieux (prefetch) : `zapNextChannel`, `zapPreviousChannel`, `zapChannel`, `scheduleZapPrefetch`, `releasePrefetchPlayer`, `startPrefetch`, `trySwapToPrefetched`, `prefetchRunnable`, état (`prefetchPlayer`, `prefetchTargetIdx`, `prefetchPreparedAtMs`, `lastZapDirection`) | ~240 L | **Moyen à élevé** (bascule entre 2 instances `ExoPlayer`, coupure immédiate du son de l'ancien lecteur, libération dans `onStop`/`onDestroy`) |
| 6 | `PlayerRemoteController.java` | Commandes télécommande D-Pad & gestes tactiles : `handleKeyEvent` (délégué depuis `dispatchKeyEvent`), `createGestureDetector`, `seekRelative`, `togglePlayPause`, `toggleAspectRatio`, `toggleScreenOrientation`, `RESIZE_MODES`, `RESIZE_MODE_NAMES` | ~250 L | **Moyen** (priorité des écrans actifs : erreur → prochain épisode → Skip Intro → OSD → navigation Live vs VOD/Replay ; boucle OK 1er/2e clic) |
| 7 | `PlayerOsdViews.java` | Construction et animation de l'interface superposée (OSD) extraite de `onCreate` : bandeau haut, carte EPG, boutons Skip Intro / Épisode suivant, contrôles centraux, `SeekBar` + timecodes, barre d'options basse, carte Zap, écran d'erreur, spinner, gestion `WindowInsets`, `createOsdButton`, `dp`, `showOsd`, `hideOsdImmediately`, `isOsdVisible`, `toggleOsd`, `showZapFeedback`, `updateTimelineProgress`, `updatePlayPauseButtonIcon`, `updateTitle`, `hideOsdRunnable`, `hideZapRunnable` | ~680 L | **Moyen** (beaucoup de vues et d'`OnKeyListener` entre zones D-Pad ; à extraire en dernier une fois les contrôleurs stabilisés) |

### Risques identifiés pour `PlayerActivity` et mesures de sécurité
- **Multiples `ExoPlayer` au zapping (`PlayerZappingController`)** : risque de fuite mémoire ou double flux audio si `releasePrefetchPlayer()` n'est pas appelé dans `onStop`/`onDestroy` ou si l'ancien lecteur n'est pas muté avant libération. On conserve la séquence exacte ligne pour ligne.
- **Touches télécommande & focus D-Pad (`PlayerRemoteController` + `PlayerOsdViews`)** : `dispatchKeyEvent` reste dans `PlayerActivity` et délègue à `remoteController.handleKeyEvent(event)` pour garder la signature `Activity` exacte tout en allégeant le fichier.
- **Tests unitaires existants** : les méthodes `static` pures testées par `PlayerLogicTest` et `ReplayAndLocaleTest` restent accessibles via `PlayerActivity.<methode>` sans modifier aucun test.

**Taille finale estimée de `PlayerActivity.java`** : **~900–1 050 lignes** (< 1 500).

---

## 4. Ordre d'exécution prévu (1 extraction = 1 commit en français)

Si tu valides ce plan, j'exécuterai **une extraction à la fois** dans l'ordre du moins risqué au plus risqué (13 commits) :
1. `KeoTitleNormalizer` (statique pur)
2. `KeoSettingsDao`
3. `KeoPlaylistDao`
4. `KeoUserStateDao`
5. `KeoCatalogDao`
6. `KeoVodSearchDao`
7. `PlayerPositionController`
8. `PlayerEpgOverlayController`
9. `PlayerErrorRetryController`
10. `PlayerTrackController`
11. `PlayerZappingController`
12. `PlayerRemoteController`
13. `PlayerOsdViews`

### Note importante sur la vérification locale (Windows sans SDK Android)
Ce poste Windows ne dispose ni d'un JDK (`javac`) ni du SDK Android. En conséquence, `./gradlew testDirectReleaseUnitTest` et `lintDirectRelease` ne peuvent pas être exécutés localement après chaque commit ici : ils seront vérifiés sur **GitHub Actions** dès que la branche `decoupage-fichiers` sera poussée (ou si un test/compilation échoue en CI, le commit fautif sera immédiatement corrigé ou annulé sans jamais modifier un test pour le faire passer).
