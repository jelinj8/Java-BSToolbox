package cz.bliksoft.javautils.net;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Chooses a proxy by regular expressions matched against the whole URI; the
 * first added one which matches wins. Other selectors can be added before and after
 * the expressions. Thread-safe.
 */
public class PatternProxySelector extends ProxySelector {

	private static final Logger log = Logger.getLogger(PatternProxySelector.class.getName());

	// replaced by a changed copy
	private volatile Map<Pattern, Proxy> rules = Collections.emptyMap();
	private volatile List<ProxySelector> first = Collections.emptyList();
	private volatile List<ProxySelector> last = Collections.emptyList();
	private volatile Proxy defaultProxy;

	/** Adds a rule, or changes the proxy of the rule with the same expression. */
	public synchronized void addRule(String regex, Proxy proxy) {
		Map<Pattern, Proxy> changed = new LinkedHashMap<>(rules);
		for (Entry<Pattern, Proxy> rule : changed.entrySet()) {
			if (rule.getKey().pattern().equals(regex)) {
				rule.setValue(proxy);
				rules = changed;
				return;
			}
		}
		changed.put(Pattern.compile(regex), proxy);
		rules = changed;
	}

	public synchronized void removeRule(String regex) {
		Map<Pattern, Proxy> changed = new LinkedHashMap<>();
		for (Entry<Pattern, Proxy> rule : rules.entrySet()) {
			if (!rule.getKey().pattern().equals(regex))
				changed.put(rule.getKey(), rule.getValue());
		}
		rules = changed;
	}

	/**
	 * Adds a selector. It returns an empty list for a URI it does not decide about.
	 *
	 * @param beforeRules whether it is asked before the rules, or when none matches
	 */
	public synchronized void addSelector(ProxySelector selector, boolean beforeRules) {
		List<ProxySelector> changed = new ArrayList<>(beforeRules ? first : last);
		changed.add(selector);
		if (beforeRules)
			first = changed;
		else
			last = changed;
	}

	public synchronized void removeSelector(ProxySelector selector) {
		first = without(first, selector);
		last = without(last, selector);
	}

	private static List<ProxySelector> without(List<ProxySelector> selectors, ProxySelector removed) {
		List<ProxySelector> changed = new ArrayList<>(selectors);
		changed.remove(removed);
		return changed;
	}

	private static List<Proxy> ask(List<ProxySelector> selectors, URI uri) {
		for (ProxySelector selector : selectors) {
			List<Proxy> selected = selector.select(uri);
			if (selected != null && !selected.isEmpty())
				return selected;
		}
		return null;
	}

	/** @param proxy used when nothing else matches, {@code null} for none */
	public void setDefaultProxy(Proxy proxy) {
		defaultProxy = proxy;
	}

	/** @return the selector asked at last, {@code null} for a direct connection */
	protected ProxySelector getFallback() {
		return null;
	}

	@Override
	public List<Proxy> select(URI uri) {
		List<Proxy> selected = ask(first, uri);
		if (selected != null)
			return selected;
		String text = uri.toString();
		for (Entry<Pattern, Proxy> rule : rules.entrySet()) {
			if (rule.getKey().matcher(text).matches()) {
				log.fine("Found proxy for " + text);
				return Collections.singletonList(rule.getValue());
			}
		}
		selected = ask(last, uri);
		if (selected != null)
			return selected;
		Proxy proxy = defaultProxy;
		if (proxy != null) {
			log.fine("Using default proxy for " + text);
			return Collections.singletonList(proxy);
		}
		if (!rules.isEmpty())
			log.fine("Proxy not found for " + text + " and no default was specified, using direct connection.");
		ProxySelector fallback = getFallback();
		return fallback != null ? fallback.select(uri) : Collections.singletonList(Proxy.NO_PROXY);
	}

	@Override
	public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
		log.log(Level.SEVERE, "Connection to " + uri + " failed.", ioe);
	}
}
