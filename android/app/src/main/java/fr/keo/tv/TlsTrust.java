package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;

import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.security.KeyStore;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;

/**
 * Validation HTTPS stricte par défaut (certificats du système pour toute l'application).
 * Lorsqu'un utilisateur approuve explicitement un serveur IPTV auto-signé, l'exception
 * n'est appliquée qu'aux connexions ciblées vers ce serveur précis — jamais globalement sur le processus.
 */
public final class TlsTrust {

    private static final String TAG = "TlsTrust";
    private static final String PREFS = "keotv_tls";
    private static final String KEY_HOSTS = "trusted_hosts";

    private static final Set<String> TRUSTED = Collections.synchronizedSet(new HashSet<String>());
    private static volatile SSLSocketFactory hostAwareSocketFactory;
    private static volatile X509TrustManager hostAwareTrustManager;
    private static volatile HostnameVerifier hostAwareVerifier;

    private TlsTrust() {}

    /** À appeler au démarrage : recharge uniquement la liste des serveurs IPTV approuvés. */
    public static synchronized void init(Context context) {
        if (context != null) {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet(KEY_HOSTS, null);
            TRUSTED.clear();
            if (saved != null) {
                for (String h : saved) {
                    if (h != null && !h.isEmpty()) TRUSTED.add(h.toLowerCase(Locale.ROOT));
                }
            }
        }
    }

    public static boolean hasTrustedHosts() {
        return !TRUSTED.isEmpty();
    }

    /**
     * Applique l'exception TLS uniquement sur cette connexion HttpURLConnection si et seulement si
     * son hôte fait partie de la liste blanche approuvée par l'utilisateur.
     */
    public static void configureConnection(HttpURLConnection conn, String urlStr) {
        if (!(conn instanceof HttpsURLConnection)) return;
        String host = hostOf(urlStr);
        if (!isTrusted(host)) return;
        ensureHostAwareTls();
        if (hostAwareSocketFactory != null && hostAwareVerifier != null) {
            HttpsURLConnection https = (HttpsURLConnection) conn;
            https.setSSLSocketFactory(hostAwareSocketFactory);
            https.setHostnameVerifier(hostAwareVerifier);
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    public static DataSource.Factory createHttpDataSourceFactory(String userAgent, int connectTimeoutMs, int readTimeoutMs) {
        String ua = (userAgent != null && !userAgent.isEmpty()) ? userAgent : "KeoTV/1.4";
        if (!hasTrustedHosts()) {
            return new DefaultHttpDataSource.Factory()
                    .setUserAgent(ua)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(connectTimeoutMs)
                    .setReadTimeoutMs(readTimeoutMs);
        }
        ensureHostAwareTls();
        OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true);
        if (hostAwareSocketFactory != null && hostAwareTrustManager != null && hostAwareVerifier != null) {
            clientBuilder.sslSocketFactory(hostAwareSocketFactory, hostAwareTrustManager);
            clientBuilder.hostnameVerifier(hostAwareVerifier);
        }
        return new OkHttpDataSource.Factory(clientBuilder.build())
                .setUserAgent(ua);
    }

    private static synchronized void ensureHostAwareTls() {
        if (hostAwareSocketFactory != null && hostAwareTrustManager != null && hostAwareVerifier != null) {
            return;
        }
        try {
            final HostnameVerifier systemVerifier = HttpsURLConnection.getDefaultHostnameVerifier();
            X509TrustManager tm = new HostAwareTrustManager(systemTrustManager());
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, new TrustManager[]{tm}, null);
            hostAwareTrustManager = tm;
            hostAwareSocketFactory = sc.getSocketFactory();
            hostAwareVerifier = createHostAwareVerifier(systemVerifier);
        } catch (Exception e) {
            LogSafe.e(TAG, "Initialisation TLS ciblée impossible", e);
        }
    }

    static HostnameVerifier createHostAwareVerifier(final HostnameVerifier systemVerifier) {
        return new HostnameVerifier() {
            @Override
            public boolean verify(String hostname, SSLSession session) {
                return isTrusted(hostname) || (systemVerifier != null && systemVerifier.verify(hostname, session));
            }
        };
    }

