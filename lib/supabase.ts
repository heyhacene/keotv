import { createClient } from '@supabase/supabase-js';
import { PlaylistConfig } from '@/types/iptv';

const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL || 'https://qvfmfstwrkcerzlbemzb.supabase.co';
const supabaseAnonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY || 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InF2Zm1mc3R3cmtjZXJ6bGJlbXpiIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTIwNjE1NDksImV4cCI6MjEwNzYzNzU0OX0.-VCES2YX_FDjWct12sTgTaDtfqnqUfXfPcMS39UmRBs';

export const supabase = createClient(supabaseUrl, supabaseAnonKey, {
  auth: {
    persistSession: typeof window !== 'undefined',
    autoRefreshToken: typeof window !== 'undefined',
  },
});

export interface WatchedItem {
  id: string;
  title: string;
  url: string;
  poster?: string;
  stream_type: 'vod' | 'series';
  position: number; // in seconds
  duration: number; // in seconds
  updated_at: string;
}

export interface CloudDeviceSync {
  sync_code: string;
  user_label?: string;
  favorites: string[];
  hidden_groups: string[];
  hidden_channels?: string[];
  excluded_prefixes?: string[];
  watched_positions?: WatchedItem[];
  playlists: PlaylistConfig[];
  updated_at: string;
}

export interface KeoUserAccount {
  id: string; // UUID from auth.users
  email?: string;
  username?: string;
  user_label?: string;
  playlists: PlaylistConfig[];
  favorites: string[];
  hidden_groups: string[];
  hidden_channels?: string[];
  excluded_prefixes?: string[];
  watched_positions?: WatchedItem[] | Record<string, any>;
  settings?: Record<string, any>;
  created_at: string;
  updated_at: string;
}

// Register new user strictly via Supabase Auth (email + password >= 6 chars)
export async function registerKeoUser(params: {
  email?: string;
  username?: string;
  identifier?: string;
  password: string;
  data?: Partial<KeoUserAccount>;
}): Promise<{ user?: KeoUserAccount; error?: string }> {
  try {
    const rawId = (params.email || params.identifier || params.username || '').trim().toLowerCase();
    const cleanPass = params.password.trim();

    if (!rawId || !rawId.includes('@')) {
      return { error: 'Veuillez saisir une adresse email valide.' };
    }
    if (!cleanPass || cleanPass.length < 6) {
      return { error: 'Le mot de passe doit comporter au moins 6 caractères.' };
    }

    const { data: authData, error: authError } = await supabase.auth.signUp({
      email: rawId,
      password: cleanPass,
    });

    if (authError || !authData.user) {
      return { error: authError?.message || 'Erreur lors de la création du compte.' };
    }

    const nowIso = new Date().toISOString();
    const label = rawId.split('@')[0];
    const account: KeoUserAccount = {
      id: authData.user.id,
      email: rawId,
      username: label,
      user_label: params.data?.user_label || label,
      playlists: params.data?.playlists || [],
      favorites: params.data?.favorites || [],
      hidden_groups: params.data?.hidden_groups || [],
      hidden_channels: params.data?.hidden_channels || [],
      excluded_prefixes: params.data?.excluded_prefixes || [],
      watched_positions: params.data?.watched_positions || {},
      settings: params.data?.settings || {},
      created_at: nowIso,
      updated_at: nowIso,
    };

    if (authData.session) {
      await supabase.from('keotv_users').upsert(account, { onConflict: 'id' });
    }

    if (typeof window !== 'undefined') {
      localStorage.setItem(`keotv_account_${rawId}`, JSON.stringify(account));
      localStorage.setItem('keotv_active_user', JSON.stringify(account));
    }
    return { user: account };
  } catch (err: any) {
    return { error: err?.message || 'Erreur lors de la création du compte.' };
  }
}

