package fr.keo.tv;

import android.content.Context;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.security.cert.CertPathValidatorException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509ExtendedTrustManager;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests unitaires déterministes (sans réseau ni matériel réel) pour {@link TlsTrust} :
 * rejet strict des certificats invalides sur serveurs non approuvés, exception ciblée
 * uniquement pour les hôtes approuvés par l'utilisateur, et persistance.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TlsTrustTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        TlsTrust.clear(context);
    }

    @After
    public void tearDown() {
        TlsTrust.clear(context);
    }

    private static SSLSession fakeSessionForHost(final String host) {
        return (SSLSession) Proxy.newProxyInstance(
                SSLSession.class.getClassLoader(),
                new Class<?>[]{SSLSession.class},
                (proxy, method, args) -> {
                    if ("getPeerHost".equals(method.getName())) return host;
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) return false;
                    if (rt == int.class) return 0;
                    if (rt == long.class) return 0L;
                    return null;
                });
    }

    private static final class RejectingTrustManager extends X509ExtendedTrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("client cert rejected");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            throw new CertificateException("client socket cert rejected");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            throw new CertificateException("client engine cert rejected");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("invalid or self-signed server certificate");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            throw new CertificateException("invalid or self-signed server certificate (socket)");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            throw new CertificateException("invalid or self-signed server certificate (engine)");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private static final class StubSSLEngine extends SSLEngine {
        private final SSLSession session;

        StubSSLEngine(String host) {
            super(host, 443);
            this.session = fakeSessionForHost(host);
        }

        @Override public SSLSession getHandshakeSession() { return session; }
        @Override public SSLEngineResult wrap(ByteBuffer[] srcs, int offset, int length, ByteBuffer dst) throws SSLException { return null; }
        @Override public SSLEngineResult unwrap(ByteBuffer src, ByteBuffer[] dsts, int offset, int length) throws SSLException { return null; }
        @Override public Runnable getDelegatedTask() { return null; }
        @Override public void closeInbound() {}
        @Override public boolean isInboundDone() { return true; }
        @Override public void closeOutbound() {}
        @Override public boolean isOutboundDone() { return true; }
        @Override public String[] getSupportedCipherSuites() { return new String[0]; }
        @Override public String[] getEnabledCipherSuites() { return new String[0]; }
        @Override public void setEnabledCipherSuites(String[] suites) {}
        @Override public String[] getSupportedProtocols() { return new String[0]; }
        @Override public String[] getEnabledProtocols() { return new String[0]; }
        @Override public void setEnabledProtocols(String[] protocols) {}
        @Override public SSLSession getSession() { return session; }
        @Override public void beginHandshake() {}
        @Override public SSLEngineResult.HandshakeStatus getHandshakeStatus() { return SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING; }
        @Override public void setUseClientMode(boolean mode) {}
        @Override public boolean getUseClientMode() { return true; }
        @Override public void setNeedClientAuth(boolean need) {}
        @Override public boolean getNeedClientAuth() { return false; }
        @Override public void setWantClientAuth(boolean want) {}
        @Override public boolean getWantClientAuth() { return false; }
        @Override public void setEnableSessionCreation(boolean flag) {}
        @Override public boolean getEnableSessionCreation() { return false; }
    }

    private static final class StubSSLSocket extends SSLSocket {
        private final SSLSession session;

        StubSSLSocket(String host) {
            this.session = fakeSessionForHost(host);
        }

        @Override public SSLSession getHandshakeSession() { return session; }
        @Override public String[] getSupportedCipherSuites() { return new String[0]; }
        @Override public String[] getEnabledCipherSuites() { return new String[0]; }
        @Override public void setEnabledCipherSuites(String[] suites) {}
        @Override public String[] getSupportedProtocols() { return new String[0]; }
        @Override public String[] getEnabledProtocols() { return new String[0]; }
        @Override public void setEnabledProtocols(String[] protocols) {}
        @Override public SSLSession getSession() { return session; }
        @Override public void addHandshakeCompletedListener(HandshakeCompletedListener listener) {}
        @Override public void removeHandshakeCompletedListener(HandshakeCompletedListener listener) {}
        @Override public void startHandshake() {}
        @Override public void setUseClientMode(boolean mode) {}
        @Override public boolean getUseClientMode() { return true; }
        @Override public void setNeedClientAuth(boolean need) {}
        @Override public boolean getNeedClientAuth() { return false; }
        @Override public void setWantClientAuth(boolean want) {}
        @Override public boolean getWantClientAuth() { return false; }
        @Override public void setEnableSessionCreation(boolean flag) {}
        @Override public boolean getEnableSessionCreation() { return false; }
    }

    private static final class StubHttpsURLConnection extends HttpsURLConnection {
        StubHttpsURLConnection(URL url) {
            super(url);
        }

        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
        @Override public Certificate[] getServerCertificates() { return new Certificate[0]; }
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
    }

    private static final class StubHttpURLConnection extends HttpURLConnection {
        StubHttpURLConnection(URL url) {
            super(url);
        }

        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
    }

    @Test
    public void untrustedServerWithInvalidCertIsRejectedByTrustManagerEngine() {
        TlsTrust.HostAwareTrustManager tm = new TlsTrust.HostAwareTrustManager(new RejectingTrustManager());
        try {
            tm.checkServerTrusted(new X509Certificate[0], "RSA", new StubSSLEngine("rogue.example.invalid"));
            fail("Expected CertificateException for untrusted server");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("invalid"));
        }
    }

    @Test
    public void untrustedServerWithInvalidCertIsRejectedByTrustManagerSocketAndNoHostOverload() {
        TlsTrust.trust(context, "approved.example.invalid");
        TlsTrust.HostAwareTrustManager tm = new TlsTrust.HostAwareTrustManager(new RejectingTrustManager());

        try {
            tm.checkServerTrusted(new X509Certificate[0], "RSA", new StubSSLSocket("other.example.invalid"));
            fail("Expected CertificateException on socket for non-approved host");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("socket"));
        }

        try {
            tm.checkServerTrusted(new X509Certificate[0], "RSA");
            fail("Expected CertificateException when no host/engine/socket context is provided");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("invalid"));
        }
    }

    @Test
    public void approvedServerWithInvalidCertIsAcceptedOnlyForThatExactHost() throws Exception {
        TlsTrust.trust(context, "approved.example.invalid");
        TlsTrust.HostAwareTrustManager tm = new TlsTrust.HostAwareTrustManager(new RejectingTrustManager());

        tm.checkServerTrusted(new X509Certificate[0], "RSA", new StubSSLEngine("approved.example.invalid"));
        tm.checkServerTrusted(new X509Certificate[0], "RSA", new StubSSLSocket("APPROVED.EXAMPLE.INVALID"));

        try {
            tm.checkServerTrusted(new X509Certificate[0], "RSA", new StubSSLEngine("evil.example.invalid"));
            fail("Other unapproved host must still be rejected");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("invalid"));
        }

        HostnameVerifier verifier = TlsTrust.createHostAwareVerifier((hostname, session) -> false);
        assertTrue(verifier.verify("approved.example.invalid", fakeSessionForHost("approved.example.invalid")));
        assertFalse(verifier.verify("evil.example.invalid", fakeSessionForHost("evil.example.invalid")));
    }

    @Test
    public void checkClientTrustedNeverBypassesDelegateEvenForTrustedHost() {
        TlsTrust.trust(context, "approved.example.invalid");
        TlsTrust.HostAwareTrustManager tm = new TlsTrust.HostAwareTrustManager(new RejectingTrustManager());

        try {
            tm.checkClientTrusted(new X509Certificate[0], "RSA");
            fail("Client cert 2-arg must throw");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("client"));
        }

        try {
            tm.checkClientTrusted(new X509Certificate[0], "RSA", new StubSSLSocket("approved.example.invalid"));
            fail("Client cert socket must throw");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("client"));
        }

        try {
            tm.checkClientTrusted(new X509Certificate[0], "RSA", new StubSSLEngine("approved.example.invalid"));
            fail("Client cert engine must throw");
        } catch (CertificateException expected) {
            assertTrue(expected.getMessage().contains("client"));
        }
    }

    @Test
    public void configureConnectionOnlyAppliesCustomTlsToApprovedHttpsHosts() throws Exception {
        TlsTrust.trust(context, "selfsigned.example.invalid");

        StubHttpsURLConnection approvedConn = new StubHttpsURLConnection(
                new URL("https://selfsigned.example.invalid:8443/player_api.php"));
        StubHttpsURLConnection otherConn = new StubHttpsURLConnection(
                new URL("https://public.example.invalid/api"));
        StubHttpURLConnection plainHttpConn = new StubHttpURLConnection(
                new URL("http://selfsigned.example.invalid/live"));

        SSLSocketFactory defaultFactory = approvedConn.getSSLSocketFactory();
        HostnameVerifier defaultVerifier = approvedConn.getHostnameVerifier();

        TlsTrust.configureConnection(approvedConn, "https://selfsigned.example.invalid:8443/player_api.php");
        TlsTrust.configureConnection(otherConn, "https://public.example.invalid/api");
        TlsTrust.configureConnection(plainHttpConn, "http://selfsigned.example.invalid/live");

        assertNotSame(defaultFactory, approvedConn.getSSLSocketFactory());
        assertNotSame(defaultVerifier, approvedConn.getHostnameVerifier());
        assertSame(defaultFactory, otherConn.getSSLSocketFactory());
        assertSame(defaultVerifier, otherConn.getHostnameVerifier());
    }

    @Test
    public void trustPersistsAcrossInitAndClearRemovesAllHosts() {
        TlsTrust.trust(context, "Persist.Example.Invalid");
        assertTrue(TlsTrust.hasTrustedHosts());
        assertTrue(TlsTrust.isTrusted("persist.example.invalid"));

        TlsTrust.init(context);
        assertTrue(TlsTrust.hasTrustedHosts());
        assertTrue(TlsTrust.isTrusted("persist.example.invalid"));

        TlsTrust.clear(context);
        assertFalse(TlsTrust.hasTrustedHosts());
        assertFalse(TlsTrust.isTrusted("persist.example.invalid"));

        TlsTrust.init(context);
        assertFalse(TlsTrust.hasTrustedHosts());
    }

    @Test
    @OptIn(markerClass = UnstableApi.class)
    public void createHttpDataSourceFactorySwitchesBetweenDefaultAndOkHttp() {
        TlsTrust.clear(context);
        DataSource.Factory defFactory = TlsTrust.createHttpDataSourceFactory("KeoTV-Test", 4000, 4000);
        assertTrue(defFactory instanceof DefaultHttpDataSource.Factory);

        TlsTrust.trust(context, "iptv.example.invalid");
        DataSource.Factory okFactory = TlsTrust.createHttpDataSourceFactory("", 4000, 4000);
        assertTrue(okFactory instanceof OkHttpDataSource.Factory);
    }

    @Test
    public void isCertificateProblemDetectsCertCausesAndStopsAtDepthLimit() {
        assertTrue(TlsTrust.isCertificateProblem(new CertPathValidatorException("expired")));
        assertTrue(TlsTrust.isCertificateProblem(new SSLPeerUnverifiedException("hostname mismatch")));
        assertTrue(TlsTrust.isCertificateProblem(new IOException("wrap", new CertificateException("bad"))));

        // Build a 10-level chain with CertificateException past the depth=8 cap
        Throwable deep = new CertificateException("too deep");
        for (int i = 0; i < 9; i++) {
            deep = new IOException("layer " + i, deep);
        }
        assertFalse(TlsTrust.isCertificateProblem(deep));
    }
}
