package cz.bliksoft.javautils.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class NetTest {

	private static Proxy proxy(int port) {
		return new Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("proxy", port));
	}

	@Test
	void selectsByPatternsThenSelectorsThenDefault() {
		PatternProxySelector selector = new PatternProxySelector();
		URI uri = URI.create("http://a.example/x");
		assertEquals(Collections.singletonList(Proxy.NO_PROXY), selector.select(uri));
		selector.setDefaultProxy(proxy(1));
		assertEquals(proxy(1), selector.select(uri).get(0));
		ProxySelector other = new ProxySelector() {
			@Override
			public List<Proxy> select(URI u) {
				return u.getHost().startsWith("a") ? Collections.singletonList(proxy(2)) : Collections.emptyList();
			}

			@Override
			public void connectFailed(URI u, java.net.SocketAddress sa, IOException e) {
				// not used
			}
		};
		selector.addSelector(other, false);
		assertEquals(proxy(2), selector.select(uri).get(0));
		assertEquals(proxy(1), selector.select(URI.create("http://b.example/")).get(0));
		selector.addRule("http://a.*", proxy(3));
		selector.addRule(".*", proxy(4));
		assertEquals(proxy(3), selector.select(uri).get(0));
		selector.addSelector(other, true);
		assertEquals(proxy(2), selector.select(uri).get(0));
		selector.removeSelector(other);
		assertEquals(proxy(3), selector.select(uri).get(0));
		selector.removeRule("http://a.*");
		assertEquals(proxy(4), selector.select(uri).get(0));
		selector.removeRule(".*");
		assertEquals(proxy(1), selector.select(uri).get(0));
	}

	@Test
	void theRegistryKeepsItsApi() {
		ProxySelectorRegistry.registerUrl("http://x/", proxy(5));
		ProxySelectorRegistry.register("ftp:.*", proxy(6));
		try {
			ProxySelectorRegistry registry = ProxySelectorRegistry.getInstance();
			assertEquals(proxy(5), registry.select(URI.create("http://x/")).get(0));
			assertEquals(proxy(6), registry.select(URI.create("ftp://x/")).get(0));
		} finally {
			ProxySelectorRegistry.unregisterUrl("http://x/");
			ProxySelectorRegistry.unregister("ftp:.*");
		}
		assertEquals(Proxy.NO_PROXY, ProxySelectorRegistry.getInstance().select(URI.create("http://x/")).get(0));
	}

	private static String talk(InetSocketAddress address, String text) throws IOException {
		try (Socket socket = new Socket(address.getAddress(), address.getPort())) {
			socket.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
			socket.shutdownOutput();
			ByteArrayOutputStream answer = new ByteArrayOutputStream();
			InputStream in = socket.getInputStream();
			for (int b = in.read(); b >= 0; b = in.read())
				answer.write(b);
			return answer.toString("UTF-8");
		}
	}

	@Test
	void forwardsConnections() throws Exception {
		ExecutorService threads = Executors.newCachedThreadPool();
		InetSocketAddress any = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
		try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
			threads.execute(() -> {
				while (!server.isClosed()) {
					try (Socket s = server.accept()) { // answers after the whole question
						ByteArrayOutputStream question = new ByteArrayOutputStream();
						for (int b = s.getInputStream().read(); b >= 0; b = s.getInputStream().read())
							question.write(b);
						s.getOutputStream().write(('<' + question.toString("UTF-8") + '>').getBytes("UTF-8"));
					} catch (IOException e) {
						return;
					}
				}
			});
			try (PortForwarder forwarder = new PortForwarder(any,
					() -> new Socket(server.getInetAddress(), server.getLocalPort()), threads, 1, 0)) {
				for (int i = 0; i < 5; i++)
					assertEquals("<question" + i + ">", talk(forwarder.getLocalAddress(), "question" + i));
				assertEquals(55, forwarder.getBytesIn());
				assertEquals(45, forwarder.getBytesOut());
				assertEquals(0, forwarder.getFailures());
			}
			try (PortForwarder broken = new PortForwarder(any, () -> {
				throw new IOException("no route");
			}, threads, 5, 0)) {
				try {
					assertEquals("", talk(broken.getLocalAddress(), "x"));
				} catch (IOException e) {
					// reset, when it was closed before the question was read
				}
				assertEquals(1, broken.getFailures());
			}
			try (PortForwarder idle = new PortForwarder(any,
					() -> new Socket(server.getInetAddress(), server.getLocalPort()), threads, 5, 100);
					Socket silent = new Socket(idle.getLocalAddress().getAddress(), idle.getLocalAddress().getPort())) {
				silent.setSoTimeout(10_000);
				int end;
				try {
					end = silent.getInputStream().read();
				} catch (java.net.SocketException e) {
					end = -1;
				}
				assertTrue(end == -1 || end == '<');
			}
		} finally {
			threads.shutdownNow();
		}
	}
}