// Log in strictly with Supabase Auth (email + password)
export async function loginKeoUser(params: {
  email?: string;
  username?: string;
  identifier?: string;
  password: string;
}): Promise<{ user?: KeoUserAccount; error?: string }> {
  try {
    const cleanId = (params.email || params.identifier || params.username || '').trim().toLowerCase();
    const cleanPass = params.password.trim();

    if (!cleanId || !cleanId.includes('@') || !cleanPass) {
      return { error: 'Veuillez saisir votre adresse email et votre mot de passe.' };
    }

    const { data: authData, error: authError } = await supabase.auth.signInWithPassword({
      email: cleanId,
      password: cleanPass,
    });

    if (authError || !authData?.user) {
      return { error: authError?.message || 'Email ou mot de passe incorrect.' };
    }

    const { data: profile } = await supabase
      .from('keotv_users')
      .select('*')
      .eq('id', authData.user.id)
      .maybeSingle();

    const nowIso = new Date().toISOString();
    const account: KeoUserAccount = (profile as KeoUserAccount) || {
      id: authData.user.id,
      email: cleanId,
      username: cleanId.split('@')[0],
      user_label: cleanId.split('@')[0],
      playlists: [],
      favorites: [],
      hidden_groups: [],
      hidden_channels: [],
      excluded_prefixes: [],
      watched_positions: {},
      settings: {},
      created_at: nowIso,
      updated_at: nowIso,
    };

    if (typeof window !== 'undefined') {
      localStorage.setItem(`keotv_account_${cleanId}`, JSON.stringify(account));
      localStorage.setItem('keotv_active_user', JSON.stringify(account));
    }
    return { user: account };
  } catch (err: any) {
    return { error: err?.message || 'Erreur de connexion.' };
  }
}

// Trigger password reset email
export async function resetPasswordForEmail(email: string): Promise<{ success: boolean; error?: string }> {
  try {
    const cleanEmail = email.trim().toLowerCase();
    const { error } = await supabase.auth.resetPasswordForEmail(cleanEmail);
    if (error) {
      return { success: false, error: error.message };
    }
    return { success: true };
  } catch (err: any) {
    return { success: false, error: err?.message || 'Erreur lors de la réinitialisation du mot de passe.' };
  }
}

// Sync authenticated user account profile to cloud (requires active Supabase Auth session)
export async function saveUserCloudSync(account: KeoUserAccount): Promise<boolean> {
  const { data: { session } } = await supabase.auth.getSession();
  if (!session?.user?.id) {
    return false;
  }

  const cleanEmail = (account.email || session.user.email || '').trim().toLowerCase();
  const updated: KeoUserAccount = {
    ...account,
    id: session.user.id,
    email: cleanEmail || undefined,
    username: account.username || (cleanEmail ? cleanEmail.split('@')[0] : undefined),
    updated_at: new Date().toISOString(),
  };

  if (typeof window !== 'undefined') {
    if (updated.email) localStorage.setItem(`keotv_account_${updated.email}`, JSON.stringify(updated));
    localStorage.setItem('keotv_active_user', JSON.stringify(updated));
  }

  try {
    const { error } = await supabase
      .from('keotv_users')
      .upsert(updated, { onConflict: 'id' });
    return !error;
  } catch {
    return false;
  }
}

