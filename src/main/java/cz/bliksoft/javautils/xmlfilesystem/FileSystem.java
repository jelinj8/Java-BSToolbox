package cz.bliksoft.javautils.xmlfilesystem;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.w3c.dom.DOMException;
import org.w3c.dom.Document;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import cz.bliksoft.javautils.EnvironmentUtils;
import cz.bliksoft.javautils.StringUtils;
import cz.bliksoft.javautils.exceptions.InitializationException;

/**
 * core of the FileSystem and working with it
 *
 */
public final class FileSystem {
	private static final Logger log = Logger.getLogger(FileSystem.class.getName());

	public static final String DEFAULT_TRANSLATION_ATTR_NAME = "default"; //$NON-NLS-1$
	public static final String TRANSLATION_ROOT_NAME = "translations"; //$NON-NLS-1$

	private static HashMap<String, String> translations = new HashMap<>();
	// private Document rootDoc;
	private FileObject root;

	private static String localeCode = Locale.getDefault().getLanguage();

	private FileSystem() {
		try {
			root = new FileObject();
		} catch (Exception ex) {
			log.log(Level.SEVERE, (String) null, ex);
		}
	}

	// public void importFile(File classpathRoot, String resourceId) {
	//
	// }

	public void importXml(InputStream f, String resourceId) {
		importXml(f, resourceId, false, null, root);
	}

	/**
	 * Like {@link #importXml(InputStream, String)}, but a malformed document (also
	 * an included one), a missing required file or an entry changing the type of an
	 * existing one without {@code replace="true"} throws instead of being only
	 * logged. What was imported before the error stays in the filesystem.
	 *
	 * @throws InitializationException with the resource, line and column
	 */
	public void importXmlStrict(InputStream f, String resourceId) {
		if (f == null)
			throw new InitializationException("Empty stream (" + resourceId + ")");
		Boolean previous = FileObject.STRICT_IMPORT.get();
		FileObject.STRICT_IMPORT.set(Boolean.TRUE);
		try {
			importXml(f, resourceId, false, null, root);
		} finally {
			if (previous == null)
				FileObject.STRICT_IMPORT.remove();
			else
				FileObject.STRICT_IMPORT.set(previous);
		}
	}

	/**
	 * Reads a document into a tree of its own, which is not part of the filesystem,
	 * for example a configuration that is checked first and used later or never. A
	 * malformed document is an error, as in {@link #importXmlStrict}. Ids and
	 * symlinks in the document are still resolved in the default filesystem.
	 *
	 * @param f          the document, with the root element {@code <root>}
	 * @param resourceId names the document in messages
	 * @return the unnamed root folder holding the {@code <file>} elements of the
	 *         document
	 * @throws InitializationException when the document is malformed or empty
	 */
	public static FileObject parseDetached(InputStream f, String resourceId) {
		if (f == null)
			throw new InitializationException("Empty stream (" + resourceId + ")");
		FileObject root = new FileObject();
		Boolean previous = FileObject.STRICT_IMPORT.get();
		FileObject.STRICT_IMPORT.set(Boolean.TRUE);
		try {
			getDefault().importXml(f, resourceId, false, null, root);
		} finally {
			if (previous == null)
				FileObject.STRICT_IMPORT.remove();
			else
				FileObject.STRICT_IMPORT.set(previous);
		}
		return root;
	}

	private static boolean isStrict() {
		return Boolean.TRUE.equals(FileObject.STRICT_IMPORT.get());
	}

	private static String position(String resourceId, SAXParseException e) {
		return resourceId + "[" + e.getLineNumber() + ":" + e.getColumnNumber() + "]: " + e.getMessage();
	}

	/**
	 * imports the elements of the root document {@code f} into {@code target} (used
	 * for {@code <include>}/{@code <require>}/{@code <classpath>} elements nested
	 * inside a {@code <file>} - their content is imported into the given file, not
	 * the filesystem root)
	 *
	 * @return the {@link WritableXmlFile} backing this import if {@code writable},
	 *         even when the document turned out to contribute no root
	 *         {@code <file>} elements (e.g. a freshly auto-created empty file) -
	 *         {@code null} otherwise
	 */
	WritableXmlFile importXml(InputStream f, String resourceId, boolean writable, FileObject target) {
		return importXml(f, resourceId, writable, null, target);
	}