    public static boolean isTrusted(String host) {
        return host != null && TRUSTED.contains(host.toLowerCase(Locale.ROOT));
    }

    public static void trust(Context context, String host) {
        if (context == null || host == null || host.isEmpty()) return;
        TRUSTED.add(host.toLowerCase(Locale.ROOT));
        persist(context);
    }

    public static void clear(Context context) {
        TRUSTED.clear();
        if (context != null) persist(context);
    }

    private static void persist(Context context) {
        Set<String> copy;
        synchronized (TRUSTED) {
            copy = new HashSet<>(TRUSTED);
        }
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_HOSTS, copy).apply();
    }

    /** Nom d'hôte d'une URL de serveur saisie par l'utilisateur (avec ou sans http://). */
    public static String hostOf(String serverUrl) {
        if (serverUrl == null) return null;
        String u = serverUrl.trim();
        if (u.isEmpty()) return null;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        try {
            String h = new URL(u).getHost();
            return (h == null || h.isEmpty()) ? null : h.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return null;
        }
    }

    /** Vrai si l'erreur vient d'un certificat HTTPS invalide (expiré, auto-signé, mauvais nom...). */
    public static boolean isCertificateProblem(Throwable t) {
        int depth = 0;
        while (t != null && depth++ < 8) {
            if (t instanceof CertPathValidatorException
                    || t instanceof CertificateException
                    || t instanceof SSLPeerUnverifiedException) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    private static X509TrustManager systemTrustManager() throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);
        for (TrustManager t : tmf.getTrustManagers()) {
            if (t instanceof X509TrustManager) return (X509TrustManager) t;
        }
        throw new IllegalStateException("Aucun gestionnaire de confiance système");
    }

    private static String peerHost(Socket socket) {
        try {
            if (socket instanceof SSLSocket) {
                SSLSession s = ((SSLSocket) socket).getHandshakeSession();
                if (s != null && s.getPeerHost() != null) return s.getPeerHost();
            }
            if (socket != null && socket.getInetAddress() != null) return socket.getInetAddress().getHostAddress();
        } catch (Exception ignored) {
            // ignoré volontairement : lecture facultative de l'hôte distant sur socket
        }
        return null;
    }

    private static String peerHost(SSLEngine engine) {
        try {
            if (engine != null) {
                SSLSession s = engine.getHandshakeSession();
                if (s != null && s.getPeerHost() != null) return s.getPeerHost();
                return engine.getPeerHost();
            }
        } catch (Exception ignored) {
            // ignoré volontairement : lecture facultative de l'hôte distant sur moteur TLS
        }
        return null;
    }

    /** Vérifie normalement avec le système ; n'accepte un certificat invalide que pour un serveur approuvé. */
    static final class HostAwareTrustManager extends X509ExtendedTrustManager {
        private final X509TrustManager delegate;

        HostAwareTrustManager(X509TrustManager delegate) {
            this.delegate = delegate;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            delegate.checkClientTrusted(chain, authType);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            if (delegate instanceof X509ExtendedTrustManager) {
                ((X509ExtendedTrustManager) delegate).checkClientTrusted(chain, authType, socket);
            } else {
                delegate.checkClientTrusted(chain, authType);
            }
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            if (delegate instanceof X509ExtendedTrustManager) {
                ((X509ExtendedTrustManager) delegate).checkClientTrusted(chain, authType, engine);
            } else {
                delegate.checkClientTrusted(chain, authType);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            delegate.checkServerTrusted(chain, authType);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            try {
                if (delegate instanceof X509ExtendedTrustManager) {
                    ((X509ExtendedTrustManager) delegate).checkServerTrusted(chain, authType, socket);
                } else {
                    delegate.checkServerTrusted(chain, authType);
                }
            } catch (CertificateException e) {
                if (!isTrusted(peerHost(socket))) throw e;
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            try {
                if (delegate instanceof X509ExtendedTrustManager) {
                    ((X509ExtendedTrustManager) delegate).checkServerTrusted(chain, authType, engine);
                } else {
                    delegate.checkServerTrusted(chain, authType);
                }
            } catch (CertificateException e) {
                if (!isTrusted(peerHost(engine))) throw e;
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return delegate.getAcceptedIssuers();
        }
    }
}
