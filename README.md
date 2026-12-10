# 📺 KeoTV — Lecteur IPTV Natif Android TV & Mobile

**KeoTV** (`fr.keo.tv`) est un lecteur IPTV **100 % natif Android en Java** conçu pour **Android TV** (navigation télécommande D-Pad / Leanback) et **smartphones / tablettes Android** (interface tactile). Le dépôt inclut également un petit **portail web Next.js** (déployé sur Vercel) dédié à la synchronisation Cloud optionnelle et à la politique de confidentialité.

> KeoTV est un lecteur multimédia neutre : aucune chaîne, aucun flux vidéo ni aucune playlist n'est intégré ou fourni avec l'application.

---

## 📥 Installation sur Android TV & Fire TV

Pour installer rapidement KeoTV sur votre télévision sans câble :
1. Installez l'application gratuite **Downloader** depuis le Google Play Store ou l'Amazon Appstore.
2. Ouvrez **Downloader** et entrez le **code court à 7 chiffres** :
   > ### **`4317787`**
   *(Ou l'adresse directe : `tinyurl.com/keo-apk`)*
3. Le téléchargement et l'installation de la dernière version débutent automatiquement !

---

## ✨ Fonctionnalités (vérifiées dans l'application native)

* **Multi-offres IPTV (Xtream Codes & M3U)** :
  * Ajout, activation/désactivation, réordonnancement et suppression de plusieurs comptes Xtream ou playlists M3U/M3U8 (avec EPG XMLTV optionnel).
* **Guide TV (EPG) & Replay dynamique** :
  * Timeline horizontale inline sur chaque chaîne avec barre de progression en direct et détails des programmes.
  * Replay / Catchup multi-jours adaptatif selon la durée d'archive de la chaîne (`tv_archive_duration`), avec onglets par jour et bascule automatique entre formats Xtream.
* **Films & Séries (VOD)** :
  * Catalogue en grille, fiches détaillées (synopsis, casting, saisons/épisodes), reprise de lecture persistée localement, passage d'intro, mémorisation des pistes audio et sous-titres.
* **Lecteur AndroidX Media3 (ExoPlayer 1.6.1)** :
  * Accélération matérielle configurable, tampon de lecture ajustable, durée d'affichage de l'OSD réglable, formats d'image (`Adapter`, `Remplir`, `16:9`, `4:3`) et intégration `MediaSession`.
* **Organisation, Favoris & Contrôle Parental** :
  * Favoris transverses, section « Pour vous », recherche locale dans le catalogue SQLite, masquage et réorganisation des bouquets et chaînes.
  * Code PIN parental protégé par hachage PBKDF2 avec temporisation anti-force brute.
* **Interface bilingue & accessibilité** :
  * Langue sélectionnable (Automatique, Français, English) et taille des caractères ajustable.
* **Synchronisation Cloud optionnelle & Sécurité** :
  * Sans compte Cloud, toutes les données restent strictement en local dans SQLite (`WAL`).
  * Compte Cloud optionnel via Supabase Auth (e-mail + mot de passe, isolation `auth.uid() = id` par Row Level Security).
  * Chiffrement local AES-256-GCM des mots de passe et jetons via `AndroidKeyStore`, `allowBackup="false"`, et validation explicite des certificats HTTPS par hôte.

---

## 🎮 Commandes & Raccourcis Télécommande / Clavier

| Touche Télécommande / Clavier | Action |
| :--- | :--- |
| **Flèches directionnelles (`▲` / `▼` / `◀` / `▶`)** | Naviguer dans les menus, bouquets, chaînes, grilles VOD et la timeline EPG horizontale |
| **`OK` / `Entrée`** | Ouvrir la chaîne / le détail VOD, lancer le direct, le replay ou un programme |
| **`Retour` / `Échap`** | Fermer le lecteur, un dialogue ou revenir à l'écran précédent |
| **`▲` / `▼` / `CH+` / `CH-` (en lecture Direct)** | Zapping rapide vers la chaîne précédente ou suivante |
| **`Avance rapide` / `R1` / `Touche Rouge`** | Passer l'intro en lecture vidéo |

---

## 🏗️ Architecture & Stack Technique

* **Application Android (`android/`)** : Java (source/target Java 17), `minSdk 24`, `compileSdk 35`, `targetSdk 35`.
* **Lecteur vidéo** : AndroidX Media3 `1.6.1` (`ExoPlayer`, HLS, OkHttp DataSource, `MediaSession`).
* **Base locale & images** : SQLite natif en mode WAL (`KeoDatabase`), Glide `4.16.0`, Gson `2.10.1`.
* **Variantes de distribution (`android/app/build.gradle`)** :
  * `direct` (`ENABLE_SELF_UPDATE = true`) : produit un `.apk` avec vérification des mises à jour intégrée via GitHub Releases et contrôle d'empreinte **SHA-256** (`UpdateManager`).
  * `playStore` (`ENABLE_SELF_UPDATE = false`) : produit un Android App Bundle (`.aab`) avec mise à jour intégrée désactivée.
* **Portail Web (`app/`, `lib/supabase.ts`, `types/`)** : Next.js 16.5.1 (export statique, Turbopack), React 19, TypeScript, Tailwind CSS 3 et `@supabase/supabase-js`.

---

## 🛠️ Compiler et Tester en Local

### Application Android (`android/`)
Prérequis : JDK 21 et Android SDK (`ANDROID_HOME` ou `android/local.properties`).

```bash
cd android
# Tests unitaires JUnit / Robolectric et analyse statique Android Lint
./gradlew testDirectReleaseUnitTest testPlayStoreReleaseUnitTest lintDirectRelease lintPlayStoreRelease

# Compiler l'APK Direct et le Bundle Play Store (non signés en local)
./gradlew assembleDirectRelease bundlePlayStoreRelease
```

### Portail Web Next.js (racine du dépôt)
Prérequis : Node.js `>= 20.9.0` (Node 22 LTS recommandé).

Variables d'environnement optionnelles (le portail utilise uniquement la clé publique `anon` Supabase côté client) :
* `NEXT_PUBLIC_SUPABASE_URL`
* `NEXT_PUBLIC_SUPABASE_ANON_KEY`

Le schéma SQL de référence pour Supabase se trouve dans [`docs/supabase-schema.sql`](docs/supabase-schema.sql).

```bash
npm ci
npm run dev       # Serveur local sur http://localhost:3000 (redirige vers /sync et /privacy)
npm run build     # Export statique de production
npx tsc -p tsconfig.portal.json --noEmit
```

---

## 🚀 Publication & Signature des Versions

Les builds officiels sont automatisés sur GitHub Actions (`.github/workflows/build-apk.yml`) et analysés par CodeQL (`.github/workflows/codeql.yml`) :
* Exécution des tests unitaires JUnit/Robolectric et d'Android Lint sur `direct` et `playStore`.
* Compilation de `KeoTV.apk` (variante `direct`) et du bundle `.aab` (variante `playStore`).
* Signature cryptographique effectuée exclusivement dans le workflow CI à l'aide des secrets GitHub configurés sur le dépôt (aucune clé ni mot de passe n'est stocké dans le code), accompagnée de la génération des empreintes `.sha256`.
* Publication automatique de l'APK direct et de son empreinte SHA-256 sur GitHub Releases lors des builds sur `main`.
