# Sécurité et gestion des identifiants — KeoTV

Ce document recense l'état réel vérifié dans le code source Android (`android/app/src/main/java/fr/keo/tv/`) et le portail Web (`app/`, `lib/supabase.ts`), à la date de la branche `logs-securite`.

---

## 1. Cartographie du mot de passe IPTV par chemin de code

| Chemin / Composant | Rôle | Stockage / Transit | État de protection |
| :--- | :--- | :--- | :--- |
| **`KeoDatabase.savePlaylist()`** | Enregistrement ou mise à jour d'une offre | SQLite `keotv_native.db` (`playlists.password`) | **Chiffré** via `SecureVault.encrypt(...)` (`AES-256-GCM` `AndroidKeyStore`, préfixe `enc_v1:`, idempotent). |
| **`KeoDatabase.cursorToPlaylist()`** | Lecture des offres et migration héritée | SQLite → RAM (`PlaylistItem.password`) | **Déchiffré** à la volée via `SecureVault.decrypt(...)`. Si une ancienne ligne est encore en clair, **migration automatique et idempotente** en `enc_v1:` dans SQLite. |
| **Perte de clé Keystore (`SecureVault.decrypt`)** | Lecture après réinitialisation / corruption clé | Retour en mémoire | **Aucun plantage** : `SecureVault.decrypt()` capture l'exception et renvoie `""`, permettant à l'interface de redemander le mot de passe. |
| **`PlaylistDialogs`** | Formulaire ajout / édition d'offre | Saisie UI (`EditText` masqué) | Écrit uniquement via `db.savePlaylist(...)` (jamais dans `SharedPreferences`). |
| **`XtreamClient`, `M3uClient`, `VodDetailDialogs`, `EpgReplayDialogs`, `MainActivity`** | Requêtes API Xtream, VOD, Séries, EPG, Replay | RAM uniquement (`PlaylistItem`) | Utilisé en mémoire pour construire les requêtes serveur puis jamais re-persisté en clair dans `playlists`. |
| **`KeoDatabase` table `channels` (`stream_url`)** | URLs de lecture directe des chaînes/VOD | SQLite privé `keotv_native.db` | **En clair** dans le stockage privé de l'application (`MODE_PRIVATE`, `allowBackup="false"`), contenant `/live/<user>/<pass>/...` pour permettre le zapping instantané. |
| **`PlayerActivity` (`keotv_playback_positions`)** | Sauvegarde de reprise VOD / Séries | `SharedPreferences` privé (`MODE_PRIVATE`) | Les clés JSON reprennent la `stream_url` du média. Isolé par le bac à sable Android + `allowBackup="false"`. |
| **Jetons Cloud (`CloudSyncManager`, `keotv_prefs`)** | Session Supabase Auth (`access_token`, `refresh_token`) | `SharedPreferences` privé (`MODE_PRIVATE`) | **Chiffrés** via `SecureVault.encrypt(...)` avec migration idempotente ; `cloud_password` est explicitement supprimé (`.remove("cloud_password")`). |
| **Code PIN parental (`SettingsDialogs`)** | Verrouillage des bouquets adultes | SQLite table `settings` (`parental_pin`) | **Haché avec sel aléatoire PBKDF2** (`SecureVault.hashPin` / `verifyPin`, préfixe `pin_v2_sha256:` ou repli `pin_v2_sha1:` sur API 24–25) + temporisation anti-force brute. |
| **Export / import & sauvegardes Android** | Sauvegarde externe ou cloud système | `AndroidManifest.xml` | Aucun export/import fichier ; `android:allowBackup="false"` empêche ADB / Google Backup d'extraire la base ou les préférences. |

---

## 2. Synchronisation Cloud Supabase (portée et choix architectural)

- **Contenu envoyé (`PlaylistManager.toJsonArray()` → `CloudSyncController` → `CloudSyncManager`)** :
  - Lorsqu'un utilisateur se connecte volontairement à son compte Cloud Supabase (e-mail + mot de passe), la charge JSON envoyée dans la colonne `keotv_users.playlists` inclut les métadonnées de chaque offre ainsi que le champ `password` **en clair dans la requête HTTPS**.
  - Les identifiants sont protégés en transit par **HTTPS**, puis isolés côté base Supabase par **Row Level Security (`auth.uid() = id`)** décrite dans [`supabase-schema.sql`](supabase-schema.sql) : seul le compte authentifié propriétaire peut lire ou modifier sa propre ligne.
- **Pourquoi `SecureVault` (`AndroidKeyStore`) n'est pas utilisé pour Supabase** :
  - La clé AES-256-GCM générée par `AndroidKeyStore` est liée au **matériel d'un appareil précis** et ne sort jamais du téléphone ou de la TV qui l'a créée.
  - Si l'appareil A envoyait un mot de passe chiffré avec sa clé `AndroidKeyStore`, **une deuxième Android TV, un smartphone ou le portail web `/sync` seraient incapables de le déchiffrer**.
- **Évolution possible (non activée à ce stade)** :
  - Pour ajouter un chiffrement bout-en-bout (E2EE) compatible multi-appareils + portail web, il faudrait demander à l'utilisateur une **phrase secrète de coffre Cloud** (dérivée par PBKDF2 en clé AES-GCM sur chaque appareil et dans `/sync`), au prix d'une étape supplémentaire lors de l'appairage et sans récupération possible en cas d'oubli.

---

## 3. Protection des journaux (`LogSafe`) et messages d'erreur

- Tous les appels de journalisation (`LogSafe.d/w/e`), les toasts/dialogues affichant une erreur réseau ou lecteur et `crash.log` passent par [`LogSafe`](../android/app/src/main/java/fr/keo/tv/LogSafe.java).
- `LogSafe.redact(...)` remplace par `***` :
  - Les paramètres `username`, `password`, `user`, `pass`, `pwd`, `token`, `access_token`, `refresh_token`, `apikey`, `api_key`, `key`, `secret` (en query string, `key=val`, `key:val` ou JSON).
  - Les identifiants intégrés dans une URL (`http://user:pass@hôte`).
  - Les chemins de flux Xtream sans `=` (`/live/<user>/<pass>/...`, `/movie/<user>/<pass>/...`, `/series/<user>/<pass>/...`, `/timeshift/<user>/<pass>/...`).
  - Les jetons JWT (`eyJ...`) et en-têtes `Authorization` (`Bearer`, `Basic`, etc.).
- En version **Release** (`BuildConfig.DEBUG == false`), seule la chaîne d'exceptions et messages masqués est écrite (pas de stack trace complète).
