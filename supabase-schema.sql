-- ==============================================================
-- KeoTV : Table des Comptes Utilisateurs (Authentification Supabase)
-- ==============================================================

CREATE TABLE IF NOT EXISTS public.keotv_users (
  id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  email TEXT UNIQUE,
  username TEXT,
  user_label TEXT,
  playlists JSONB DEFAULT '[]'::jsonb,
  favorites JSONB DEFAULT '[]'::jsonb,
  hidden_groups JSONB DEFAULT '[]'::jsonb,
  hidden_channels JSONB DEFAULT '[]'::jsonb,
  excluded_prefixes JSONB DEFAULT '[]'::jsonb,
  watched_positions JSONB DEFAULT '{}'::jsonb,
  settings JSONB DEFAULT '{}'::jsonb,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT timezone('utc'::text, now()) NOT NULL,
  updated_at TIMESTAMP WITH TIME ZONE DEFAULT timezone('utc'::text, now()) NOT NULL
);

-- Migration sécurisée pour une table keotv_users déjà existante
ALTER TABLE public.keotv_users ADD COLUMN IF NOT EXISTS username TEXT;
ALTER TABLE public.keotv_users ADD COLUMN IF NOT EXISTS settings JSONB DEFAULT '{}'::jsonb;
ALTER TABLE public.keotv_users ALTER COLUMN email DROP NOT NULL;

ALTER TABLE public.keotv_users ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view own profile" ON public.keotv_users;
CREATE POLICY "Users can view own profile" ON public.keotv_users
  FOR SELECT USING (auth.uid() = id);

DROP POLICY IF EXISTS "Users can insert own profile" ON public.keotv_users;
CREATE POLICY "Users can insert own profile" ON public.keotv_users
  FOR INSERT WITH CHECK (auth.uid() = id);

DROP POLICY IF EXISTS "Users can update own profile" ON public.keotv_users;
CREATE POLICY "Users can update own profile" ON public.keotv_users
  FOR UPDATE USING (auth.uid() = id) WITH CHECK (auth.uid() = id);

DROP POLICY IF EXISTS "Users can delete own profile" ON public.keotv_users;
CREATE POLICY "Users can delete own profile" ON public.keotv_users
  FOR DELETE USING (auth.uid() = id);

-- ==============================================================
-- KeoTV : Ancienne table keotv_sync verrouillée (RLS sans politique permissive)
-- ==============================================================

ALTER TABLE IF EXISTS public.keotv_sync ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Accès public par code de synchronisation" ON public.keotv_sync;

-- ==============================================================
-- KeoTV : Table des Retours et Signalements Utilisateurs
-- ==============================================================

CREATE TABLE IF NOT EXISTS public.app_feedback (
  id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
  type TEXT NOT NULL,
  message TEXT NOT NULL,
  device_info JSONB DEFAULT '{}'::jsonb,
  app_version TEXT,
  user_contact TEXT,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT timezone('utc'::text, now()) NOT NULL
);

ALTER TABLE public.app_feedback ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Envoi anonyme de feedback par l'application" ON public.app_feedback;
CREATE POLICY "Envoi anonyme de feedback par l'application" ON public.app_feedback
  FOR INSERT
  WITH CHECK (true);

-- ==============================================================
-- KeoTV : Suppression autonome de compte (RGPD / Play Store)
-- ==============================================================

CREATE OR REPLACE FUNCTION public.delete_own_account()
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
  IF auth.uid() IS NULL THEN
    RAISE EXCEPTION 'Authentification requise';
  END IF;
  DELETE FROM public.keotv_users WHERE id = auth.uid();
  DELETE FROM auth.users WHERE id = auth.uid();
END;
$$;

REVOKE ALL ON FUNCTION public.delete_own_account() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.delete_own_account() FROM anon;
GRANT EXECUTE ON FUNCTION public.delete_own_account() TO authenticated;
