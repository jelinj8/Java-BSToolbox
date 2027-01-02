package cz.bliksoft.javautils.barcodes;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeMap;

/**
 * Generates the bundled TrueType font {@code code128_fixed.ttf} from the symbol
 * table of {@link Code128}. Run {@link #main(String[])} after a change; the
 * test checks that the resource is what this class generates.
 * <p>
 * Each glyph is a symbol, its bars are rectangles. The start and the stop
 * symbols include the quiet zones of ten modules. The characters are those of
 * {@link Code128#codeIt(String)}; symbol 0 is at 207 as well, because its
 * character is a space, which HTML collapses.
 */
final class Code128FontGenerator {

	static final Path RESOURCE = Paths
			.get("src/main/resources/cz/bliksoft/javautils/barcodes/" + Code128.FONT_RESOURCE);

	private static final int UNITS_PER_EM = 2048;
	private static final int MODULE = 50;
	private static final int QUIET_ZONE = 10 * MODULE;
	private static final int BAR_HEIGHT = 1800;
	private static final int ASCENT = 2000;
	private static final int LINE_GAP = 50;

	private static final int SYMBOLS = 107;
	private static final int FIRST_START = 103;
	private static final int STOP = 106;
	/** Glyph 0 is .notdef, symbol n is glyph n + 1. */
	private static final int GLYPHS = SYMBOLS + 1;
	private static final int FIRST_CHAR = 32;
	private static final int LAST_CHAR = 207;

	private static final int MAX_BARS = 4;
	/** 2027-01-02 in seconds since 1904: fixed, so that each run gives the same file. */
	private static final long CREATED = 3881692800L;

	private static final String[] NAMES = { //
			"Copyright (c) 2027 Jakub Jel\u00EDnek", // 0 copyright
			"Code 128", // 1 family
			"Regular", // 2 style
			"Bliksoft Code 128 2.000", // 3 unique id
			"Code 128", // 4 full name
			"Version 2.000", // 5
			"Code128", // 6 PostScript name
			null, null, //
			"Jakub Jel\u00EDnek", // 9 designer
			"Code 128 barcode symbols, generated from the symbol table of ISO/IEC 15417. Part of BSToolbox.", // 10
			null, null, //
			"GNU Lesser General Public License v2.1. As a special exception, documents may embed this font, "
					+ "whole or in part, without the license applying to them.", // 13
			"https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html" }; // 14

	private Code128FontGenerator() {
	}

	public static void main(String[] args) throws IOException {
		Files.write(RESOURCE, generate());
	}

	/** Big-endian output, as in the font format. */
	private static final class Table extends DataOutputStream {
		Table() {
			super(new ByteArrayOutputStream());
		}

		Table shorts(int... values) throws IOException {
			for (int v : values)
				writeShort(v);
			return this;
		}

		byte[] bytes() {
			return ((ByteArrayOutputStream) out).toByteArray();
		}
	}

