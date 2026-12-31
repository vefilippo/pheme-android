package com.limelight.home;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.LimelightCryptoProvider;

import java.io.IOException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import okhttp3.Protocol;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** A PC that runs a game, and takes as long to quit it as the test wants. */
public final class QuittingPc implements AutoCloseable {
    private final MockWebServer server = new MockWebServer();
    private final CountDownLatch asked = new CountDownLatch(1), done = new CountDownLatch(1);
    private final X509Certificate certificate;
    private volatile int running;
    /** What it adds to its description, such as the UUID of its game. By default it knows no UUIDs. */
    public volatile String more = "";
    /** What it was told to do, in order: launch, resume or cancel. */
    public final List<String> orders = Collections.synchronizedList(new ArrayList<>());

    public QuittingPc(int running) throws Exception {
        this.running = running;
        // A self-signed certificate, as a PC has. The one made for this device will do.
        LimelightCryptoProvider crypto = PlatformBinding.getCryptoProvider(ApplicationProvider.getApplicationContext());
        certificate = crypto.getClientCertificate();
        KeyStore keys = KeyStore.getInstance(KeyStore.getDefaultType());
        keys.load(null, null);
        keys.setKeyEntry("pc", crypto.getClientPrivateKey(), new char[0], new Certificate[]{certificate});
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, new char[0]);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(managers.getKeyManagers(), null, null);
        // As a PC does. With HTTP/2 the client can lose the end of an answer that has fully arrived.
        server.setProtocols(Collections.singletonList(Protocol.HTTP_1_1));
        server.useHttps(tls.getSocketFactory(), false);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                String verb = request.getRequestUrl().pathSegments().get(0);
                if (!verb.equals("serverinfo")) {
                    orders.add(verb);
                }
                if (verb.equals("launch") || verb.equals("resume")) {
                    if (verb.equals("launch")) {
                        QuittingPc.this.running = Integer.parseInt(request.getRequestUrl().queryParameter("appid"));
                    }
                    return new MockResponse().setBody("<root status_code=\"200\"><gamesession>1</gamesession><resume>1</resume></root>");
                }
                if (verb.equals("cancel")) {
                    asked.countDown();
                    done.await();
                    QuittingPc.this.running = 0;
                    return new MockResponse().setBody("<root status_code=\"200\"><cancel>1</cancel></root>");
                }
                int now = QuittingPc.this.running;
                return new MockResponse().setBody("<root status_code=\"200\"><appversion>7.1.431.0</appversion><state>SUNSHINE_SERVER_"
                        + (now == 0 ? "FREE" : "BUSY") + "</state><currentgame>" + now + "</currentgame><uniqueid>1</uniqueid><PairStatus>1</PairStatus><HttpsPort>" + server.getPort()
                        + "</HttpsPort>" + more + "</root>");
            }
        });
        server.start();
    }

    public void describe(ComputerDetails pc) {
        pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
        pc.httpsPort = server.getPort();
        pc.serverCert = certificate;
        pc.runningGameId = running;
    }

    public boolean isAsked() {
        return asked.getCount() == 0;
    }

    public void finishQuitting() {
        done.countDown();
    }

    @Override
    public void close() throws IOException {
        done.countDown();
        server.shutdown();
    }
}
