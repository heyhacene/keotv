'use client';

import { useEffect } from 'react';
import Link from 'next/link';
import { Tv, ArrowRight, ShieldCheck } from 'lucide-react';

export default function PortalHomeRedirect() {
  useEffect(() => {
    if (typeof window !== 'undefined') {
      window.location.replace('/sync');
    }
  }, []);

  return (
    <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-6">
      <div className="max-w-md w-full bg-slate-900 border border-white/10 rounded-3xl p-8 text-center space-y-5 shadow-2xl">
        <div className="w-12 h-12 mx-auto rounded-2xl bg-sky-500/20 border border-sky-500/30 flex items-center justify-center">
          <Tv className="w-6 h-6 text-sky-400" />
        </div>
        <h1 className="text-xl font-black text-white">Portail Web KeoTV</h1>
        <p className="text-xs text-slate-400">
          Redirection automatique vers l&apos;espace de synchronisation Cloud...
        </p>
        <div className="flex flex-col gap-2.5 pt-2">
          <Link
            href="/sync"
            className="w-full px-4 py-2.5 rounded-xl bg-sky-500 hover:bg-sky-400 text-slate-950 font-bold text-sm inline-flex items-center justify-center space-x-2 transition"
          >
            <span>Accéder au portail de synchronisation</span>
            <ArrowRight className="w-4 h-4" />
          </Link>
          <Link
            href="/privacy"
            className="w-full px-4 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-slate-300 text-xs font-semibold inline-flex items-center justify-center space-x-1.5 transition"
          >
            <ShieldCheck className="w-4 h-4" />
            <span>Politique de confidentialité</span>
          </Link>
        </div>
      </div>
    </main>
  );
}