	static byte[] generate() throws IOException {
		int[] advances = new int[GLYPHS];
		int[] bearings = new int[GLYPHS];
		int[] offsets = new int[GLYPHS + 1];
		Table glyf = new Table();
		int advanceSum = 0;
		int maxX = 0;
		int minRight = Integer.MAX_VALUE;
		for (int glyph = 0; glyph < GLYPHS; glyph++) {
			// .notdef is empty, as wide as a symbol
			int[] widths = glyph == 0 ? new int[] { 0, 11 } : Code128.pattern(glyph - 1);
			int symbol = glyph - 1;
			int x = symbol >= FIRST_START && symbol < STOP ? QUIET_ZONE : 0;
			bearings[glyph] = x;
			int barsEnd = x;
			int bars = glyph == 0 ? 0 : (widths.length + 1) / 2;
			int[] edges = new int[2 * bars];
			for (int i = 0; i < widths.length; i++) {
				if (i % 2 == 0 && glyph > 0) {
					edges[i] = x;
					edges[i + 1] = barsEnd = x + widths[i] * MODULE;
				}
				x += widths[i] * MODULE;
			}
			advances[glyph] = symbol == STOP ? x + QUIET_ZONE : x;
			advanceSum += advances[glyph];
			maxX = Math.max(maxX, barsEnd);
			if (bars > 0) {
				minRight = Math.min(minRight, advances[glyph] - barsEnd);
				writeGlyph(glyf, edges);
			}
			offsets[glyph + 1] = glyf.size();
		}

		Map<String, byte[]> tables = new TreeMap<>();
		tables.put("glyf", glyf.bytes());

		Table loca = new Table();
		for (int offset : offsets)
			loca.writeInt(offset);
		tables.put("loca", loca.bytes());

		Table hmtx = new Table();
		for (int glyph = 0; glyph < GLYPHS; glyph++)
			hmtx.shorts(advances[glyph], bearings[glyph]);
		tables.put("hmtx", hmtx.bytes());

		Table head = new Table();
		head.writeInt(0x00010000);
		head.writeInt(0x00020000); // revision 2.0
		head.writeInt(0); // checksum adjustment, set at the end
		head.writeInt(0x5F0F3CF5);
		head.shorts(0b0000_0000_0000_0011, UNITS_PER_EM); // baseline at y=0, left bearing at x=0
		head.writeLong(CREATED);
		head.writeLong(CREATED);
		head.shorts(0, 0, maxX, BAR_HEIGHT, 0, 8, 2, 1, 0);
		tables.put("head", head.bytes());

		Table hhea = new Table();
		hhea.writeInt(0x00010000);
		hhea.shorts(ASCENT, 0, LINE_GAP, 23 * MODULE, 0, minRight, maxX, 1, 0, 0, 0, 0, 0, 0, 0, GLYPHS);
		tables.put("hhea", hhea.bytes());

		Table maxp = new Table();
		maxp.writeInt(0x00010000);
		maxp.shorts(GLYPHS, 4 * MAX_BARS, MAX_BARS, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0);
		tables.put("maxp", maxp.bytes());

		Table os2 = new Table();
		os2.shorts(4, advanceSum / GLYPHS, 400, 5, 0); // embedding is not restricted
		os2.shorts(1000, 1000, 0, 200, 1000, 1000, 0, 800, 100, 900); // sub-, superscript, strikeout
		os2.writeShort(0);
		os2.write(new byte[10]); // panose
		os2.writeInt(0b11); // Basic Latin, Latin-1 Supplement
		os2.writeInt(0);
		os2.writeInt(0);
		os2.writeInt(0);
		os2.writeBytes("BSFT");
		os2.shorts(0x0040, FIRST_CHAR, LAST_CHAR, ASCENT, 0, LINE_GAP, ASCENT, 0);
		os2.writeInt(1); // Latin 1
		os2.writeInt(0);
		os2.shorts(BAR_HEIGHT, BAR_HEIGHT, 0, 32, 1);
		tables.put("OS/2", os2.bytes());

		Table post = new Table();
		post.writeInt(0x00030000);
		post.writeInt(0);
		post.shorts(-100, 50);
		post.writeInt(0);
		post.write(new byte[16]);
		tables.put("post", post.bytes());

		// smoothing at every size: without it the bars are rounded to whole pixels
		tables.put("gasp", new Table().shorts(0, 1, 0xFFFF, 2).bytes());
		tables.put("cmap", cmap());
		tables.put("name", names());
		return font(tables);
	}

