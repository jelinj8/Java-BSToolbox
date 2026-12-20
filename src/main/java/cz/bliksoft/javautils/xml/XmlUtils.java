package cz.bliksoft.javautils.xml;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Source;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathException;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import javax.xml.xpath.XPathFunction;
import javax.xml.xpath.XPathFunctionResolver;
import javax.xml.xpath.XPathVariableResolver;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;
import org.w3c.dom.ls.DOMImplementationLS;
import org.w3c.dom.ls.LSSerializer;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import cz.bliksoft.javautils.StringUtils;
import cz.bliksoft.javautils.streams.xml.ElementWriter;
import cz.bliksoft.javautils.xml.xpath.ChooseXPathFunction;
import cz.bliksoft.javautils.xml.xpath.Default;
import cz.bliksoft.javautils.xml.xpath.First;
import cz.bliksoft.javautils.xml.xpath.FormatDateFunction;
import cz.bliksoft.javautils.xml.xpath.FormatNumberFunction;
import cz.bliksoft.javautils.xml.xpath.FormatXPathFunction;
import cz.bliksoft.javautils.xml.xpath.IfElseIf;
import cz.bliksoft.javautils.xml.xpath.Join;
import cz.bliksoft.javautils.xml.xpath.LogFunction;
import cz.bliksoft.javautils.xml.xpath.MapXPathFunction;
import cz.bliksoft.javautils.xml.xpath.NowFunction;
import cz.bliksoft.javautils.xml.xpath.SprintfFunction;
import cz.bliksoft.javautils.xml.xpath.UuidFunction;
import cz.bliksoft.javautils.xml.xpath.XPathVarCache;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * https://www.codenotfound.com/2013/07/jaxb-marshal-element-missing-xmlrootelement-annotation.html
 * <ul>
 * <li>zabalení do root objektu:
 * {@code qName = new QName("com.codenotfound.jaxb.model", "car");
 * JAXBElement<Car> root = new JAXBElement<>(qName, Car.class, car);}
 *
 * <li>Rozbalení:
 * {@code JAXBElement<Car> root = jaxbUnmarshaller.unmarshal(new StreamSource(file), Car.class);
 * Car car = root.getValue();}
 * </ul>
 *
 * @author jelinj8
 *
 */
public class XmlUtils {
	private static Logger log = Logger.getLogger(XmlUtils.class.getName());

	private static final String EXTENSIONS_NAMESPACE = "http://bliksoft.cz";

	private static String xslUrl = null;
	private static String oneTimeXslUrl = null;

