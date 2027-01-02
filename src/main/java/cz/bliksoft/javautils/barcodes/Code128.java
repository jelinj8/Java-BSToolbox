package cz.bliksoft.javautils.barcodes;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Code 128 (ISO/IEC 15417) for printable ASCII (32-126), with the code sets B
 * and C: the encoding with the fewest symbols.
 * <p>
 * The barcode is available as symbol values ({@link #encode(String)}), as an
 * image ({@link #getImage(String, int)}) or as a text for a Code 128 font
 * ({@link #codeIt(String)}), such as the bundled one ({@link #getFont()}).
 */
public class Code128 {

	private static final int CODE_C = 99;
	private static final int CODE_B = 100;
	private static final int START_B = 104;
	private static final int START_C = 105;
	private static final int STOP = 106;
	private static final int CHECK_MODULO = 103;

	/** Modules of a symbol; the stop symbol has {@link #STOP_MODULES}. */
	private static final int SYMBOL_MODULES = 11;
	private static final int STOP_MODULES = 13;

	/**
	 * The symbols by their values: widths in modules, a bar first, then alternately
	 * spaces and bars.
	 */
	private static final String[] PATTERNS = { //
			"212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
			"221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
			"221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
			"212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
			"231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
			"231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
			"314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
			"112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
			"111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
			"214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
			"114131", "311141", "411131", "211412", "211214", "211232", "2331112" };

	/**
	 * The bundled font, next to this class: family "Code 128", generated from the
	 * symbol table by Code128FontGenerator (test sources). The start and stop
	 * symbols include the quiet zones.
	 */
	public static final String FONT_RESOURCE = "code128_fixed.ttf"; //$NON-NLS-1$

	/** Symbol 0 in the font, as a character that is not a space. */
	public static final char SYMBOL_0 = 207;

	private static Font font;

	private Code128() {
	}

	/**
	 * The bundled font for texts of {@link #codeIt(String)}, size 1; use
	 * {@link Font#deriveFont(float)}. A module is 50/2048 of the font size wide.
	 *
	 * @return the font
	 */
	public static synchronized Font getFont() {
		if (font == null) {
			try (InputStream in = Code128.class.getResourceAsStream(FONT_RESOURCE)) {
				font = Font.createFont(Font.TRUETYPE_FONT, in);
			} catch (IOException | FontFormatException e) {
				throw new IllegalStateException("The Code 128 font cannot be loaded", e); //$NON-NLS-1$
			}
		}
		return font;
	}

	/** Widths of bars and spaces of a symbol in modules, a bar first. */
	static int[] pattern(int symbol) {
		String pattern = PATTERNS[symbol];
		int[] widths = new int[pattern.length()];
		for (int i = 0; i < widths.length; i++)
			widths[i] = pattern.charAt(i) - '0';
		return widths;
	}

	/**
	 * Encodes a text.
	 *
	 * @param text the text
	 * @return values of all symbols, from the start to the stop symbol;
	 *         {@code null} if the text has characters other than printable ASCII
	 */
	public static int[] encode(String text) {
		int n = text.length();
		for (int i = 0; i < n; i++)
			if (text.charAt(i) < 32 || text.charAt(i) > 126)
				return null;

		// symbols needed for the text from i on, when the code set B or C is active
		int[] restB = new int[n + 1];
		int[] restC = new int[n + 1];
		for (int i = n - 1; i >= 0; i--) {
			restB[i] = 1 + restB[i + 1];
			restC[i] = 1 + restB[i];
			if (isPair(text, i)) {
				restC[i] = Math.min(restC[i], 1 + restC[i + 2]);
				restB[i] = Math.min(restB[i], 1 + restC[i]);
			}
		}

		int[] symbols = new int[3 + 2 * n];
		int count = 0;
		boolean setC = isPair(text, 0) && restC[0] <= restB[0];
		symbols[count++] = setC ? START_C : START_B;
		int i = 0;
		while (i < n) {
			if (setC && isPair(text, i) && restC[i] == 1 + restC[i + 2]) {
				symbols[count++] = (text.charAt(i) - '0') * 10 + text.charAt(i + 1) - '0';
				i += 2;
			} else if (setC) {
				symbols[count++] = CODE_B;
				setC = false;
			} else if (restB[i] == 1 + restB[i + 1]) {
				symbols[count++] = text.charAt(i) - 32;
				i++;
			} else {
				symbols[count++] = CODE_C;
				setC = true;
			}
		}

		int sum = symbols[0];
		for (int k = 1; k < count; k++)
			sum = (sum + k * symbols[k]) % CHECK_MODULO;
		symbols[count++] = sum % CHECK_MODULO;
		symbols[count++] = STOP;
		return Arrays.copyOf(symbols, count);
	}

	/** Two digits at the position: one symbol of the code set C. */
	private static boolean isPair(String text, int i) {
		return i + 1 < text.length() && isDigit(text.charAt(i)) && isDigit(text.charAt(i + 1));
	}

	private static boolean isDigit(char c) {
		return c >= '0' && c <= '9';
	}

	/**
	 * The barcode as a text for a Code 128 font that has the symbols 0-94 at the
	 * characters 32-126 and the symbols 95-106 at 195-206, as the bundled one.
	 * <p>
	 * Symbol 0 is a space. Where spaces are collapsed or trimmed (HTML), replace it
	 * by {@link #SYMBOL_0}.
	 *
	 * @param text the text to encode
	 * @return the text to be written in the font; {@code null} if the text has
	 *         characters other than printable ASCII
	 */
	public static String codeIt(String text) {
		int[] symbols = encode(text);
		if (symbols == null)
			return null;
		StringBuilder result = new StringBuilder(symbols.length);
		for (int symbol : symbols)
			result.append((char) (symbol + (symbol < 95 ? 32 : 100)));
		return result.toString();
	}

	/**
	 * Image of the bars, black on transparent, without quiet zones.
	 *
	 * @param text the text to encode
	 * @param size height in pixels; a module is 1/25 of it wide, at least a pixel
	 * @return the image; {@code null} if the text has characters other than
	 *         printable ASCII
	 */
	public static BufferedImage getImage(String text, int size) {
		return getImage(text, Math.max(1, size / 25), size);
	}

	/**
	 * Image of the bars, black on transparent, without quiet zones.
	 *
	 * @param text        the text to encode
	 * @param moduleWidth width of a module (the narrowest bar) in pixels
	 * @param height      height in pixels
	 * @return the image; {@code null} if the text has characters other than
	 *         printable ASCII
	 */
	public static BufferedImage getImage(String text, int moduleWidth, int height) {
		int[] symbols = encode(text);
		if (symbols == null)
			return null;
		BufferedImage image = new BufferedImage(modules(symbols) * moduleWidth, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		try {
			g.setColor(Color.BLACK);
			int x = 0;
			for (int symbol : symbols) {
				int[] pattern = pattern(symbol);
				for (int k = 0; k < pattern.length; k++) {
					int width = pattern[k] * moduleWidth;
					if (k % 2 == 0)
						g.fillRect(x, 0, width, height);
					x += width;
				}
			}
		} finally {
			g.dispose();
		}
		return image;
	}

	/**
	 * Width of the barcode without quiet zones.
	 *
	 * @param text the text to encode
	 * @return width in modules
	 * @throws IllegalArgumentException if the text has characters other than
	 *                                  printable ASCII
	 */
	public static int getWidth(String text) {
		int[] symbols = encode(text);
		if (symbols == null)
			throw new IllegalArgumentException("Code 128: only printable ASCII characters can be encoded"); //$NON-NLS-1$
		return modules(symbols);
	}

	private static int modules(int[] symbols) {
		return (symbols.length - 1) * SYMBOL_MODULES + STOP_MODULES;
	}
}
