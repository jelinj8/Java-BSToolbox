package cz.bliksoft.javautils.xmlfilesystem;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.text.MessageFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import cz.bliksoft.javautils.EnvironmentUtils;
import cz.bliksoft.javautils.StringUtils;
import cz.bliksoft.javautils.exceptions.InitializationException;
import cz.bliksoft.javautils.streams.xml.adapters.StringMapAdapter;
import cz.bliksoft.javautils.xml.XmlUtils;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

@XmlRootElement(name = FileObject.FILE_ELEMENT)
@XmlAccessorType(XmlAccessType.NONE)
public class FileObject implements Comparable<Object> {
	private static final Logger log = Logger.getLogger(FileObject.class.getName());

	class FileAttribute {
		public String value;
		public String translationID;
	}

	/**
	 * XML element of a file
	 */
	public static final String FILE_ELEMENT = "file"; // $NON-NLS-1$

	/**
	 * file ordering position
	 */
	public static final String ATTRIBUTE_FILE_POSITION = "position"; // $NON-NLS-1$

	/**
	 * file name
	 */
	public static final String ATTRIBUTE_FILE_NAME = "name"; // $NON-NLS-1$

	/**
	 * file type
	 */
	public static final String ATTRIBUTE_FILE_TYPE = "type"; // $NON-NLS-1$

	/**
	 * file ID, must be unique
	 */
	public static final String ATTRIBUTE_FILE_ID = "id"; // $NON-NLS-1$

	/**
	 * target for a file import (imports into the file registered under this ID,
	 * regardless of its current path)
	 */
	public static final String ATTRIBUTE_FILE_TARGET = "target"; // $NON-NLS-1$

	/**
	 * attribute specifying file sorting when no order is defined or the "order"
	 * values are the same (true = sort by name, false = keep order). An explicit
	 * value also applies when merging into a folder another import created first -
	 * the last explicit value wins, so one module declaring it is enough.
	 */
	public static final String ATTRIBUTE_FILE_SORTED = "sorted"; // $NON-NLS-1$

	/**
	 * removes an existing file on import, ignoring its children
	 */
	public static final String ATTRIBUTE_FILE_REMOVE = "remove"; // $NON-NLS-1$

	/**
	 * replaces an existing file on import, ignoring its children
	 */
	public static final String ATTRIBUTE_FILE_REPLACE = "replace"; // $NON-NLS-1$

	/**
	 * a locked file cannot be touched by further imports (other than by unlocking)
	 */
	public static final String ATTRIBUTE_FILE_LOCKED = "locked"; // $NON-NLS-1$

	/**
	 * additional string for arbitrary use
	 */
	public static final String ATTRIBUTE_FILE_MARK = "mark"; // $NON-NLS-1$

	/**
	 * name of the attribute specifying the translation key for the file name
	 */
	public static final String ATTRIBUTE_FILE_TRANSLATION = "translation"; // $NON-NLS-1$

	/**
	 * name of the XML attribute element
	 */
	public static final String ATTRIBUTE_NODE = "attribute"; // $NON-NLS-1$

	/**
	 * XML name attribute of the attribute element
	 */
	public static final String ATTRIBUTE_NAME = ATTRIBUTE_FILE_NAME; // $NON-NLS-1$

	/**
	 * XML value attribute of the attribute element
	 */
	public static final String ATTRIBUTE_VALUE = "value"; // $NON-NLS-1$

	/**
	 * name of the attribute specifying the translation key for the attribute value
	 */
	public static final String ATTRIBUTE_TRANSLATION = ATTRIBUTE_FILE_TRANSLATION; // $NON-NLS-1$

	/**
	 * import from classpath
	 */
	public static final String CLASSPATH_ELEMENT = "classpath"; //$NON-NLS-1$
	public static final String CLASSPATH_PATH = "path"; //$NON-NLS-1$

	public static final String INCLUDE_ELEMENT = "include"; //$NON-NLS-1$
	public static final String INCLUDE_FILE_PATH = "path"; //$NON-NLS-1$

	public static final String REQUIRE_ELEMENT = "require"; //$NON-NLS-1$
	public static final String REQUIRE_FILE_PATH = "path"; //$NON-NLS-1$

	public static final String SYMLINK_ELEMENT = "symlink"; //$NON-NLS-1$
	public static final String SYMLINK_FILE_PATH = "path"; //$NON-NLS-1$
	public static final String SYMLINK_TARGET_ID = "target-id"; //$NON-NLS-1$

	/**
	 * mode attribute for require/include - "ro" (default) or "rw"
	 */
	public static final String ATTRIBUTE_MODE = "mode"; //$NON-NLS-1$
	public static final String MODE_READONLY = "ro"; //$NON-NLS-1$
	public static final String MODE_READWRITE = "rw"; //$NON-NLS-1$

	/**
	 * namespace used by the root element of a filesystem XML document, incl. the
	 * minimal stub written by {@link #createMissingWritableImport}
	 */
	private static final String XML_NAMESPACE = "http://bliksoft.cz/XmlFilesystem"; //$NON-NLS-1$

