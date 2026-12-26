package cz.bliksoft.javautils.net;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Listens on a local port and forwards every connection to a target, which may
 * be reached through a proxy. A client which does not support proxies connects
 * to the local port instead of the target. It works like {@code ssh -L}.
 */
public class PortForwarder implements Closeable {

	private static final Logger log = Logger.getLogger(PortForwarder.class.getName());

	private static final int BUFFER_SIZE = 16 * 1024;

	/** Opens a connection to the target. */
	public interface Connector {
		Socket connect() throws IOException;
	}

	private final class Connection {
		private final Socket client;
		private volatile Socket target;
		private volatile long lastUse = System.nanoTime();
		private boolean halfClosed;
		private boolean closed;

		Connection(Socket client) {
			this.client = client;
		}

		void run() {
			try {
				target = connector.connect();
				synchronized (this) {
					if (closed) {
						target.close();
						return;
					}
				}
				client.setTcpNoDelay(true);
				target.setTcpNoDelay(true);
				if (idleTimeoutMillis > 0) {
					client.setSoTimeout(idleTimeoutMillis);
					target.setSoTimeout(idleTimeoutMillis);
				}
				executor.execute(() -> pump(target, client, bytesIn));
				pump(client, target, bytesOut);
			} catch (IOException | RuntimeException e) {
				failures.incrementAndGet();
				log.log(Level.WARNING, "Forwarding from " + getLocalAddress() + " failed", e);
				close();
			}
		}

		private void pump(Socket from, Socket to, AtomicLong counter) {
			try {
				InputStream in = from.getInputStream();
				OutputStream out = to.getOutputStream();
				byte[] buffer = new byte[BUFFER_SIZE];
				for (int count = read(in, buffer); count >= 0; count = read(in, buffer)) {
					out.write(buffer, 0, count);
					counter.addAndGet(count);
				}
				to.shutdownOutput(); // the other direction may continue
				endDirection();
			} catch (IOException e) {
				log.log(Level.FINE, "A forwarded connection ended", e);
				close();
			}
		}

		private int read(InputStream in, byte[] buffer) throws IOException {
			while (true) {
				try {
					int count = in.read(buffer);
					lastUse = System.nanoTime();
					return count;
				} catch (SocketTimeoutException e) {
					// data may still flow in the other direction
					if (System.nanoTime() - lastUse >= idleTimeoutMillis * 1_000_000L)
						throw e;
				}
			}
		}

		private void endDirection() {
			boolean both;
			synchronized (this) {
				both = halfClosed;
				halfClosed = true;
			}
			if (both)
				close();
		}

		void close() {
			synchronized (this) {
				if (closed)
					return;
				closed = true;
			}
			closeQuietly(client);
			closeQuietly(target);
			connections.remove(this);
			lastClosed = System.nanoTime();
			permits.release();
		}
	}

	private final ServerSocket server;
	private final Connector connector;
	private final Executor executor;
	private final int idleTimeoutMillis;
	private final Semaphore permits;
	private final Set<Connection> connections = ConcurrentHashMap.newKeySet();
	private final AtomicLong bytesIn = new AtomicLong();
	private final AtomicLong bytesOut = new AtomicLong();
	private final AtomicLong failures = new AtomicLong();
	private volatile long lastClosed = System.nanoTime();
	private volatile boolean closed;

	/**
	 * Starts listening.
	 *
	 * @param local             address to listen on, port 0 for any free one
	 * @param connector         opens connections to the target
	 * @param executor          runs the forwarding; it must have enough threads,
	 *                          two for each connection and one for listening
	 * @param maxConnections    other clients wait
	 * @param idleTimeoutMillis closes connections without any data, 0 for never
	 */
	public PortForwarder(InetSocketAddress local, Connector connector, Executor executor, int maxConnections,
			int idleTimeoutMillis) throws IOException {
		this.connector = connector;
		this.executor = executor;
		this.idleTimeoutMillis = idleTimeoutMillis;
		this.permits = new Semaphore(maxConnections);
		server = new ServerSocket();
		try {
			server.bind(local);
			executor.execute(this::accept);
		} catch (IOException | RuntimeException e) {
			server.close();
			throw e;
		}
	}

	private void accept() {
		while (!closed) {
			try {
				permits.acquire();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			Socket client = null;
			try {
				client = server.accept();
				Connection connection = new Connection(client);
				connections.add(connection);
				if (closed)
					connection.close();
				else
					executor.execute(connection::run);
			} catch (IOException | RuntimeException e) {
				permits.release();
				closeQuietly(client);
				if (closed)
					return;
				log.log(Level.WARNING, "Accepting a connection on " + getLocalAddress() + " failed", e);
				if (server.isClosed())
					return;
			}
		}
	}

	/** @return the address to connect to */
	public InetSocketAddress getLocalAddress() {
		return (InetSocketAddress) server.getLocalSocketAddress();
	}

	public int getActiveConnections() {
		return connections.size();
	}

	/** @return bytes received from the target */
	public long getBytesIn() {
		return bytesIn.get();
	}

	/** @return bytes sent to the target */
	public long getBytesOut() {
		return bytesOut.get();
	}

	/** @return how many times the target was not reached */
	public long getFailures() {
		return failures.get();
	}

	/** @return how long there has been no connection, 0 when there is one */
	public long getUnusedMillis() {
		return connections.isEmpty() ? (System.nanoTime() - lastClosed) / 1_000_000L : 0;
	}

	/** Stops listening and closes all connections. */
	@Override
	public void close() {
		closed = true;
		closeQuietly(server);
		for (Connection connection : connections)
			connection.close();
	}

	private static void closeQuietly(Closeable closeable) {
		if (closeable == null)
			return;
		try {
			closeable.close();
		} catch (IOException e) {
			log.log(Level.FINE, "Closing a connection failed", e);
		}
	}
}