	private WritableXmlFile importXml(InputStream f, String resourceId, boolean writable, WritableXmlFile owner,
			FileObject target) {
		if (f == null) {
			log.log(Level.WARNING, "Empty stream! (" + resourceId + ")");
			return owner;
		}
		Document doc;
		try {
			DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
			DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
			dBuilder.setErrorHandler(new ErrorHandler() {

				@Override
				public void warning(SAXParseException arg0) throws SAXException {
					log.log(Level.WARNING, StringUtils.format("Warning in filesystem {0}[{2}:{3}]: {1}", resourceId,
							arg0.getMessage(), arg0.getLineNumber(), arg0.getColumnNumber()));
				}

				@Override
				public void fatalError(SAXParseException arg0) throws SAXException {
					if (isStrict())
						throw new InitializationException("Malformed XML " + position(resourceId, arg0), arg0);
					log.log(Level.SEVERE, StringUtils.format("Fatal error in filesystem {0}[{2}:{3}]: {1}", resourceId,
							arg0.getMessage(), arg0.getLineNumber(), arg0.getColumnNumber()));
				}

				@Override
				public void error(SAXParseException arg0) throws SAXException {
					if (isStrict())
						throw new InitializationException("Invalid XML " + position(resourceId, arg0), arg0);
					log.log(Level.SEVERE, StringUtils.format("Error in filesystem {0}[{2}:{3}]: {1}", resourceId,
							arg0.getMessage(), arg0.getLineNumber(), arg0.getColumnNumber()));
				}
			});
			doc = dBuilder.parse(f);
			doc.getDocumentElement().normalize();

			if (writable && owner == null) {
				owner = new WritableXmlFile(new File(resourceId), doc, new FileXmlStorage());
			}

			NodeList nList = doc.getDocumentElement().getChildNodes();// ElementsByTagName("include");
			for (int i = 0; i < nList.getLength(); i++) {
				Node n = nList.item(i);

				switch (n.getNodeName()) {
				case FileObject.CLASSPATH_ELEMENT: {
					NamedNodeMap attribs = n.getAttributes();
					Node path = attribs.getNamedItem(FileObject.CLASSPATH_PATH);
					String pathString = path.getNodeValue();
					Node modeNode = attribs.getNamedItem(FileObject.ATTRIBUTE_MODE);
					if (modeNode != null && FileObject.MODE_READWRITE.equalsIgnoreCase(modeNode.getNodeValue())) {
						log.log(Level.WARNING, StringUtils.format(
								"mode=\"rw\" is not supported for <classpath> includes ({0} for {1}), ignoring.",
								pathString, resourceId));
					}
					InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(pathString);
					if (stream != null) {
						importXml(stream, pathString, false, null, target);
					} else {
						if (isStrict())
							throw new InitializationException(
									"XML resource " + pathString + " not found (" + resourceId + ")");
						log.log(Level.INFO,
								StringUtils.format("XML resource not found ({0} for {1})", pathString, resourceId));
					}
					break;
				}
				case FileObject.INCLUDE_ELEMENT: // $NON-NLS-1$
				case FileObject.REQUIRE_ELEMENT: // $NON-NLS-1$
				{
					NamedNodeMap attribs = n.getAttributes();
					Node path = attribs.getNamedItem(
							FileObject.REQUIRE_ELEMENT.equals(n.getNodeName()) ? FileObject.REQUIRE_FILE_PATH
									: FileObject.INCLUDE_FILE_PATH);
					String pathString = path.getNodeValue();
					pathString = EnvironmentUtils.pathReplace(pathString);

					Node modeNode = attribs.getNamedItem(FileObject.ATTRIBUTE_MODE);
					boolean childWritable = modeNode != null
							&& FileObject.MODE_READWRITE.equalsIgnoreCase(modeNode.getNodeValue());

					File incFile = new File(pathString);
					if (!incFile.exists() && childWritable)
						FileObject.createMissingWritableImport(incFile, pathString, resourceId);

					if (incFile.exists()) {
						log.log(Level.INFO,
								StringUtils.format("Importing XML file {0} for {1}", pathString, resourceId));
						// doc.getDocumentElement().removeChild(path);
						try (InputStream stream = new FileInputStream(incFile)) {
							// ClassLoader.getSystemResourceAsStream(pathString);
							if (stream != null) {
								WritableXmlFile overlay = importXml(stream, pathString, childWritable, null, target);
								// registered even if this import contributed zero root <file>
								// elements (e.g. just auto-created), so a first child can still be
								// created & persisted later under the non-writable enclosing file
								if (childWritable && overlay != null)
									target.addWritableOverlay(overlay);
							}
						}
					} else {
						if (FileObject.REQUIRE_ELEMENT.equals(n.getNodeName()) && !childWritable) {
							log.log(Level.SEVERE,
									StringUtils.format("Required file {0} not found ({1})!", pathString, resourceId));
							throw new FileNotFoundException(incFile.getAbsolutePath());
						} else {
							log.log(Level.WARNING, StringUtils.format("Included file {0} ({1}) not found, skipping.",
									pathString, resourceId));
						}
					}
					break;
				}
				case FileObject.FILE_ELEMENT:
				case FileObject.SYMLINK_ELEMENT: {
					FileObject fo = FileObject.createChild(n, null, resourceId, writable);
					if (writable && (target.getFile(fo.getName()) != null
							|| (fo.getTargetId() != null && FileObject.getFileByID(fo.getTargetId()) != null))) {
						throw new InitializationException(StringUtils.format(
								"<{0} mode=\"rw\"> root \"{1}\" collides with an existing node ({2})", n.getNodeName(),
								fo.getName(), resourceId));
					}
					try {
						target.importFile(fo);
					} catch (Exception e) {
						throw new InitializationException(
								"Importing file object " + fo.getFullPath() + ": " + e.getMessage(), e);
					}
					if (writable && owner != null) {
						owner.addRoot(fo);
					}
				}
					break;
				case "#text":
				case "#comment":
					break;
				default:
					if (isStrict())
						throw new InitializationException(
								"Unknown element " + n.getNodeName() + " (" + resourceId + ")");
					log.severe("Importing unknown element type " + n.getNodeName());
				}
			}
		} catch (SAXParseException ex) {
			if (isStrict())
				throw new InitializationException("Malformed XML " + position(resourceId, ex), ex);
			log.log(Level.SEVERE, "Error while processing filesystem", ex);
		} catch (ParserConfigurationException | SAXException | IOException | DOMException ex) {
			if (isStrict())
				throw new InitializationException("Cannot import " + resourceId + ": " + ex.getMessage(), ex);
			log.log(Level.SEVERE, "Error while processing filesystem", ex);
		}
		return owner;
	}

