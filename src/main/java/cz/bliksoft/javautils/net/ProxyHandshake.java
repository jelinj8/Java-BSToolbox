package cz.bliksoft.javautils.net;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Asks a proxy for a connection to a target. The socket is already connected to
 * the proxy, and when the method returns, it leads to the target.
 *
 * <p>
 * Unlike {@link java.net.Proxy}, each connection can have its own credentials and
 * version of the protocol, without any settings of the JVM. A host name is resolved
 * by the proxy, an IP address is passed as it is.
 */
public final class ProxyHandshake {

	private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
	private static final int MAX_HTTP_HEADER = 16 * 1024;

	private ProxyHandshake() {
	}

	/** @param user {@code null} when the proxy does not need credentials */
	public static void socks5(Socket proxy, String host, int port, String user, String password) throws IOException {
		InputStream in = proxy.getInputStream();
		OutputStream out = proxy.getOutputStream();
		out.write(user != null ? new byte[] { 5, 2, 0, 2 } : new byte[] { 5, 1, 0 });
		out.flush();
		byte[] method = read(in, 2);
		if (method[0] != 5)
			throw new IOException("It is not a SOCKS5 proxy");
		if (method[1] == 2 && user != null)
			authenticate(in, out, user, password);
		else if (method[1] != 0)
			throw new IOException("The SOCKS proxy requires " + (user != null ? "another kind of" : "")
					+ " authentication");

		ByteArrayOutputStream request = new ByteArrayOutputStream();
		request.write(new byte[] { 5, 1, 0 });
		byte[] address = address(host);
		if (address == null) {
			request.write(3);
			writeText(request, host, StandardCharsets.US_ASCII);
		} else {
			request.write(address.length == 4 ? 1 : 4);
			request.write(address);
		}
		writePort(request, port);
		out.write(request.toByteArray());
		out.flush();

		byte[] answer = read(in, 4);
		if (answer[1] != 0)
			throw new IOException("The SOCKS proxy refused the connection to " + host + ":" + port + ": "
					+ socks5Error(answer[1]));
		int length = answer[3] == 1 ? 4 : answer[3] == 4 ? 16 : read(in, 1)[0] & 0xff;
		read(in, length + 2); // address used by the proxy
	}

	private static void authenticate(InputStream in, OutputStream out, String user, String password)
			throws IOException {
		ByteArrayOutputStream request = new ByteArrayOutputStream();
		request.write(1);
		writeText(request, user, StandardCharsets.UTF_8);
		writeText(request, password != null ? password : "", StandardCharsets.UTF_8);
		out.write(request.toByteArray());
		out.flush();
		if (read(in, 2)[1] != 0)
			throw new IOException("The SOCKS proxy refused the credentials");
	}

	private static String socks5Error(int code) {
		switch (code) {
		case 2:
			return "not allowed";
		case 3:
			return "network unreachable";
		case 4:
			return "host unreachable";
		case 5:
			return "connection refused";
		case 6:
			return "timeout";
		default:
			return "error " + code;
		}
	}

	/** Version 4a, which accepts host names. IPv6 is not supported. */
	public static void socks4(Socket proxy, String host, int port, String user) throws IOException {
		ByteArrayOutputStream request = new ByteArrayOutputStream();
		request.write(new byte[] { 4, 1 });
		writePort(request, port);
		byte[] address = address(host);
		if (address != null && address.length != 4)
			throw new IOException("SOCKS4 does not support the address " + host);
		request.write(address != null ? address : new byte[] { 0, 0, 0, 1 });
		if (user != null)
			request.write(user.getBytes(StandardCharsets.UTF_8));
		request.write(0);
		if (address == null) {
			request.write(host.getBytes(StandardCharsets.US_ASCII));
			request.write(0);
		}
		proxy.getOutputStream().write(request.toByteArray());
		proxy.getOutputStream().flush();
		int code = read(proxy.getInputStream(), 8)[1];
		if (code != 90)
			throw new IOException(
					"The SOCKS proxy refused the connection to " + host + ":" + port + ": error " + code);
	}

	/** @param user {@code null} when the proxy does not need credentials */
	public static void httpConnect(Socket proxy, String host, int port, String user, String password)
			throws IOException {
		String target = (host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host) + ":" + port;
		if (target.matches("(?s).*\\s.*"))
			throw new IOException("Wrong host name");
		StringBuilder request = new StringBuilder("CONNECT ").append(target).append(" HTTP/1.1\r\nHost: ")
				.append(target).append("\r\n");
		if (user != null) {
			String credentials = user + ":" + (password != null ? password : "");
			request.append("Proxy-Authorization: Basic ")
					.append(Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
					.append("\r\n");
		}
		proxy.getOutputStream().write(request.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
		proxy.getOutputStream().flush();

		// nothing after the header may be read, it already belongs to the target
		InputStream in = proxy.getInputStream();
		StringBuilder answer = new StringBuilder();
		while (answer.length() < 4 || !answer.substring(answer.length() - 4).equals("\r\n\r\n")) {
			if (answer.length() > MAX_HTTP_HEADER)
				throw new IOException("The answer of the HTTP proxy is too long");
			answer.append((char) (read(in, 1)[0] & 0xff));
		}
		String status = answer.substring(0, answer.indexOf("\r\n"));
		if (!status.matches("HTTP/1\\.[01] 2\\d\\d.*"))
			throw new IOException("The HTTP proxy refused the connection to " + target + ": " + status);
	}

	/** @return {@code null} for a host name */
	private static byte[] address(String host) throws IOException {
		boolean literal = IPV4.matcher(host).matches() || host.indexOf(':') >= 0;
		return literal ? InetAddress.getByName(host).getAddress() : null;
	}

	private static void writePort(ByteArrayOutputStream out, int port) {
		out.write(port >> 8);
		out.write(port);
	}

	private static void writeText(ByteArrayOutputStream out, String text, Charset charset) throws IOException {
		byte[] bytes = text.getBytes(charset);
		if (bytes.length > 255)
			throw new IOException("A value is too long for SOCKS5");
		out.write(bytes.length);
		out.write(bytes);
	}

	private static byte[] read(InputStream in, int count) throws IOException {
		byte[] result = new byte[count];
		for (int done = 0; done < count;) {
			int read = in.read(result, done, count - done);
			if (read < 0)
				throw new EOFException("The proxy closed the connection");
			done += read;
		}
		return result;
	}
}