	/**
	 * Creates a missing {@code mode="rw"} import target with a minimal empty root
	 * element, so writable config (e.g. printer settings) can be created on demand
	 * instead of requiring every app to ship a pre-existing local-settings file.
	 * Best-effort: only logs a WARNING and returns {@code false} if creation fails
	 * (e.g. due to permissions) - callers fall back to their usual missing-file
	 * handling (log+skip) in that case rather than failing hard.
	 */
	static boolean createMissingWritableImport(File incFile, String pathString, String resourceId) {
		try {
			File parent = incFile.getParentFile();
			if (parent != null)
				Files.createDirectories(parent.toPath());
			try (FileWriter writer = new FileWriter(incFile)) {
				writer.write("<root xmlns=\"" + XML_NAMESPACE + "\"/>"); //$NON-NLS-1$ //$NON-NLS-2$
			}
			log.log(Level.INFO, StringUtils.format("Writable import {0} ({1}) did not exist, created an empty one.",
					pathString, resourceId));
			return true;
		} catch (IOException e) {
			log.log(Level.WARNING, StringUtils.format("Could not create missing writable import {0} ({1}): {2}",
					pathString, resourceId, e.getMessage()));
			return false;
		}
	}

	/**
	 * attribute specifying the large icon
	 */
	// public static final String ATTRIBUTE_LARGE_ICON = "large_icon"; //
	// $NON-NLS-1$

//	public static final String ATTRIBUTE_SORTED = "sorted"; // $NON-NLS-1$

//	public static final String ATTRIBUTE_TRANSLATION_ID = "translation_id"; // $NON-NLS-1$

	@XmlJavaTypeAdapter(StringMapAdapter.class)
	@XmlElement(name = ATTRIBUTE_NODE)
	protected Map<String, FileAttribute> attributes = new HashMap<>();

	/**
	 * attributes "overridden" from another source (a foreign
	 * {@code <require>}/{@code <include>} merge onto a writable node) - not
	 * persisted, take precedence over {@link #attributes} when reading
	 */
	@XmlTransient
	protected Map<String, FileAttribute> overrideAttributes;

	@XmlAttribute
	String name;

	@XmlAttribute
	String type;

	/** Set by {@link FileSystem#importXmlStrict}: import problems throw. */
	static final ThreadLocal<Boolean> STRICT_IMPORT = new ThreadLocal<>();

	@XmlAttribute
	String id;

	@XmlAttribute
	String target;

	@XmlAttribute
	int order;

	boolean folder;

	FileObject parent;

	@XmlTransient
	/**
	 * origin of the object
	 */
	String resourceId;

	/**
	 * is the object writable (can be modified and saved back to the source XML)?
	 */
	protected boolean writable = false;

	/**
	 * @return whether the object is writable
	 */
	public boolean isWritable() {
		return writable;
	}

	/**
	 * backing document(s) of {@code mode="rw"} {@code <include>}/{@code <require>}
	 * elements nested directly inside this (possibly non-writable) file - tracked
	 * even when such an import currently contributes zero root {@code <file>}
	 * elements (e.g. one just auto-created empty by
	 * {@link #createMissingWritableImport}), so {@link #createWritableChild} can
	 * still create and persist a first child under it later
	 */
	private List<WritableXmlFile> writableOverlays;

	void addWritableOverlay(WritableXmlFile wxf) {
		if (writableOverlays == null)
			writableOverlays = new ArrayList<>();
		writableOverlays.add(wxf);
	}

	/**
	 * @return the nested {@code mode="rw"} import's backing document directly
	 *         inside this file (see {@link #addWritableOverlay}), or {@code null}
	 *         if this file has none
	 */
	public WritableXmlFile getWritableOverlay() {
		return writableOverlays != null && !writableOverlays.isEmpty() ? writableOverlays.get(0) : null;
	}

	/**
	 * Creates a new writable child under this file and persists it immediately,
	 * backed either by this file's own document (if it is itself writable) or by
	 * its nested {@code mode="rw"} overlay document ({@link #getWritableOverlay}).
	 * Lets writable config be created under a non-writable wrapper {@code <file>}
	 * the very first time, even when the backing file started out empty (e.g. just
	 * auto-created by {@link #createMissingWritableImport}).
	 *
	 * @throws IllegalStateException if this file is neither writable itself nor has
	 *                               a writable overlay
	 */
	public WritableFileObject createWritableChild(String name) {
		if (this instanceof WritableFileObject)
			return ((WritableFileObject) this).getCreateFile(name);

		WritableXmlFile overlay = getWritableOverlay();
		if (overlay == null)
			throw new IllegalStateException("File " + getFullPath() + " is not writable and has no writable overlay");

		WritableFileObject child = new WritableFileObject(name, false, this);
		child.setDocument(overlay);
		addChild(child);
		markChildrenUnsorted();
		overlay.addRoot(child);
		overlay.markDirty();
		return child;
	}

	@XmlAttribute
	boolean sorted = false;

	/**
	 * the {@code sorted} attribute was given explicitly (so it applies on merge)
	 */
	boolean sortedDeclared = false;

	/**
	 * {@code sorted} merged in from a different resource onto a writable node: in
	 * effect at runtime, never saved back (like {@code overrideAttributes})
	 */
	Boolean sortedOverride = null;

	/**
	 * children were added or reordered since the last sort - sorting is deferred to
	 * the first ordered read ({@link #ensureChildrenSorted()}), so imports and
	 * merges don't re-sort the same list over and over
	 */
	private boolean childrenUnsorted = false;

	@XmlAttribute
	private Boolean locked = null;

	public Boolean getLocked() {
		return locked;
	}

	boolean remove = false;

	boolean replace = false;

