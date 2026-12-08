import React from 'react';
import Link from 'next/link';
import { ShieldCheck, Lock, Trash2, ArrowLeft } from 'lucide-react';

export default function PrivacyPolicyPage() {
  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 p-4 sm:p-8 font-sans">
      <div className="max-w-3xl mx-auto space-y-6">
        <div className="flex items-center justify-between border-b border-white/10 pb-5">
          <div className="flex items-center space-x-3">
            <div className="w-11 h-11 rounded-2xl bg-sky-500/20 border border-sky-500/30 flex items-center justify-center">
              <ShieldCheck className="w-6 h-6 text-sky-400" />
            </div>
            <div>
              <h1 className="text-xl sm:text-2xl font-black text-white">
                Politique de confidentialité — KeoTV
              </h1>
              <p className="text-xs text-slate-400">
                Dernière mise à jour : 8 décembre 2026
              </p>
            </div>
          </div>
          <Link
            href="/sync"
            className="px-3.5 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs font-semibold text-slate-200 flex items-center space-x-1.5 transition"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Portail Cloud</span>
          </Link>
        </div>

        <section className="bg-slate-900 border border-white/10 rounded-2xl p-5 sm:p-6 space-y-3">
          <h2 className="text-base font-bold text-white">1. Nature de l&apos;application</h2>
          <p className="text-sm text-slate-300 leading-relaxed">
            KeoTV est un lecteur multimédia neutre pour Android TV et appareils mobiles.
            L&apos;application <strong>n&apos;héberge, ne fournit ni ne vend aucun flux vidéo, aucune chaîne TV et aucune playlist</strong>.
            L&apos;utilisateur configure librement sa propre source (Xtream Codes ou M3U) et reste responsable des flux qu&apos;il lit.
          </p>
        </section>

        <section className="bg-slate-900 border border-white/10 rounded-2xl p-5 sm:p-6 space-y-3">
          <h2 className="text-base font-bold text-white">2. Données collectées et finalité</h2>
          <ul className="text-sm text-slate-300 space-y-2 list-disc list-inside leading-relaxed">
            <li>
              <strong>Sans compte Cloud :</strong> aucune donnée personnelle n&apos;est envoyée sur nos serveurs. Vos playlists, favoris et réglages restent uniquement sur votre appareil.
            </li>
            <li>
              <strong>Avec compte Cloud optionnel (Supabase) :</strong> si vous activez la synchronisation multi-appareils, nous enregistrons votre adresse e-mail, vos playlists configurées, vos favoris, vos bouquets/chaînes masqués, vos positions de reprise VOD et vos préférences d&apos;affichage/lecteur, uniquement pour synchroniser vos propres appareils.
            </li>
            <li>
              <strong>Signalements (Feedback) :</strong> si vous envoyez un retour manuel, seuls votre message et des informations techniques minimales (version de l&apos;app, type d&apos;écran) sont transmis.
            </li>
            <li>
              <strong>Aucun traqueur :</strong> KeoTV ne contient aucune régie publicitaire, aucun SDK analytique tiers et ne revend ni ne partage jamais vos données.
            </li>
          </ul>
        </section>

        <section className="bg-slate-900 border border-white/10 rounded-2xl p-5 sm:p-6 space-y-3">
          <h2 className="text-base font-bold text-white flex items-center space-x-2">
            <Lock className="w-4 h-4 text-sky-400" />
            <span>3. Sécurité des données</span>
          </h2>
          <ul className="text-sm text-slate-300 space-y-2 list-disc list-inside leading-relaxed">
            <li>Sur l&apos;appareil Android, le mot de passe IPTV et les jetons de session sont chiffrés localement (AES-256-GCM via AndroidKeyStore) et les sauvegardes système automatiques sont désactivées.</li>
            <li>Dans le Cloud Supabase, l&apos;accès à la table utilisateur est strictement isolé par Row Level Security (<code>auth.uid() = id</code>).</li>
            <li>Toutes les communications Cloud et mises à jour transitent en HTTPS vérifié ; les mises à jour intégrées sont contrôlées par signature cryptographique et empreinte SHA-256.</li>
          </ul>
        </section>

        <section className="bg-slate-900 border border-rose-500/20 rounded-2xl p-5 sm:p-6 space-y-3">
          <h2 className="text-base font-bold text-white flex items-center space-x-2">
            <Trash2 className="w-4 h-4 text-rose-400" />
            <span>4. Vos droits (RGPD) et suppression de compte</span>
          </h2>
          <p className="text-sm text-slate-300 leading-relaxed">
            Vous pouvez supprimer définitivement votre compte Cloud et toutes les données associées à tout moment :
          </p>
          <ul className="text-sm text-slate-300 space-y-1.5 list-disc list-inside">
            <li><strong>Dans l&apos;application Android :</strong> <em>Paramètres → Supprimer mon compte Cloud</em>.</li>
            <li><strong>Sur le portail web :</strong> connectez-vous sur <Link href="/sync" className="text-sky-400 underline">/sync</Link> puis cliquez sur <em>Supprimer mon compte</em>.</li>
            <li><strong>Par e-mail :</strong> écrivez à <a href="mailto:heyhacene@gmail.com" className="text-sky-400 underline">heyhacene@gmail.com</a>.</li>
          </ul>
        </section>

        <section className="bg-slate-900/60 border border-white/5 rounded-2xl p-5 space-y-2 text-xs text-slate-400 leading-relaxed">
          <h2 className="text-sm font-bold text-slate-200">Privacy Policy Summary (English)</h2>
          <p>
            KeoTV is a neutral media player with no built-in content or playlists. Local use sends zero personal data.
            Optional Cloud Sync (via Supabase Auth, protected by strict <code>auth.uid() = id</code> RLS) stores only your email, playlists, favorites, hidden groups/channels, VOD resume positions, and player settings to sync across your devices. No ads, no third-party tracking, no data sharing. Local secrets are encrypted with AndroidKeyStore (AES-256-GCM).
            You can permanently delete your Cloud account and all synced data anytime in the Android app (<em>Settings → Delete Cloud Account</em>), on <Link href="/sync" className="text-sky-400 underline">/sync</Link>, or by contacting <a href="mailto:heyhacene@gmail.com" className="text-sky-400 underline">heyhacene@gmail.com</a>.
          </p>
        </section>
      </div>
    </div>
  );
}