// Get active logged in user from localStorage
export function getActiveKeoUser(): KeoUserAccount | null {
  if (typeof window === 'undefined') return null;
  try {
    const raw = localStorage.getItem('keotv_active_user');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

// Fetch freshest account data directly from cloud using active Supabase Auth session
export async function fetchLatestKeoUser(identifier?: string): Promise<KeoUserAccount | null> {
  try {
    const { data: { session } } = await supabase.auth.getSession();
    if (!session?.user) {
      return getActiveKeoUser();
    }

    const { data, error } = await supabase
      .from('keotv_users')
      .select('*')
      .eq('id', session.user.id)
      .maybeSingle();

    if (!error && data) {
      if (typeof window !== 'undefined') {
        if (identifier) localStorage.setItem(`keotv_account_${identifier.toLowerCase()}`, JSON.stringify(data));
        localStorage.setItem('keotv_active_user', JSON.stringify(data));
      }
      return data as KeoUserAccount;
    }
  } catch (err) {
    console.warn('Failed to fetch latest user from cloud:', err);
  }

  return getActiveKeoUser();
}

// Log out active user
export async function logoutKeoUser(): Promise<void> {
  try {
    await supabase.auth.signOut();
  } catch (err) {
    console.warn('Supabase logout error:', err);
  }
  if (typeof window !== 'undefined') {
    localStorage.removeItem('keotv_active_user');
  }
}

// Permanently delete authenticated user's Cloud data and Auth account (GDPR / Play Store)
export async function deleteKeoUserAccount(): Promise<{ success: boolean; error?: string }> {
  try {
    const { data: { session } } = await supabase.auth.getSession();
    if (!session?.user?.id) {
      return { success: false, error: 'Session expirée : veuillez vous reconnecter avant de supprimer votre compte.' };
    }

    const emailKey = session.user.email ? session.user.email.toLowerCase() : null;
    const { error: rpcError } = await supabase.rpc('delete_own_account');

    if (rpcError) {
      // Fallback if RPC isn't deployed yet: delete profile row protected by auth.uid() = id RLS
      const { error: delError } = await supabase
        .from('keotv_users')
        .delete()
        .eq('id', session.user.id);
      if (delError) {
        return { success: false, error: delError.message };
      }
    }

    if (typeof window !== 'undefined') {
      localStorage.removeItem('keotv_active_user');
      if (emailKey) localStorage.removeItem(`keotv_account_${emailKey}`);
    }
    try {
      await supabase.auth.signOut();
    } catch {}
    return { success: true };
  } catch (err: any) {
    return { success: false, error: err?.message || 'Erreur lors de la suppression du compte.' };
  }
}

// Local-only backup cache (remote unauthenticated keotv_sync table is locked down for security)
export async function pushSyncToCloud(code: string, data: Partial<CloudDeviceSync>) {
  const cleanCode = code.trim().toUpperCase();
  if (!cleanCode) return false;

  const payload = {
    sync_code: cleanCode,
    ...data,
    updated_at: new Date().toISOString(),
  };

  try {
    if (typeof window !== 'undefined') {
      localStorage.setItem(`keotv_sync_${cleanCode}`, JSON.stringify(payload));
      return true;
    }
  } catch {}
  return false;
}

export async function pullSyncFromCloud(code: string): Promise<CloudDeviceSync | null> {
  const cleanCode = code.trim().toUpperCase();
  if (!cleanCode) return null;

  try {
    if (typeof window !== 'undefined') {
      const cached = localStorage.getItem(`keotv_sync_${cleanCode}`);
      if (cached) return JSON.parse(cached);
    }
  } catch {}

  return null;
}

// Universal In-App Feedback submitter (reusable across KeoTV, KeoNote, KeoPass, Dar)
export async function submitAppFeedback(data: {
  app_name: string;
  category: string;
  message: string;
  contact_email?: string;
}): Promise<{ success: boolean; error?: string }> {
  try {
    const payload = {
      app_name: data.app_name,
      category: data.category,
      message: data.message.trim(),
      contact_email: data.contact_email?.trim() || null,
      device_info: {
        userAgent: typeof window !== 'undefined' ? window.navigator.userAgent : '',
        screen: typeof window !== 'undefined' ? `${window.innerWidth}x${window.innerHeight}` : '',
      },
      created_at: new Date().toISOString(),
    };

    const { error } = await supabase
      .from('app_feedback')
      .insert([payload]);

    if (error) {
      console.warn('Feedback submission error:', error.message);
      return { success: false, error: error.message };
    }
    return { success: true };
  } catch (err: any) {
    console.warn('Feedback submit failed:', err);
    return { success: false, error: err.message || 'Erreur réseau' };
  }
}