	@XmlAttribute
	String translation = null;

	@XmlElement(name = FILE_ELEMENT)
	protected List<FileObject> children = new ArrayList<>();

	/**
	 * call before first work with existing children
	 */
	protected void initChildren() {
	}

	/**
	 * called before first use of attributes
	 */
	protected void initAttributes() {
	}

	public FileObject() {
		this.folder = true;
		this.name = null;
		this.type = null;
		this.resourceId = "root"; //$NON-NLS-1$
	}

	public FileObject(Node xmlDefinition, FileObject parent, String resourceId) {
		this(xmlDefinition, parent, resourceId, false);
	}

	/**
	 * @param xmlDefinition the file definition ({@code <file>} or
	 *                      {@code <symlink>})
	 * @param parent        the parent object
	 * @param resourceId    origin of the object
	 * @param writable      whether this object (and its children) should be created
	 *                      as writable ({@link WritableFileObject})
	 */
	public FileObject(Node xmlDefinition, FileObject parent, String resourceId, boolean writable) {
		assert ((xmlDefinition.getNodeName().equalsIgnoreCase(FILE_ELEMENT))
				|| (xmlDefinition.getNodeName().equalsIgnoreCase(SYMLINK_ELEMENT)));

		this.parent = parent;
		this.resourceId = resourceId;
		this.writable = writable;

		this.folder = false;
		NamedNodeMap attribs = xmlDefinition.getAttributes();
		Node nameNode = attribs.getNamedItem(ATTRIBUTE_NAME);
		if (nameNode != null) {
			this.name = nameNode.getNodeValue();
		} else if (xmlDefinition.getNodeName().equalsIgnoreCase(FILE_ELEMENT)) {
			throw new InitializationException(
					StringUtils.format("<file> requires a 'name' attribute:\n{0}", XmlUtils.outerXml(xmlDefinition)));
		}
		// <symlink> without 'name': FileSymlink's constructor derives it from the
		// resolved target

		Node typeNode = attribs.getNamedItem(ATTRIBUTE_FILE_TYPE);
		if (typeNode != null) {
			String typeString = typeNode.getNodeValue();
			if (StringUtils.hasLength(typeString))
				this.type = typeString;
		}

		Node idNode = attribs.getNamedItem(ATTRIBUTE_FILE_ID);
		if (idNode != null) {
			String typeString = idNode.getNodeValue();
			if (StringUtils.hasLength(typeString))
				this.id = typeString;
		}

		Node targetNode = attribs.getNamedItem(ATTRIBUTE_FILE_TARGET);
		if (targetNode != null) {
			String typeString = targetNode.getNodeValue();
			if (StringUtils.hasLength(typeString))
				this.target = typeString;
		}

		Node orderNode = attribs.getNamedItem(ATTRIBUTE_FILE_POSITION);
		if (orderNode != null) {
			this.order = Integer.parseInt(orderNode.getNodeValue());
		}

		Node sortedNode = attribs.getNamedItem(ATTRIBUTE_FILE_SORTED);
		if (sortedNode != null) {
			this.sorted = Boolean.parseBoolean(sortedNode.getNodeValue());
			this.sortedDeclared = true;
		}

		Node removeNode = attribs.getNamedItem(ATTRIBUTE_FILE_REMOVE);
		if (removeNode != null) {
			this.remove = Boolean.parseBoolean(removeNode.getNodeValue());
		}

		Node replaceNode = attribs.getNamedItem(ATTRIBUTE_FILE_REPLACE);
		if (replaceNode != null) {
			this.replace = Boolean.parseBoolean(replaceNode.getNodeValue());
		}

		Node lockedNode = attribs.getNamedItem(ATTRIBUTE_FILE_LOCKED);
		if (lockedNode != null) {
			this.locked = Boolean.parseBoolean(lockedNode.getNodeValue());
		}

		// only if not removing from original file; a symlink takes only its own
		// attributes (over the target's), its children are the target's
		boolean symlink = xmlDefinition.getNodeName().equalsIgnoreCase(SYMLINK_ELEMENT);
		if (!remove) {

			Node translationNode = attribs.getNamedItem(ATTRIBUTE_FILE_TRANSLATION);
			if (translationNode != null) {
				this.translation = translationNode.getNodeValue();
			}

			NodeList nList = xmlDefinition.getChildNodes();
			for (int i = 0; i < nList.getLength(); i++) {
				Node fNode = nList.item(i);
				if (fNode.getNodeType() != Node.ELEMENT_NODE) {
					continue;
				} else if (fNode.getNodeName().equalsIgnoreCase(ATTRIBUTE_NODE)) {
					NamedNodeMap attrlist = fNode.getAttributes();
					Node attrNameAttr = attrlist.getNamedItem(ATTRIBUTE_NAME);
					if (attrNameAttr == null) {
						log.log(Level.WARNING, StringUtils.format("FileAttribute without name!\n{0}", //$NON-NLS-1$
								XmlUtils.outerXml(xmlDefinition)));
						continue;
					}
					Node attrTranslationIdAttr = attrlist.getNamedItem(ATTRIBUTE_TRANSLATION);

					Node attrValAttr = attrlist.getNamedItem(ATTRIBUTE_VALUE);
					if (attrValAttr != null) {
						this.putAttribute(
								// this.attributes.put(
								attrNameAttr.getNodeValue(), attrValAttr.getNodeValue(),
								(attrTranslationIdAttr != null ? attrTranslationIdAttr.getNodeValue() : null));
					} else {
						putAttribute(attrNameAttr.getNodeValue(), fNode.getTextContent(),
								(attrTranslationIdAttr != null ? attrTranslationIdAttr.getNodeValue() : null));
					}
				} else if (symlink) {
					continue;
				} else if ((fNode.getNodeName().equalsIgnoreCase(FILE_ELEMENT))
						|| (fNode.getNodeName().equalsIgnoreCase(SYMLINK_ELEMENT))) {
					this.folder = true;
					FileObject fo = createChild(fNode, this, this.resourceId, this.writable);
					addChild(fo);
				} else if (fNode.getNodeName().equalsIgnoreCase(INCLUDE_ELEMENT)
						|| fNode.getNodeName().equalsIgnoreCase(REQUIRE_ELEMENT)) {
					this.folder = true;
					importNestedXml(fNode);
				} else if (fNode.getNodeName().equalsIgnoreCase(CLASSPATH_ELEMENT)) {
					this.folder = true;
					importNestedClasspathXml(fNode);
				}
			}
			markChildrenUnsorted();
		}
	}