	/** Bars as rectangles, clockwise. */
	private static void writeGlyph(Table glyf, int[] edges) throws IOException {
		int bars = edges.length / 2;
		glyf.shorts(bars, edges[0], 0, edges[edges.length - 1], BAR_HEIGHT);
		for (int bar = 0; bar < bars; bar++)
			glyf.writeShort(4 * bar + 3);
		glyf.writeShort(0); // no instructions
		for (int point = 0; point < 4 * bars; point++)
			glyf.writeByte(1); // on the curve, coordinates as words
		int last = 0;
		for (int bar = 0; bar < bars; bar++) {
			int left = edges[2 * bar];
			int right = edges[2 * bar + 1];
			glyf.shorts(left - last, 0, right - left, 0);
			last = right;
		}
		for (int bar = 0; bar < bars; bar++)
			glyf.shorts(0, BAR_HEIGHT, 0, -BAR_HEIGHT);
		while (glyf.size() % 4 != 0)
			glyf.writeByte(0);
	}

	private static byte[] cmap() throws IOException {
		// first and last character, first glyph
		int[][] segments = { { 32, 126, 1 }, { 195, 206, 96 }, { 207, 207, 1 }, { 0xFFFF, 0xFFFF, 0 } };
		int n = segments.length;
		Table cmap = new Table();
		cmap.shorts(0, 2);
		cmap.shorts(0, 3); // Unicode
		cmap.writeInt(20);
		cmap.shorts(3, 1); // Windows, Unicode
		cmap.writeInt(20);
		int range = 2 * Integer.highestOneBit(n);
		cmap.shorts(4, 16 + 8 * n, 0, 2 * n, range, Integer.numberOfTrailingZeros(range / 2), 2 * n - range);
		for (int[] s : segments)
			cmap.writeShort(s[1]);
		cmap.writeShort(0);
		for (int[] s : segments)
			cmap.writeShort(s[0]);
		for (int[] s : segments)
			cmap.writeShort(s[0] == 0xFFFF ? 1 : s[2] - s[0]);
		for (int i = 0; i < n; i++)
			cmap.writeShort(0);
		return cmap.bytes();
	}

	private static byte[] names() throws IOException {
		int count = 0;
		for (String name : NAMES)
			if (name != null)
				count++;
		Table table = new Table();
		Table strings = new Table();
		table.shorts(0, 2 * count, 6 + 2 * count * 12);
		int[][] platforms = { { 1, 0, 0 }, { 3, 1, 0x409 } };
		for (int[] platform : platforms) {
			Charset charset = platform[0] == 1 ? StandardCharsets.US_ASCII : StandardCharsets.UTF_16BE;
			for (int id = 0; id < NAMES.length; id++)
				if (NAMES[id] != null) {
					byte[] text = (platform[0] == 1 ? NAMES[id].replace('\u00ED', 'i') : NAMES[id]).getBytes(charset);
					table.shorts(platform[0], platform[1], platform[2], id, text.length, strings.size());
					strings.write(text);
				}
		}
		table.write(strings.bytes());
		return table.bytes();
	}

	private static byte[] font(Map<String, byte[]> tables) throws IOException {
		int n = tables.size();
		int range = 16 * Integer.highestOneBit(n);
		Table font = new Table();
		font.writeInt(0x00010000);
		font.shorts(n, range, Integer.numberOfTrailingZeros(range / 16), 16 * n - range);
		Table data = new Table();
		int start = 12 + 16 * n;
		int head = 0;
		for (Map.Entry<String, byte[]> table : tables.entrySet()) {
			if (table.getKey().equals("head"))
				head = start + data.size();
			font.writeBytes(table.getKey());
			font.writeInt(checksum(table.getValue()));
			font.writeInt(start + data.size());
			font.writeInt(table.getValue().length);
			data.write(table.getValue());
			while (data.size() % 4 != 0)
				data.writeByte(0);
		}
		font.write(data.bytes());
		byte[] result = font.bytes();
		int adjustment = 0xB1B0AFBA - checksum(result);
		for (int i = 0; i < 4; i++)
			result[head + 8 + i] = (byte) (adjustment >>> (24 - 8 * i));
		return result;
	}

	private static int checksum(byte[] data) {
		int sum = 0;
		for (int i = 0; i < data.length; i++)
			sum += (data[i] & 0xFF) << (24 - 8 * (i % 4));
		return sum;
	}
}
