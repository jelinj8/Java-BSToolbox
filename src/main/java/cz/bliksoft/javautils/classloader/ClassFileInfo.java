package cz.bliksoft.javautils.classloader;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a class file says about itself: its name ({@code this_class}), version,
 * access flags and the classes it refers to.
 */
public final class ClassFileInfo {

	private static final int MAGIC = 0xCAFEBABE;

	private final String name;
	private final int major;
	private final int minor;
	private final int accessFlags;
	private final List<String> referencedClasses;

	private ClassFileInfo(String name, int major, int minor, int accessFlags, List<String> referenced) {
		this.name = name;
		this.major = major;
		this.minor = minor;
		this.accessFlags = accessFlags;
		this.referencedClasses = referenced;
	}

	/**
	 * @throws IllegalArgumentException when the bytes are not a class file
	 */
	public static ClassFileInfo parse(byte[] bytes) {
		try {
			DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
			if (bytes.length < 10 || in.readInt() != MAGIC)
				throw new IllegalArgumentException("Not a class file (no CAFEBABE)");
			int minor = in.readUnsignedShort();
			int major = in.readUnsignedShort();
			int count = in.readUnsignedShort();
			String[] utf8 = new String[count];
			int[] classNameIndex = new int[count];
			for (int i = 1; i < count; i++) {
				int tag = in.readUnsignedByte();
				switch (tag) {
				case 1: // Utf8
					utf8[i] = in.readUTF();
					break;
				case 7: // Class
					classNameIndex[i] = in.readUnsignedShort();
					break;
				case 8:
				case 16:
				case 19:
				case 20: // String, MethodType, Module, Package
					in.readUnsignedShort();
					break;
				case 15: // MethodHandle
					in.readUnsignedByte();
					in.readUnsignedShort();
					break;
				case 3:
				case 4:
				case 9:
				case 10:
				case 11:
				case 12:
				case 17:
				case 18:
					in.readInt();
					break;
				case 5:
				case 6: // Long, Double: two entries
					in.readLong();
					i++;
					break;
				default:
					throw new IllegalArgumentException("Not a class file (constant pool tag " + tag + ")");
				}
			}
			int access = in.readUnsignedShort();
			int thisClass = in.readUnsignedShort();
			if (thisClass <= 0 || thisClass >= count || classNameIndex[thisClass] == 0)
				throw new IllegalArgumentException("Not a class file (this_class)");
			List<String> referenced = new ArrayList<String>();
			for (int i = 1; i < count; i++)
				if (classNameIndex[i] != 0 && i != thisClass && utf8[classNameIndex[i]] != null)
					referenced.add(utf8[classNameIndex[i]].replace('/', '.'));
			return new ClassFileInfo(utf8[classNameIndex[thisClass]].replace('/', '.'), major, minor, access,
					Collections.unmodifiableList(referenced));
		} catch (IOException e) {
			throw new IllegalArgumentException("Not a class file (truncated)", e);
		}
	}

	/** @return the binary name, for example {@code app.Price$1} */
	public String name() {
		return name;
	}

	public int majorVersion() {
		return major;
	}

	public int minorVersion() {
		return minor;
	}

	public int accessFlags() {
		return accessFlags;
	}

	/**
	 * @return binary names of classes in the constant pool (arrays as descriptors)
	 */
	public List<String> referencedClasses() {
		return referencedClasses;
	}

	/** @return {@code module-info} or {@code package-info} */
	public boolean isInfo() {
		return name.equals("module-info") || name.endsWith(".package-info") || name.equals("package-info");
	}

	/**
	 * @return the class file major version this JVM reads at most (52 for Java 8)
	 */
	public static int runtimeMajorVersion() {
		String spec = System.getProperty("java.specification.version", "1.8");
		int feature = spec.startsWith("1.") ? Integer.parseInt(spec.substring(2)) : Integer.parseInt(spec);
		return 44 + feature;
	}

	/**
	 * @return the Java version of a class file major version, for example 21 for 65
	 */
	public static int javaVersion(int major) {
		return major - 44;
	}
}