	private void addChild(FileObject ch) {
		children.add(ch);
	}

	/**
	 * the children need sorting before their next ordered read
	 */
	protected void markChildrenUnsorted() {
		childrenUnsorted = true;
	}

	/**
	 * sorts the children if they changed since the last sort - called by every read
	 * that exposes their order (not by exact-name lookups, which the imports
	 * themselves use)
	 */
	protected void ensureChildrenSorted() {
		initChildren();
		if (!childrenUnsorted)
			return;
		synchronized (this) {
			if (childrenUnsorted) {
				if (children != null)
					Collections.sort(children);
				childrenUnsorted = false;
			}
		}
	}

	/**
	 * @return whether the children are sorted by name (within the same order),
	 *         including a value merged in from another resource
	 */
	public boolean isSortingChildren() {
		return sortedOverride != null ? sortedOverride : sorted;
	}

	/**
	 * processes an {@code <include>}/{@code <require>} element nested inside this
	 * {@code <file>} - the content of the target document is imported as children
	 * of this file (not the filesystem root)
	 */
	private void importNestedXml(Node n) {
		if (this.writable) {
			throw new InitializationException("<" + n.getNodeName() + "> nested inside a writable <file> ("
					+ getFullPath() + ") is not supported.");
		}

		NamedNodeMap attribs = n.getAttributes();
		boolean isRequire = n.getNodeName().equalsIgnoreCase(REQUIRE_ELEMENT);
		Node path = attribs.getNamedItem(isRequire ? REQUIRE_FILE_PATH : INCLUDE_FILE_PATH);
		String pathString = EnvironmentUtils.pathReplace(path.getNodeValue());

		Node modeNode = attribs.getNamedItem(ATTRIBUTE_MODE);
		boolean childWritable = modeNode != null && MODE_READWRITE.equalsIgnoreCase(modeNode.getNodeValue());

		File incFile = new File(pathString);
		if (!incFile.exists() && childWritable)
			createMissingWritableImport(incFile, pathString, resourceId);

		if (incFile.exists()) {
			log.log(Level.INFO, StringUtils.format("Importing XML file {0} for {1}", pathString, resourceId));
			try (InputStream stream = new FileInputStream(incFile)) {
				WritableXmlFile overlay = FileSystem.getDefault().importXml(stream, pathString, childWritable, this);
				// registered even if this import contributed zero root <file> elements
				// (e.g. just auto-created), so a first child can still be created &
				// persisted later under this non-writable enclosing file
				if (childWritable && overlay != null)
					addWritableOverlay(overlay);
			} catch (IOException e) {
				throw new InitializationException("Importing " + pathString + " for " + getFullPath(), e);
			}
		} else if (isRequire && !childWritable) {
			log.log(Level.SEVERE, StringUtils.format("Required file {0} not found ({1})!", pathString, resourceId));
			throw new InitializationException("Required file not found",
					new FileNotFoundException(incFile.getAbsolutePath()));
		} else {
			log.log(Level.WARNING,
					StringUtils.format("Included file {0} ({1}) not found, skipping.", pathString, resourceId));
		}
	}

	/**
	 * processes a {@code <classpath>} element nested inside this {@code <file>} -
	 * the content of the target classpath resource is imported as children of this
	 * file
	 */
	private void importNestedClasspathXml(Node n) {
		if (this.writable) {
			throw new InitializationException("<" + n.getNodeName() + "> nested inside a writable <file> ("
					+ getFullPath() + ") is not supported.");
		}

		NamedNodeMap attribs = n.getAttributes();
		String pathString = attribs.getNamedItem(CLASSPATH_PATH).getNodeValue();
		Node modeNode = attribs.getNamedItem(ATTRIBUTE_MODE);
		if (modeNode != null && MODE_READWRITE.equalsIgnoreCase(modeNode.getNodeValue())) {
			log.log(Level.WARNING,
					StringUtils.format("mode=\"rw\" is not supported for <classpath> includes ({0} for {1}), ignoring.",
							pathString, resourceId));
		}
		InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(pathString);
		if (stream != null) {
			FileSystem.getDefault().importXml(stream, pathString, false, this);
		} else {
			log.log(Level.INFO, StringUtils.format("XML resource not found ({0} for {1})", pathString, resourceId));
		}
	}

