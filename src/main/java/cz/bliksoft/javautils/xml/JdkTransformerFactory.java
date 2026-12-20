package cz.bliksoft.javautils.xml;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.TransformerFactoryConfigurationError;

/**
 * Creates the {@link TransformerFactory} of the JDK, regardless of other XSLT
 * processors on the class path (for example Saxon), whose output differs.
 */
public final class JdkTransformerFactory {

	private static final String JDK8_IMPLEMENTATION = "com.sun.org.apache.xalan.internal.xsltc.trax.TransformerFactoryImpl";

	/** {@code TransformerFactory.newDefaultInstance()}, available since Java 9. */
	private static final Method NEW_DEFAULT_INSTANCE = findNewDefaultInstance();

	private JdkTransformerFactory() {
	}

	private static Method findNewDefaultInstance() {
		try {
			return TransformerFactory.class.getMethod("newDefaultInstance");
		} catch (NoSuchMethodException e) {
			return null;
		}
	}

	/**
	 * @return a new factory of the JDK; on a Java 8 runtime without the usual
	 *         implementation class, the result of
	 *         {@link TransformerFactory#newInstance()}
	 */
	public static TransformerFactory newInstance() {
		if (NEW_DEFAULT_INSTANCE != null) {
			try {
				return (TransformerFactory) NEW_DEFAULT_INSTANCE.invoke(null);
			} catch (IllegalAccessException | InvocationTargetException e) {
				throw new IllegalStateException("Unable to create the XML transformer factory of the JDK", e);
			}
		}
		try {
			return TransformerFactory.newInstance(JDK8_IMPLEMENTATION, null);
		} catch (TransformerFactoryConfigurationError e) {
			return TransformerFactory.newInstance();
		}
	}

}