	private static FileSystem instance;

	/**
	 * Forgets the whole filesystem: the files, their IDs and the translations.
	 * The next {@link #getDefault()} starts empty, so that modules loaded again
	 * after {@link cz.bliksoft.javautils.modules.Modules#reset()} are not merged
	 * into what they imported before.
	 */
	public static synchronized void reset() {
		instance = null;
		FileObject.forgetIds();
		translations.clear();
	}

	public static FileObject getRoot() {
		return getDefault().root;
	}

	public static synchronized FileSystem getDefault() {
		if (instance == null) {
			instance = new FileSystem();
		}
		return instance;
	}

	public static FileObject getFile(String name) {
		return getRoot().getFile(name);
	}

	public static FileObject getFile(String fileNname, String... subpaths) {
		return getRoot().getFile(fileNname, subpaths);
	}

	public static FileObject getFileByAttrib(String path, String attribName, String attribValue) {
		FileObject searchPath = getFile(path);
		for (FileObject fo : searchPath.getChildren()) {
			if (fo.getAttribute(attribName, "").equals(attribValue)) { //$NON-NLS-1$
				return fo;
			}
		}
		return null;
	}

	public static String getTranslation(String id) {
		return translations.get(id);
	}

	/**
	 * The translation of {@code id} to the given language, read directly from the
	 * {@code translations/<id>} file (for multi-language use, e.g. per web request,
	 * independent of the language {@link #loadTranslations()} loaded): its
	 * attribute {@code locale.toString()} ({@code cs_CZ}), then
	 * {@code locale.getLanguage()} ({@code cs}), then {@code default}. Falls back
	 * to {@link #getTranslation(String)} when there is no such file (translations
	 * added in code); {@code null} locale = {@link #getTranslation(String)}.
	 *
	 * @return the translation, {@code null} when there is none
	 */
	public static String getTranslation(String id, Locale locale) {
		if (locale == null || id == null)
			return getTranslation(id);
		FileObject file = getFile(TRANSLATION_ROOT_NAME + "/" + id); //$NON-NLS-1$
		if (file == null || file.isDirectory())
			return getTranslation(id);
		for (String attr : new String[] { locale.toString(), locale.getLanguage(), DEFAULT_TRANSLATION_ATTR_NAME }) {
			if (!StringUtils.hasText(attr))
				continue;
			String val = file.getAttribute(attr, (String) null);
			if (StringUtils.hasText(val))
				return val;
		}
		return null;
	}

	public static void addTranslations(Map<String, String> translations) {
		FileSystem.translations.putAll(translations);
	}

	public static void addTranslation(String key, String value) {
		if (translations.containsKey(key)) {
			log.log(Level.SEVERE, StringUtils.format("Duplicate FileSystem translation key: {0}", key)); //$NON-NLS-1$
		} else {
			translations.put(key, value);
		}
	}

	public static void loadTranslations() {
		FileObject translationsFolder = FileSystem.getFile(TRANSLATION_ROOT_NAME);
		if (translationsFolder == null)
			return;
		if (translationsFolder.isDirectory())
			for (FileObject f : translationsFolder.getChildren()) {
				importTranslationFile(f);
			}
	}

	private static void importTranslationFile(FileObject trn) {
		if (trn.isDirectory()) {
			for (FileObject f : trn.getChildren()) {
				importTranslationFile(f);
			}
		} else {
			String path = trn.getPath().substring(TRANSLATION_ROOT_NAME.length() + 1);
			String val = trn.getAttribute(localeCode, (String) null);
			if (!StringUtils.hasText(val))
				val = trn.getAttribute(DEFAULT_TRANSLATION_ATTR_NAME, (String) null);
			if (StringUtils.hasText(val))
				translations.put(path, val);
		}
	}

}