	/**
	 * creates a child of the appropriate type based on the element and the
	 * requested writability (symlinks always remain read-only)
	 */
	protected static FileObject createChild(Node fNode, FileObject parent, String resourceId, boolean writable) {
		if (fNode.getNodeName().equalsIgnoreCase(SYMLINK_ELEMENT))
			return new FileSymlink(fNode, parent, resourceId);
		return writable ? new WritableFileObject(fNode, parent, resourceId, true)
				: new FileObject(fNode, parent, resourceId, false);
	}

	private void putAttribute(String key, String value, String translationId) {
		FileAttribute a = new FileAttribute();
		a.value = value;
		a.translationID = translationId;
		this.attributes.put(key, a);
	}

	/**
	 * @return whether the object is a directory
	 */
	public boolean isDirectory() {
		initChildren();
		return this.folder;
	}

	/**
	 * @return all children, including hidden ones (.*)
	 */
	public List<FileObject> getAllChildren() {
		ensureChildrenSorted();
		return new ArrayList<>(this.children);
	}

	/**
	 * @return children, without hidden ones (.*)
	 */
	public List<FileObject> getChildren() {
		ensureChildrenSorted();
		ArrayList<FileObject> result = new ArrayList<>();
		if (children == null)
			return result;
		for (FileObject f : this.children) {
			if (!f.getName().startsWith(".")) { //$NON-NLS-1$
				result.add(f);
			}
		}
		return result;
	}

	/**
	 * @return children (files only), without hidden ones (.*)
	 */
	public List<FileObject> getChildFiles() {
		ensureChildrenSorted();
		ArrayList<FileObject> result = new ArrayList<>();
		if (children == null)
			return result;
		for (FileObject f : this.children) {
			if (!f.getName().startsWith(".") && !f.isDirectory()) { //$NON-NLS-1$
				result.add(f);
			}
		}
		return result;
	}

	/**
	 * @return list of subdirectories, without hidden ones
	 */
	public List<FileObject> getDirectories() {
		ensureChildrenSorted();
		ArrayList<FileObject> result = new ArrayList<>();
		if (children == null)
			return result;
		for (FileObject f : this.children) {
			if ((f.isDirectory()) && (!f.getName().startsWith("."))) { //$NON-NLS-1$
				result.add(f);
			}
		}
		return result;
	}

	/**
	 * @return leaves only, without hidden ones
	 */
	public List<FileObject> getWithoutDirectories() {
		ensureChildrenSorted();
		ArrayList<FileObject> result = new ArrayList<>();
		if (children == null)
			return result;
		for (FileObject f : this.children) {
			if ((!f.isDirectory()) && (!f.getName().startsWith("."))) { //$NON-NLS-1$
				result.add(f);
			}
		}
		return result;
	}

	/**
	 * @return the parent object
	 */
	public FileObject getParent() {
		return this.parent;
	}

	/**
	 * looks up an attribute by name
	 *
	 * @param name
	 * @param def
	 * @return
	 */
	public String getAttribute(String name, String def) {
		initAttributes();
		if (this.overrideAttributes != null && this.overrideAttributes.containsKey(name))
			return this.overrideAttributes.get(name).value;
		if (this.attributes == null)
			return def;
		if (this.attributes.containsKey(name))
			return this.attributes.get(name).value;
		else
			return def;
	}

	/**
	 * looks up an attribute by name, returns the translation if it exists,
	 * otherwise the raw value, otherwise the default
	 *
	 * @param name
	 * @param def
	 * @return
	 */
	public String getLocalizedAttribute(String name, String def) {
		return getLocalizedAttribute(name, def, null);
	}

	/**
	 * {@link #getLocalizedAttribute(String, String)} translated to the given
	 * language ({@link FileSystem#getTranslation(String, Locale)}); {@code null}
	 * locale = the language the translations were loaded in.
	 */
	public String getLocalizedAttribute(String name, String def, Locale locale) {
		initAttributes();
		if (this.overrideAttributes != null && this.overrideAttributes.containsKey(name)) {
			FileAttribute a = this.overrideAttributes.get(name);
			if (a.translationID == null)
				return a.value;
			else {
				String res = FileSystem.getTranslation(a.translationID, locale);
				return res == null ? a.value : res;
			}
		}
		if (this.attributes == null)
			return def;
		if (this.attributes.containsKey(name)) {
			FileAttribute a = this.attributes.get(name);
			if (a.translationID == null)
				return a.value;
			else {
				String res = FileSystem.getTranslation(a.translationID, locale);
				if (res == null)
					return a.value;
				else
					return res;
			}
		} else {
			return def;
		}
	}

	@Override
	public int compareTo(Object o) {
		if (o instanceof FileObject) {
			FileObject fo = (FileObject) o;
			if (this.order < fo.order)
				return -1;
			if (this.order > fo.order)
				return 1;
			if (this.parent != null && this.parent.isSortingChildren())
				return this.name.compareTo(fo.name);
			else
				return 0;
		} else if (o instanceof String) {
			return this.name.compareTo((String) o);
		} else {
			throw new IllegalArgumentException("FileObject can be compared just with another FileObject or String!"); //$NON-NLS-1$
		}
	}

	/**
	 * @return finds the top-most parent object
	 */
	public FileObject getRoot() {
		if (this.parent == null)
			return this;
		else
			return this.parent.getRoot();
	}

