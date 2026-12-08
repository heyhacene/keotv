# Politique de sécurité — KeoTV

## Versions maintenues
Les correctifs de sécurité sont publiés sur la dernière version Build de la branche `main`.

## Signaler une vulnérabilité
Merci de **ne pas ouvrir d'issue publique** pour une faille de sécurité sensible.
Signalez-la de manière responsable en écrivant à `heyhacene@gmail.com` ou via un avis de sécurité privé (GitHub Security Advisories) sur ce dépôt, en précisant :
- la version / le numéro de build concerné ;
- les étapes de reproduction ;
- l'impact estimé.

## Mesures en place dans l'application
- Signature des APK via GitHub Secrets uniquement (aucune clé ni mot de passe dans le dépôt).
- Validation stricte des certificats HTTPS (exceptions explicites serveur par serveur sur choix utilisateur).
- Chiffrement matériel local (`AndroidKeyStore` AES-256-GCM) pour les mots de passe IPTV et jetons Cloud ; `allowBackup="false"`.
- Hachage salé PBKDF2 et temporisation anti-force brute sur le code PIN parental.
- Vérification d'intégrité SHA-256 avant toute installation de mise à jour intégrée.
- Base Cloud Supabase isolée par authentification (`auth.uid() = id` RLS).