	private static Marshaller getMarshaller(Class<?>... classes) throws JAXBException {
		JAXBContext context;

		context = JAXBContext.newInstance(classes);
		Marshaller m = context.createMarshaller();
		m.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, Boolean.TRUE);
		if (oneTimeXslUrl != null) {
			m.setProperty("com.sun.xml.internal.bind.xmlHeaders",
					"<?xml-stylesheet type='text/xsl' href=\"" + oneTimeXslUrl + "\" ?>");
			oneTimeXslUrl = null;
		} else if (xslUrl != null)
			m.setProperty("com.sun.xml.internal.bind.xmlHeaders",
					"<?xml-stylesheet type='text/xsl' href=\"" + xslUrl + "\" ?>");
		return m;
	}

	public static Document getDocument(Object obj) throws JAXBException {
		return getDocument(obj, obj.getClass());
	}

	public static Document getDocument(Object obj, Class<?>... classes) throws JAXBException {
		Marshaller m = getMarshaller(classes);
		DOMResult result = new DOMResult();
		m.marshal(obj, result);
		return (Document) result.getNode();
	}

	public static void marshal(Object obj, Writer writer) throws JAXBException {
		marshal(obj, writer, obj.getClass());
	}

	public static void marshal(Object obj, Writer writer, Class<?>... classes) throws JAXBException {
		getMarshaller(classes).marshal(obj, writer);
	}

	public static void marshal(Object obj, File target) throws JAXBException, IOException {
		marshal(obj, target, obj.getClass());
	}

	public static void marshal(Object obj, File target, Class<?>... classes) throws JAXBException, IOException {
		try (FileWriter fw = new FileWriter(target)) {
			getMarshaller(classes).marshal(obj, fw);
		}
	}

	public static void marshal(Object obj, XMLStreamWriter writer) throws JAXBException {
		marshal(obj, writer, obj.getClass());
	}

	public static void marshal(Object obj, XMLStreamWriter writer, Class<?>... classes) throws JAXBException {
		getMarshaller(classes).marshal(obj, writer);
	}

	public static void marshal(Object obj, OutputStream writer) throws JAXBException {
		marshal(obj, writer, obj.getClass());
	}

	public static void marshal(Object obj, OutputStream writer, Class<?>... classes) throws JAXBException {
		getMarshaller(classes).marshal(obj, writer);
	}

	public static Document marshall(Object obj) throws JAXBException {
		Marshaller m = getMarshaller(obj.getClass());
		DOMResult result = new DOMResult();
		m.marshal(obj, result);
		return (Document) result.getNode();
	}

	public static String marshal(Object obj) throws JAXBException {
		return marshal(obj, obj.getClass());
	}

	public static String marshal(Object obj, Class<?>... classes) throws JAXBException {
		StringWriter sw = new StringWriter();
		getMarshaller(classes).marshal(obj, sw);
		return sw.toString();
	}

	public static String marshalSimpleElement(Object obj) throws JAXBException, XMLStreamException {
		return marshalSimpleElement(obj, obj.getClass());
	}

	public static String marshalSimpleElement(Object obj, Class<?>... classes)
			throws JAXBException, XMLStreamException {
		StringWriter sw = new StringWriter();
		getMarshaller(classes).marshal(obj, ElementWriter.filter(sw));
		return sw.toString();
	}

	public static String marshalUnanotated(Object obj) throws JAXBException {
		return marshalUnanotated(obj, obj.getClass());
	}

	@SuppressWarnings("unchecked")
	public static String marshalUnanotated(Object obj, Class<?>... classes) throws JAXBException {
		StringWriter sw = new StringWriter();
		Marshaller m = getMarshaller(classes);
		QName qName = new QName(null, StringUtils.hasTextDefault(obj.getClass().getSimpleName(), "Object"));
		Class<Object> cls = (Class<Object>) obj.getClass();
		JAXBElement<Object> root = new JAXBElement<Object>(qName, cls, obj);
		m.marshal(root, sw);
		return sw.toString();
	}

	public static Document getDocumentUnanotated(Object obj) throws JAXBException {
		return getDocumentUnanotated(obj, obj.getClass());
	}

	@SuppressWarnings("unchecked")
	public static Document getDocumentUnanotated(Object obj, Class<?>... classes) throws JAXBException {
		Marshaller m = getMarshaller(classes);
		QName qName = new QName(null, StringUtils.hasTextDefault(obj.getClass().getSimpleName(), "Object"));
		Class<Object> cls = (Class<Object>) obj.getClass();
		JAXBElement<Object> root = new JAXBElement<Object>(qName, cls, obj);

		DOMResult result = new DOMResult();
		m.marshal(root, result);
		return (Document) result.getNode();
	}

	public static Object unmarshal(String xml, Class<?> cls) throws XMLStreamException, JAXBException {
		return unmarshal(xml, cls, cls);
	}

	public static Object unmarshal(String xml, Class<?> cls, Class<?>... classes)
			throws XMLStreamException, JAXBException {
		JAXBContext jaxbContext = JAXBContext.newInstance(classes);
		Unmarshaller jaxbUnmarshaller = jaxbContext.createUnmarshaller();
		XMLInputFactory factory = XMLInputFactory.newInstance();
		XMLEventReader someSource = factory.createXMLEventReader(new StringReader(xml));
		return jaxbUnmarshaller.unmarshal(someSource, cls).getValue();
	}

	public static Object unmarshal(Node xml, Class<?> cls) throws XMLStreamException, JAXBException {
		return unmarshal(xml, cls, cls);
	}

	public static Object unmarshal(Node xml, Class<?> cls, Class<?>... classes)
			throws XMLStreamException, JAXBException {
		DOMSource xmlSource = new DOMSource(xml);
		JAXBContext jaxbContext = JAXBContext.newInstance(classes);
		Unmarshaller jaxbUnmarshaller = jaxbContext.createUnmarshaller();
		return jaxbUnmarshaller.unmarshal(xmlSource, cls).getValue();
	}

	public static Object unmarshal(File xml, Class<?> cls)
			throws XMLStreamException, JAXBException, FileNotFoundException {
		return unmarshal(xml, cls, cls);
	}

	public static Object unmarshal(File xml, Class<?> cls, Class<?>... classes)
			throws XMLStreamException, JAXBException, FileNotFoundException {
		JAXBContext jaxbContext = JAXBContext.newInstance(classes);
		Unmarshaller jaxbUnmarshaller = jaxbContext.createUnmarshaller();
		XMLInputFactory factory = XMLInputFactory.newInstance();
		XMLEventReader someSource = null;
		FileReader rdr = null;
		try {
			rdr = new FileReader(xml);
			someSource = factory.createXMLEventReader(rdr);
			return jaxbUnmarshaller.unmarshal(someSource, cls).getValue();
		} finally {
			if (someSource != null)
				someSource.close();
			if (rdr != null)
				try {
					rdr.close();
				} catch (IOException e) {
				}
		}
	}

	public static Object unmarshal(InputStream xml, Class<?> cls)
			throws XMLStreamException, JAXBException, FileNotFoundException {
		return unmarshal(xml, cls, cls);
	}

	public static Object unmarshal(InputStream xml, Class<?> cls, Class<?>... classes)
			throws XMLStreamException, JAXBException, FileNotFoundException {
		JAXBContext jaxbContext = JAXBContext.newInstance(classes);
		Unmarshaller jaxbUnmarshaller = jaxbContext.createUnmarshaller();
		XMLInputFactory factory = XMLInputFactory.newInstance();
		XMLEventReader someSource = factory.createXMLEventReader(xml);
		return jaxbUnmarshaller.unmarshal(someSource, cls).getValue();
	}

	public static Document convertStringToDocument(String xmlStr)
			throws SAXException, IOException, ParserConfigurationException {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		DocumentBuilder builder;
		builder = factory.newDocumentBuilder();
		builder.setErrorHandler(new XMLErrorHandler());
		Document doc = builder.parse(new InputSource(new StringReader(xmlStr)));
		return doc;
	}

	public static Document convertStringToDocument(Reader xmlRdr)
			throws SAXException, IOException, ParserConfigurationException {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		DocumentBuilder builder;
		builder = factory.newDocumentBuilder();
		builder.setErrorHandler(new XMLErrorHandler());
		Document doc = builder.parse(new InputSource(xmlRdr));
		return doc;
	}

	public static Node convertStringToNode(String xmlStr) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		DocumentBuilder builder;
		builder = factory.newDocumentBuilder();
		builder.setErrorHandler(new XMLErrorHandler());
		Document doc = builder.parse(new InputSource(new StringReader(xmlStr)));
		Node n = doc.getDocumentElement();
		return n;
	}

	/**
	 * Parses XML from an untrusted source. Unlike
	 * {@link #convertStringToDocument(String)}, a document type declaration is
	 * refused (so there are no external entities and no entity expansion), and each
	 * parser error is thrown instead of logged.
	 *
	 * @param xmlStr the XML text
	 * @return the parsed document, namespace-aware
	 * @throws SAXException                 if the text is not well-formed or has a
	 *                                      DTD
	 * @throws IOException                  if reading fails
	 * @throws ParserConfigurationException if the parser does not support the
	 *                                      restrictions
	 */
	public static Document convertStringToDocumentStrict(String xmlStr)
			throws SAXException, IOException, ParserConfigurationException {
		return convertStringToDocumentStrict(new StringReader(xmlStr));
	}

	/**
	 * Reader variant of {@link #convertStringToDocumentStrict(String)}.
	 *
	 * @param xmlRdr source of the XML text, not closed
	 * @return the parsed document, namespace-aware
	 * @throws SAXException                 if the text is not well-formed or has a
	 *                                      DTD
	 * @throws IOException                  if reading fails
	 * @throws ParserConfigurationException if the parser does not support the
	 *                                      restrictions
	 */
	public static Document convertStringToDocumentStrict(Reader xmlRdr)
			throws SAXException, IOException, ParserConfigurationException {
		return strictDocumentBuilder().parse(new InputSource(xmlRdr));
	}

	/**
	 * Parses XML from an untrusted source, see
	 * {@link #convertStringToDocumentStrict(String)}.
	 *
	 * @param xmlStr the XML text
	 * @return the document element
	 * @throws SAXException                 if the text is not well-formed or has a
	 *                                      DTD
	 * @throws IOException                  if reading fails
	 * @throws ParserConfigurationException if the parser does not support the
	 *                                      restrictions
	 */
	public static Node convertStringToNodeStrict(String xmlStr)
			throws SAXException, IOException, ParserConfigurationException {
		return convertStringToDocumentStrict(xmlStr).getDocumentElement();
	}

	private static DocumentBuilder strictDocumentBuilder() throws ParserConfigurationException {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		factory.setXIncludeAware(false);
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
		factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
		DocumentBuilder builder = factory.newDocumentBuilder();
		builder.setErrorHandler(new ErrorHandler() {
			@Override
			public void warning(SAXParseException exception) {
				log.fine("XML warning: " + exception.getMessage());
			}

			@Override
			public void error(SAXParseException exception) throws SAXException {
				throw exception;
			}

			@Override
			public void fatalError(SAXParseException exception) throws SAXException {
				throw exception;
			}
		});
		return builder;
	}

	public static String getStringFromNode(Node doc) {
		try {
			DOMSource domSource = new DOMSource(doc);
			StringWriter writer = new StringWriter();
			StreamResult result = new StreamResult(writer);
			TransformerFactory tf = JdkTransformerFactory.newInstance();
			Transformer transformer = tf.newTransformer();
			transformer.setOutputProperty(OutputKeys.INDENT, "yes");
			transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
			transformer.transform(domSource, result);
			return writer.toString();
		} catch (TransformerException ex) {
			ex.printStackTrace();
			return null;
		}
	}

	public static Document createDocument(InputStream xmlStream)
			throws ParserConfigurationException, SAXException, IOException {
		DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
		// optional, but recommended
		// process XML securely, avoid attacks like XML External Entities (XXE)
		dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

		// parse XML file
		DocumentBuilder db = dbf.newDocumentBuilder();
		db.setErrorHandler(new XMLErrorHandler());
		Document doc = db.parse(xmlStream);
		return doc;
	}

	public static Document createDocument(File xmlFile) throws ParserConfigurationException, SAXException, IOException {
		DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
		// optional, but recommended
		// process XML securely, avoid attacks like XML External Entities (XXE)
		dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

		// parse XML file
		DocumentBuilder db = dbf.newDocumentBuilder();
		db.setErrorHandler(new XMLErrorHandler());
		Document doc = db.parse(xmlFile);
		return doc;
	}

	public static void writeNode(Node doc, File output) throws IOException {
		try {
			DOMSource domSource = new DOMSource(doc);
			try (FileWriter writer = new FileWriter(output)) {
				StreamResult result = new StreamResult(writer);
				TransformerFactory tf = JdkTransformerFactory.newInstance();
				Transformer transformer = tf.newTransformer();
				transformer.setOutputProperty(OutputKeys.INDENT, "yes");
				transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
				transformer.transform(domSource, result);
			}
		} catch (TransformerException ex) {
			ex.printStackTrace();
		}
	}

	public static Document createDocument(String rootName) {
		DocumentBuilderFactory docFactory = DocumentBuilderFactory.newInstance();
		DocumentBuilder docBuilder;
		try {
			docBuilder = docFactory.newDocumentBuilder();
			docBuilder.setErrorHandler(new XMLErrorHandler());
			Document doc = docBuilder.newDocument();
			Element rootElement = doc.createElement(rootName);
			doc.appendChild(rootElement);
			return doc;
		} catch (ParserConfigurationException e) {
			log.warning("Unable to create XML document");
			return null;
		}
	}

	public static String prettyPrintXml(String source) throws Exception {
		Document doc = XmlUtils.convertStringToDocument(source);
		return prettyPrintXml(doc);
	}

	public static String prettyPrintXml(Node doc) throws Exception {
		doc.normalize();
		XPathExpression xpath;
		NodeList blankTextNodes = null;
		xpath = XPathFactory.newInstance().newXPath().compile("//text()[normalize-space(.) = '']");
		blankTextNodes = (NodeList) xpath.evaluate(doc, XPathConstants.NODESET);
		for (int i = 0; i < blankTextNodes.getLength(); i++) {
			blankTextNodes.item(i).getParentNode().removeChild(blankTextNodes.item(i));
		}

		Transformer transformer = null;
		transformer = JdkTransformerFactory.newInstance().newTransformer();
		transformer.setOutputProperty(OutputKeys.INDENT, "yes");
		transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
		transformer.setOutputProperty(OutputKeys.METHOD, "xml");
		StringWriter sw = new StringWriter();
		StreamResult result = new StreamResult(sw);
		DOMSource src = new DOMSource((doc instanceof Document ? ((Document) doc).getDocumentElement() : doc));
		transformer.transform(src, result);
		return sw.toString();
	}

	public static boolean checkIfNodeExists(Node document, String xpathExpression) throws XPathExpressionException {
		// Create XPathExpression object
		XPathExpression expr = compileXPath(xpathExpression);
		return checkIfNodeExists(document, expr);
	}

	public static boolean checkIfNodeExists(Node document, XPathExpression expr) throws XPathExpressionException {
		// Evaluate expression result on XML document
		NodeList nodes = (NodeList) expr.evaluate(document, XPathConstants.NODESET);

		if (nodes != null && nodes.getLength() > 0) {
			return true;
		}
		return false;
	}

	public static XPathExpression compileXPath(String expression) throws XPathExpressionException {
		// Create XPathFactory object
		XPathFactory xpathFactory = XPathFactory.newInstance();

		// Create XPath object
		XPath xpath = xpathFactory.newXPath();

		if (variableResolver != null)
			xpath.setXPathVariableResolver(variableResolver);

		if (namespaceContext != null)
			xpath.setNamespaceContext(namespaceContext);

		if (defaultFunctionResolver != null)
			xpath.setXPathFunctionResolver(defaultFunctionResolver);

		return xpath.compile(expression);
	}

	private static MapVariableResolver variableResolver = null;

	public static MapVariableResolver getVariableResolver() {
		if (variableResolver == null)
			variableResolver = new MapVariableResolver();
		return variableResolver;
	}

	public static class MapVariableResolver extends HashMap<String, Object> implements XPathVariableResolver {
		private static final long serialVersionUID = -5882477376800172743L;

		@Override
		public Object resolveVariable(QName varName) {
			// if using namespaces, there's more to do here
			String key = varName.getLocalPart();
			return get(key);
		}
	}

	private static volatile BasicNamespaceContext namespaceContext = null;

	public static synchronized BasicNamespaceContext getDefaultNamespaceContext() {
		if (namespaceContext == null)
			namespaceContext = new BasicNamespaceContext();
		return namespaceContext;
	}

	/**
	 * Prefix to namespace URI map, safe for concurrent use. Null keys and values
	 * are not supported.
	 */
	public static class BasicNamespaceContext extends ConcurrentHashMap<String, String> implements NamespaceContext {
		private static final long serialVersionUID = 1L;

		public String getNamespaceURI(String prefix) {
			String res = prefix != null ? get(prefix) : null;
			if (res != null)
				return res;
			else
				return XMLConstants.NULL_NS_URI;
		}

		public String getPrefix(String namespace) {
			for (Entry<String, String> ns : entrySet()) {
				if (namespace.equals(ns.getValue()))
					return ns.getKey();
			}
			return null;
		}

		public Iterator<String> getPrefixes(String namespace) {
			List<String> prefixes = new ArrayList<>();
			for (Entry<String, String> e : entrySet())
				if (namespace.equals(e.getValue()))
					prefixes.add(e.getKey());
			return prefixes.iterator();
		}
	}

	private static volatile BasicFunctionResolver defaultFunctionResolver = null;

	public static synchronized BasicFunctionResolver getDefaultFunctionResolver() {
		if (defaultFunctionResolver == null)
			defaultFunctionResolver = new BasicFunctionResolver();
		return defaultFunctionResolver;
	}

	/**
	 * Binds a namespace prefix for XPath expressions compiled by
	 * {@link #compileXPath(String)} and for functions of the default resolver added
	 * with the same prefix.
	 *
	 * @param prefix       namespace prefix
	 * @param namespaceUri namespace URI
	 */
	public static void registerXPathNamespace(String prefix, String namespaceUri) {
		getDefaultNamespaceContext().put(prefix, namespaceUri);
		getDefaultFunctionResolver().bindNamespace(prefix, namespaceUri);
	}

	/**
	 * A function in the registry of a {@link BasicFunctionResolver}.
	 */
	public static final class RegisteredFunction {
		private final String prefix;
		private final String namespaceUri;
		private final String localName;
		private final int arity;
		private final XPathFunction function;

		RegisteredFunction(String prefix, String namespaceUri, String localName, int arity, XPathFunction function) {
			this.prefix = prefix;
			this.namespaceUri = namespaceUri;
			this.localName = localName;
			this.arity = arity;
			this.function = function;
		}

		public String getPrefix() {
			return prefix;
		}

		/**
		 * @return namespace URI, {@code null} if the prefix is not bound
		 */
		public String getNamespaceUri() {
			return namespaceUri;
		}

		public String getLocalName() {
			return localName;
		}

		/**
		 * @return number of arguments, {@code -1} if the function accepts any
		 */
		public int getArity() {
			return arity;
		}

		public XPathFunction getFunction() {
			return function;
		}

		@Override
		public String toString() {
			return prefix + ":" + localName + (arity < 0 ? "" : ":" + arity);
		}
	}

	/**
	 * Register of custom XPath functions, safe for concurrent use. Functions are
	 * added with a prefix and resolved by the namespace URI the prefix is bound to,
	 * so an expression may use another prefix for the same URI.
	 *
	 * @author jelinj8
	 *
	 */
	public static class BasicFunctionResolver implements XPathFunctionResolver {
		volatile BasicNamespaceContext ctx = null;

		final Map<String, Map<String, XPathFunction>> functions = new ConcurrentHashMap<>();

		/** prefix to namespace URI */
		private final Map<String, String> namespaces = new ConcurrentHashMap<>();

		/** prefixes with the registered XPath extensions */
		private final Set<String> extensionPrefixes = new HashSet<>();

		/**
		 * register a function
		 *
		 * @param prefix       namespace prefix
		 * @param fName        function name, for specific arity add e.g. "fname:3"
		 *                     (attempt for specific first, non-specific if not found)
		 * @param functionImpl implementing object
		 */
		public void addFunction(String prefix, String fName, XPathFunction functionImpl) {
			functions.computeIfAbsent(prefix, k -> new ConcurrentHashMap<>()).put(fName, functionImpl);
		}

		/**
		 * Binds a prefix used in {@link #addFunction} to a namespace URI. Prefixes not
		 * bound here are looked up in the namespace context of the XPath extensions and
		 * in the default one.
		 *
		 * @param prefix       namespace prefix
		 * @param namespaceUri namespace URI
		 */
		public void bindNamespace(String prefix, String namespaceUri) {
			namespaces.put(prefix, namespaceUri);
		}

		/**
		 * @return snapshot of all registered functions sorted by prefix, name and arity
		 */
		public List<RegisteredFunction> getRegisteredFunctions() {
			List<RegisteredFunction> result = new ArrayList<>();
			for (Entry<String, Map<String, XPathFunction>> p : functions.entrySet()) {
				String uri = namespaceOf(p.getKey());
				for (Entry<String, XPathFunction> f : p.getValue().entrySet()) {
					String name = f.getKey();
					int arity = -1;
					int colon = name.lastIndexOf(':');
					if (colon > 0) {
						try {
							arity = Integer.parseInt(name.substring(colon + 1));
							name = name.substring(0, colon);
						} catch (NumberFormatException e) {
							log.warning("Invalid arity of the XPath function " + p.getKey() + ":" + name);
							continue;
						}
					}
					result.add(new RegisteredFunction(p.getKey(), uri, name, arity, f.getValue()));
				}
			}
			result.sort(Comparator.comparing(RegisteredFunction::getPrefix)
					.thenComparing(RegisteredFunction::getLocalName).thenComparingInt(RegisteredFunction::getArity));
			return Collections.unmodifiableList(result);
		}

		private String namespaceOf(String prefix) {
			String uri = namespaces.get(prefix);
			BasicNamespaceContext context = ctx;
			if (uri == null && context != null)
				uri = context.get(prefix);
			context = namespaceContext;
			if (uri == null && context != null)
				uri = context.get(prefix);
			return uri;
		}

		public XPathFunction resolveFunction(QName fname, int arity) {
			if (fname == null)
				throw new NullPointerException("The XPath function name cannot be null.");
			String selector = fname.getLocalPart();
			String uri = fname.getNamespaceURI();
			boolean known = false;

			if (StringUtils.hasLength(uri)) {
				for (Entry<String, Map<String, XPathFunction>> p : functions.entrySet()) {
					if (!uri.equals(namespaceOf(p.getKey())))
						continue;
					known = true;
					XPathFunction res = find(p.getValue(), selector, arity);
					if (res != null)
						return res;
				}
			}

			// the prefix itself decides only when nothing says it means another namespace
			Map<String, XPathFunction> reg = functions.get(fname.getPrefix());
			if (reg != null && (!StringUtils.hasLength(uri) || namespaceOf(fname.getPrefix()) == null)) {
				known = true;
				XPathFunction res = find(reg, selector, arity);
				if (res != null)
					return res;
			}

			if (known)
				log.severe(MessageFormat.format("Failed to get function {0} with arity {1}", fname, arity));
			return null;
		}

		private XPathFunction find(Map<String, XPathFunction> reg, String selector, int arity) {
			XPathFunction res = reg.get(selector + ":" + arity);
			return res != null ? res : reg.get(selector);
		}

		public void registerXPathExtensions() {
			registerXPathExtensions(getDefaultNamespaceContext(), "bsExt");
		}

		public void registerXPathExtensions(BasicNamespaceContext ctx, String nsPrefix) {
			registerXPathExtensions(ctx, nsPrefix, getDefaultFunctionResolver());
		}

		/**
		 * Adds the XPath extensions to {@code functionResolver}. When they are already
		 * there with this prefix, only the namespace is bound in {@code ctx}.
		 *
		 * @param ctx              namespace context used for compiling the expressions
		 * @param nsPrefix         namespace prefix
		 * @param functionResolver the register to add the functions to
		 */
		public void registerXPathExtensions(BasicNamespaceContext ctx, String nsPrefix,
				BasicFunctionResolver functionResolver) {
			this.ctx = ctx;
			ctx.put(nsPrefix, EXTENSIONS_NAMESPACE);
			functionResolver.addXPathExtensions(nsPrefix);
		}

		private synchronized void addXPathExtensions(String nsPrefix) {
			if (extensionPrefixes.contains(nsPrefix))
				return;
			bindNamespace(nsPrefix, EXTENSIONS_NAMESPACE);
			addFunction(nsPrefix, "choose:3", new ChooseXPathFunction());
			addFunction(nsPrefix, "var:2", new XPathVarCache());
			addFunction(nsPrefix, "default:2", new Default());
			addFunction(nsPrefix, "log", new LogFunction());
			addFunction(nsPrefix, "map", new MapXPathFunction());
			addFunction(nsPrefix, "format", new FormatXPathFunction());
			addFunction(nsPrefix, "ifElseIf", new IfElseIf());
			addFunction(nsPrefix, "first", new First());
			addFunction(nsPrefix, "join", new Join());
			addFunction(nsPrefix, "uuid", new UuidFunction());
			addFunction(nsPrefix, "now", new NowFunction());
			addFunction(nsPrefix, "formatDate:2", new FormatDateFunction());
			addFunction(nsPrefix, "formatNumber:2", new FormatNumberFunction());
			addFunction(nsPrefix, "sprintf", new SprintfFunction());
			extensionPrefixes.add(nsPrefix);
		}
	}

	/**
	 * return text representation of object
	 *
	 * @param xRes
	 * @return
	 * @throws XPathException when input is an empty node list (e.g. XPath query
	 *                        returned no nodes)
	 */
	public static String getResultText(Object xRes) throws XPathException {
		if (xRes == null)
			return null;
		if (xRes instanceof String)
			return (String) xRes;

		Object xRes2 = xRes;
		while (xRes2 instanceof NodeList) {
			if (xRes2 instanceof Text)
				return ((Text) xRes2).getNodeValue();

			NodeList nl = (NodeList) xRes2;
			xRes2 = nl.item(0);
			if (xRes2 == null)
				throw new XPathException("Can't get string from an empty node list");
		}

		return ((Node) xRes2).getNodeValue();
	}

	/**
	 * Returns first node
	 *
	 * @param xRes
	 * @return
	 * @throws XPathException if source is an empty NodeList
	 */
	public static Node getFirstResultNode(Object xRes) throws XPathException {
		if (xRes == null)
			return null;
		Object xRes2 = xRes;
		while (xRes2 instanceof NodeList) {
			if (xRes2 instanceof Node)
				return ((Node) xRes2);

			xRes2 = ((NodeList) xRes2).item(0);

			if (xRes2 == null)
				throw new XPathException("Can't get string from an empty node list");
		}

		return (Node) xRes2;
	}

	/**
	 * register XPath functions with default "bsExt" namespace prefix, using default
	 * global namespace context implementation
	 */
	public static void registerXPathExtensions() {
		registerXPathExtensions("bsExt");
	}

	/**
	 * register XPath extensions with custom namespace prefix, using default global
	 * namespace context implementation
	 *
	 * @param nsPrefix
	 */
	public static void registerXPathExtensions(String nsPrefix) {
		getDefaultFunctionResolver().registerXPathExtensions(getDefaultNamespaceContext(), nsPrefix);
	}

	/**
	 * register XPath extensions with custom namespace prefix and provided namespace
	 * context implementation
	 *
	 * @param ctx
	 * @param nsPrefix
	 */
	public static void registerXPathExtensions(BasicNamespaceContext ctx, String nsPrefix) {
		getDefaultFunctionResolver().registerXPathExtensions(ctx, nsPrefix);
	}

	public static void removeWhitespaces(Node doc) throws XPathExpressionException {
		doc.normalize();
		XPathFactory xpathFactory = XPathFactory.newInstance();
		// XPath to find empty text nodes.
		XPathExpression xpathExp = xpathFactory.newXPath().compile("//text()[normalize-space(.) = '']");
		NodeList emptyTextNodes = (NodeList) xpathExp.evaluate(doc, XPathConstants.NODESET);

		// Remove each empty text node from document.
		for (int i = 0; i < emptyTextNodes.getLength(); i++) {
			Node emptyTextNode = emptyTextNodes.item(i);
			emptyTextNode.getParentNode().removeChild(emptyTextNode);
		}
	}

	public static void transformDocument(Node doc, StreamSource template, StreamResult target)
			throws TransformerException {
		transformDocument(doc, template, target, null);
	}

	public static void transformDocument(Node doc, StreamSource template, StreamResult target,
			Map<String, Object> variables) throws TransformerException {
		transform(JdkTransformerFactory.newInstance(), new DOMSource(doc), template, target, variables);
	}

	public static void transform(StreamSource source, StreamSource template, StreamResult target)
			throws TransformerException {
		transform(source, template, target, null);
	}

	public static void transform(StreamSource source, StreamSource template, StreamResult target,
			Map<String, Object> variables) throws TransformerException {
		transform(JdkTransformerFactory.newInstance(), source, template, target, variables);
	}

	/**
	 * Transforms {@code source} with a transformer of the given factory, for
	 * example when the stylesheet needs another XSLT version than the JDK supports.
	 * The variants without a factory always use the transformer of the JDK.
	 *
	 * @param factory   factory of the XSLT processor
	 * @param source    the transformed document
	 * @param template  the stylesheet
	 * @param target    the output
	 * @param variables stylesheet parameters, may be {@code null}
	 * @throws TransformerException if the stylesheet or the transformation fails
	 */
	public static void transform(TransformerFactory factory, Source source, StreamSource template, StreamResult target,
			Map<String, Object> variables) throws TransformerException {
		Templates templates = factory.newTemplates(template);
		Transformer transformer = templates.newTransformer();
		if (variables != null) {
			for (Entry<String, Object> p : variables.entrySet())
				transformer.setParameter(p.getKey(), p.getValue());
		}
		transformer.transform(source, target);
	}

	public static String innerXml(Node node) {
		DOMImplementationLS lsImpl = (DOMImplementationLS) node.getOwnerDocument().getImplementation().getFeature("LS", //$NON-NLS-1$
				"3.0"); //$NON-NLS-1$
		LSSerializer lsSerializer = lsImpl.createLSSerializer();
		lsSerializer.getDomConfig().setParameter("xml-declaration", false); //$NON-NLS-1$
		NodeList childNodes = node.getChildNodes();
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < childNodes.getLength(); i++) {
			sb.append(lsSerializer.writeToString(childNodes.item(i)));
		}
		return sb.toString();
	}

	public static String outerXml(Node node) {
		DOMImplementationLS lsImpl = (DOMImplementationLS) node.getOwnerDocument().getImplementation().getFeature("LS", //$NON-NLS-1$
				"3.0"); //$NON-NLS-1$
		LSSerializer lsSerializer = lsImpl.createLSSerializer();
		lsSerializer.getDomConfig().setParameter("xml-declaration", false); //$NON-NLS-1$
		return lsSerializer.writeToString(node);
	}

	/**
	 * set XSLT url for next "marshall" operation, cleared afterwards (single use).
	 *
	 * @param url
	 */
	public static void setXslUrlOnce(String url) {
		oneTimeXslUrl = url;
	}

	/**
	 * set XSLT url for "marshall" operations, set to null to clear.
	 *
	 * @param url
	 */
	public static void setXslUrl(String url) {
		xslUrl = url;
	}

	/**
	 * set system property to allow downloading external DTD
	 */
	public static void allowExternalDTD() {
		System.setProperty("javax.xml.accessExternalDTD", "all");
	}

	/**
	 * set system property to allow downloading external schemas
	 */
	public static void allowExternalSchema() {
		System.setProperty("javax.xml.accessExternalSchema", "all");
	}

	/**
	 * set system property to allow downloading external stylesheets
	 */
	public static void allowExternalStylesheet() {
		System.setProperty("javax.xml.accessExternalStylesheet", "all");
	}

	/**
	 * get child node by name
	 *
	 * @param node
	 * @param name
	 * @return
	 */
	public static Node getChildByName(Node node, String name) {
		if (node == null)
			return null;
		if (node instanceof Element) {
			NodeList result = ((Element) node).getElementsByTagName(name);
			if (result.getLength() > 0)
				return result.item(0);
		} else {
			Node n = node.getFirstChild();
			while (n != null) {
				if (name.equals(n.getNodeName()))
					return n;
				n = n.getNextSibling();
			}
		}
		return null;
	}

}