	/**
	 * looks up an object by a path composed of names in the hierarchy
	 *
	 * @param fileName
	 * @return
	 */
	public FileObject getFile(String fileName) {
//		if (skip == this)
//			return null;
		File f = new File(fileName);
		File parentFile = f.getParentFile();
		if (parentFile == null) {
			// a wildcard returns the first match, so it needs the order; an exact name
			// doesn't (and the imports look up by exact name - no sorting mid-merge)
			if (f.getName().contains("*")) //$NON-NLS-1$
				ensureChildrenSorted();
			else
				initChildren();
			if (this.children != null)
				for (FileObject ch : this.children) {
					if (f.getName().startsWith("*") && ch.name.endsWith(f.getName().substring(1))) //$NON-NLS-1$
						return ch;

					if (f.getName().endsWith("*") //$NON-NLS-1$
							&& ch.name.startsWith(f.getName().substring(0, f.getName().length() - 1)))
						return ch;

					if (ch.name.equals(f.getName()))
						return ch;
				}
		} else {
			Deque<String> lifo = new LinkedList<>();
			while (f != null) {
				if (StringUtils.hasText(f.getName())) { // $NON-NLS-1$
					lifo.push(f.getName());
				}
				f = f.getParentFile();
			}
			FileObject result = fileName.startsWith("/") ? this.getRoot() : this; //$NON-NLS-1$
			while ((result != null) && (!lifo.isEmpty())) {
				result = result.getFile(lifo.pop());
			}
			return result;
		}
		return null;
	}

	/**
	 * looks up an object by a path composed of names in the hierarchy
	 *
	 * @param fileName
	 * @return
	 */
	public FileObject getFile(String fileName, String... subpaths) {
		StringBuilder path = new StringBuilder("/".equals(fileName) ? "" : fileName);

		if (subpaths == null || subpaths.length < 1)
			return getFile(fileName);

		for (String sp : subpaths) {
			path.append("/");
			path.append(sp);
		}
		return getFile(path.toString());
	}

	private static HashMap<String, FileObject> namedFiles = new HashMap<>();

	static void forgetIds() {
		namedFiles.clear();
	}

	public static FileObject getFileByID(String id) {
		return namedFiles.get(id);
	}

	protected void importFile(FileObject fo) {
		FileObject existing = null;
		if (fo.target != null) {
			existing = getFileByID(fo.target);
			if (existing == null)
				throw new InitializationException(
						"Target FileObject with ID=" + fo.target + " not yet seen, unable to import.");

			if (fo.parent != null)
				fo.parent.children.remove(fo);
			fo.parent = existing.parent;

		} else {
			existing = this.getFile(fo.name);
		}
		if (existing != null) {
			if ((fo.remove || fo.replace) && existing instanceof WritableFileObject
					&& !existing.getResourceId().equals(fo.getResourceId())) {
				throw new InitializationException("Cannot remove/replace writable node " + existing.getFullPath()
						+ " from a different source (" + fo.getFullPath() + ")");
			}

			if (Boolean.TRUE.equals(existing.locked)) {
				if (fo.locked == null) {
					// overwriting without unlocking or override
					throw new InitializationException(
							MessageFormat.format("Overwriting a locked file {0} with {1} without unlocking",
									existing.getFullPath(), fo.getFullPath()));
				} else {
					existing.locked = fo.locked;
				}
			}

			if (fo.remove) {
				children.remove(existing);
				if (fo.id != null)
					namedFiles.remove(fo.id);
				existing.parent = null;
			} else if (fo.replace) {
				children.remove(existing);
				existing.parent = null;
				registerSubtree(fo);
				addChild(fo);
				fo.parent = this;
				markChildrenUnsorted();
			} else { // merge
				if (fo.type != null && existing.type != null && !fo.type.equals(existing.type)) {
					String message = MessageFormat.format(
							"{0} from {1} has the type {2} instead of {3}; the type is kept, use replace=\"true\" to change it",
							existing.getFullPath(), fo.getResourceId(), fo.type, existing.type);
					if (Boolean.TRUE.equals(STRICT_IMPORT.get()))
						throw new InitializationException(message);
					log.warning(message);
				}
				if (existing.getFullPath().equals(fo.getFullPath())) {
					log.warning("File object " + fo.getFullPath() + " duplicated in the same resource.");
				}
				if (fo.order != 0) {
					existing.order = fo.order;
				}
				if (fo.sortedDeclared) {
					if (existing instanceof WritableFileObject
							&& !existing.getResourceId().equals(fo.getResourceId())) {
						// foreign value onto a writable node: in effect, never saved back
						existing.sortedOverride = fo.sorted;
					} else {
						existing.sorted = fo.sorted;
						existing.sortedDeclared = true;
					}
					existing.markChildrenUnsorted();
				}
				if (fo.attributes != null && !fo.attributes.isEmpty()) {
					if (existing instanceof WritableFileObject
							&& !existing.getResourceId().equals(fo.getResourceId())) {
						// foreign override onto a writable node: visible at runtime, never persisted
						if (existing.overrideAttributes == null)
							existing.overrideAttributes = new HashMap<>();
						existing.overrideAttributes.putAll(fo.attributes);
					} else {
						if (existing.attributes == null)
							existing.attributes = new HashMap<>();
						existing.attributes.putAll(fo.attributes);
					}
				}
				if (fo.children != null)
					for (FileObject internal : fo.children) {
						existing.importFile(internal);
					}
				markChildrenUnsorted();
			}
		} else {
			if (!fo.remove) {
				registerSubtree(fo);
				addChild(fo);
				fo.parent = this;
				markChildrenUnsorted();
			}
		}
	}

	@Override
	public String toString() {
		return MessageFormat.format("{0} ({1}){2}{3}", this.name, this.resourceId,
				Boolean.TRUE.equals(locked) ? " [LCK]" : "", this.id != null ? " {" + this.id + "}" : "");
	}

	@XmlAttribute
	/**
	 * @return the name of the object
	 */
	public String getName() {
		return this.name;
	}

	private String path = null;

	public String getPath() {
		if (path == null) {
			StringBuilder sb = new StringBuilder();
			sb.append(getName());
			FileObject fo = this;
			while (fo != null) {
				if (fo.getParent() == null) {
					fo = null;
				} else {
					fo = fo.getParent();
					if (fo.getName() != null)
						sb.insert(0, fo.getName() + '/');
				}
			}
			path = sb.toString();
		}
		return path;
	}

	public String getFullPath() {
		return '[' + getResourceId() + ']' + getPath();
	}

	/**
	 * @return the name of the object localized according to the registered
	 *         translation key
	 */
	public String getLocalizedName() {
		return getLocalizedName(null);
	}

	/**
	 * {@link #getLocalizedName()} translated to the given language
	 * ({@link FileSystem#getTranslation(String, Locale)}); {@code null} locale =
	 * the language the translations were loaded in.
	 */
	public String getLocalizedName(Locale locale) {
		if (!StringUtils.hasText(translation))
			return this.name;
		else {
			String res = FileSystem.getTranslation(translation, locale);
			if (StringUtils.hasText(res))
				return res;
			else
				return "<$" + translation + "$>"; //$NON-NLS-1$ //$NON-NLS-2$
		}
	}

	public Map<String, FileAttribute> getAttributes() {
		initAttributes();
		return this.attributes;
	}

	/**
	 * @return origin of the object
	 */
	public String getResourceId() {
		return this.resourceId;
	}

	/**
	 * @return the object's type
	 */
	public String getType() {
		return type;
	}

	public FileObject searchByName(String search) {
		ensureChildrenSorted();
		if (search.equals(name))
			return this;
		if ((children != null) && (!children.isEmpty())) {
			FileObject result = null;
			for (FileObject fo : children) {
				result = fo.searchByName(search);
				if (result != null)
					return result;
			}
		}
		return null;
	}

	public static String convertGlobToRegEx(String line) {
		log.fine("got line [" + line + "]");
		line = line.trim();
		int strLen = line.length();
		StringBuilder sb = new StringBuilder(strLen);
		// Remove beginning and ending * globs because they're useless
		if (line.startsWith("*")) {
			line = line.substring(1);
			strLen--;
		}
		if (line.endsWith("*")) {
			line = line.substring(0, strLen - 1);
			strLen--;
		}
		boolean escaping = false;
		int inCurlies = 0;
		for (char currentChar : line.toCharArray()) {
			switch (currentChar) {
			case '*':
				if (escaping)
					sb.append("\\*");
				else
					sb.append(".*");
				escaping = false;
				break;
			case '?':
				if (escaping)
					sb.append("\\?");
				else
					sb.append('.');
				escaping = false;
				break;
			case '.':
			case '(':
			case ')':
			case '+':
			case '|':
			case '^':
			case '$':
			case '@':
			case '%':
				sb.append('\\');
				sb.append(currentChar);
				escaping = false;
				break;
			case '\\':
				if (escaping) {
					sb.append("\\\\");
					escaping = false;
				} else
					escaping = true;
				break;
			case '{':
				if (escaping) {
					sb.append("\\{");
				} else {
					sb.append('(');
					inCurlies++;
				}
				escaping = false;
				break;
			case '}':
				if (inCurlies > 0 && !escaping) {
					sb.append(')');
					inCurlies--;
				} else if (escaping)
					sb.append("\\}");
				else
					sb.append("}");
				escaping = false;
				break;
			case ',':
				if (inCurlies > 0 && !escaping) {
					sb.append('|');
				} else if (escaping)
					sb.append("\\,");
				else
					sb.append(",");
				break;
			default:
				escaping = false;
				sb.append(currentChar);
			}
		}
		return sb.toString();
	}

	public boolean getBool(String key, boolean def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		v = v.trim();
		if (v.isEmpty())
			return def;
		return Boolean.parseBoolean(v);
	}

	public Boolean getBool(String key) {
		return getBool(key, null);
	}

	public Boolean getBool(String key, Boolean def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		v = v.trim();
		if (v.isEmpty())
			return def;
		return Boolean.parseBoolean(v);
	}

	public int getInt(String key, int def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		try {
			return Integer.parseInt(v.trim());
		} catch (Exception e) {
			return def;
		}
	}

	public Integer getInteger(String key) {
		return getInteger(key, null);
	}

	public Long getLong(String key, Long def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		try {
			return Long.parseLong(v.trim());
		} catch (Exception e) {
			return def;
		}
	}

	public Long getLong(String key) {
		return getLong(key, null);
	}

	public Integer getInteger(String key, Integer def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		try {
			return Integer.parseInt(v.trim());
		} catch (Exception e) {
			return def;
		}
	}

	public double getDouble(String key, double def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		try {
			return Double.parseDouble(v.trim());
		} catch (Exception e) {
			return def;
		}
	}

	public Double getDouble(String key) {
		return getDouble(key, null);
	}

	public Double getDouble(String key, Double def) {
		String v = getAttribute(key, null);
		if (v == null)
			return def;
		try {
			return Double.parseDouble(v.trim());
		} catch (Exception e) {
			return def;
		}
	}

	public String getAttribute(String key) {
		return getAttribute(key, null);
	}

	public String getTranslationKey() {
		return translation;
	}

	public String getId() {
		return id;
	}

	public String getTargetId() {
		return target;
	}

	public int getOrder() {
		return order;
	}

	public boolean isSorted() {
		return sorted;
	}

	public String getAttributeTranslationId(String key) {
		initAttributes();
		if (overrideAttributes != null && overrideAttributes.containsKey(key))
			return overrideAttributes.get(key).translationID;
		FileAttribute a = attributes != null ? attributes.get(key) : null;
		return a != null ? a.translationID : null;
	}

	public String dump() {
		StringBuilder sb = new StringBuilder();
		dump(sb, "");
		return sb.toString();
	}

	public void dump(StringBuilder sb, String prefix) {
		sb.append(MessageFormat.format("{0}{1}{2}{3}{4}{5}{6}{7}\n", prefix, this,
				type != null ? " [" + type + "]" : "", this.order != 0 ? (" order: " + this.order) : "",
				this.locked != null ? (this.locked ? " [LOCKED]" : " [unlocked]") : "",
				this.isWritable() ? " [R/W]" : "", this.sorted ? " [sorted]" : "",
				this.translation != null ? ("Translation: " + this.translation) : ""));
		String currentPrefix = prefix + "\t";
		initAttributes();
		if (attributes != null) {
			attributes.entrySet().stream().sorted(Entry.comparingByKey()).forEach(a -> sb
					.append(MessageFormat.format("{0}[{1}]={2}\n", currentPrefix, a.getKey(), a.getValue().value)));
		}
		ensureChildrenSorted();
		if (children != null)
			for (FileObject f : children) {
				f.dump(sb, currentPrefix);
			}
	}

	/**
	 * registers the ids of an imported subtree and imports its {@code target}
	 * redirects - for a new node and for one replacing an existing node
	 */
	private void registerSubtree(FileObject fo) {
		fo.subtreeUnsorted().forEach(fo2 -> {
			if (fo2.id != null) {
				if (namedFiles.containsKey(fo2.id) && namedFiles.get(fo2.id) != fo2 && !fo.replace)
					throw new InitializationException(
							"File with ID=" + fo2.id + " already registered and not force-replacing it by " + fo2);

				namedFiles.put(fo2.id, fo2);
			}

			if (fo2.target != null) {
				fo.importFile(fo2);
			}
		});
	}

	/**
	 * this object and its whole subtree (depth first) in the current, possibly not
	 * yet sorted, order - for the import itself (registering ids, linking
	 * documents), which must not trigger the deferred sorting
	 */
	List<FileObject> subtreeUnsorted() {
		List<FileObject> result = new ArrayList<>();
		Deque<FileObject> stack = new ArrayDeque<>();
		stack.push(this);
		while (!stack.isEmpty()) {
			FileObject n = stack.pop();
			result.add(n);
			n.initChildren();
			if (n.children != null)
				for (int i = n.children.size() - 1; i >= 0; i--)
					stack.push(n.children.get(i));
		}
		return result;
	}

	/**
	 * Streams whole FileObject subtree (depth first)
	 *
	 * @return
	 */
	public Stream<FileObject> streamDFAllChildren(boolean includeSelf) {
		Deque<FileObject> stack = new ArrayDeque<>();
		if (includeSelf)
			stack.push(this);
		else {
			List<? extends FileObject> ch = getAllChildren();
			for (int i = ch.size() - 1; i >= 0; i--)
				stack.push(ch.get(i));
		}

		Iterator<FileObject> it = new Iterator<FileObject>() {
			@Override
			public boolean hasNext() {
				return !stack.isEmpty();
			}

			@Override
			public FileObject next() {
				FileObject n = stack.pop();

				List<? extends FileObject> ch = n.getAllChildren();
				for (int i = ch.size() - 1; i >= 0; i--)
					stack.push(ch.get(i));

				return n;
			}
		};

		return StreamSupport.stream(Spliterators.spliteratorUnknownSize(it, Spliterator.ORDERED | Spliterator.NONNULL),
				false);
	}

	/**
	 * Streams whole FileObject subtree (breadth first)
	 */
	public Stream<FileObject> streamBFAllChildren(boolean includeSelf) {
		Deque<FileObject> queue = new ArrayDeque<>();
		if (includeSelf)
			queue.add(this);
		else {
			List<? extends FileObject> ch = getAllChildren();
			queue.addAll(ch);
		}

		Iterator<FileObject> it = new Iterator<FileObject>() {
			@Override
			public boolean hasNext() {
				return !queue.isEmpty();
			}

			@Override
			public FileObject next() {
				FileObject n = queue.remove();

				List<? extends FileObject> ch = n.getAllChildren();
				queue.addAll(ch);

				return n;
			}
		};

		return StreamSupport.stream(Spliterators.spliteratorUnknownSize(it, Spliterator.ORDERED | Spliterator.NONNULL),
				false);
	}
}
