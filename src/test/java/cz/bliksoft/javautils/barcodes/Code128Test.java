package cz.bliksoft.javautils.barcodes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitArray;
import com.google.zxing.oned.Code128Reader;

/** The barcodes are read back by ZXing, which has its own symbol table. */
class Code128Test {

	private static final int QUIET = 20;

	/** Reads the middle row of the image. */
	private static String read(BufferedImage image) throws Exception {
		BitArray row = new BitArray(image.getWidth() + 2 * QUIET);
		for (int x = 0; x < image.getWidth(); x++)
			if (image.getRGB(x, image.getHeight() / 2) >>> 24 != 0)
				row.set(QUIET + x);
		com.google.zxing.Result result = new Code128Reader().decodeRow(0, row, null);
		assertEquals(BarcodeFormat.CODE_128, result.getBarcodeFormat());
		return result.getText();
	}

	private static void readable(String text) throws Exception {
		BufferedImage image = Code128.getImage(text, 1, 10);
		assertEquals(text, read(image));
		assertEquals(Code128.getWidth(text), image.getWidth());
	}

	@Test
	void everyCharacterAndPairIsRead() throws Exception {
		for (char c = 32; c < 127; c++)
			readable("x" + c);
		for (int i = 0; i < 100; i++)
			readable(String.format("%02d%02d", i, 99 - i));
	}

	@Test
	void mixedTextsAreRead() throws Exception {
		Random random = new Random(128);
		for (int i = 0; i < 5000; i++) {
			StringBuilder text = new StringBuilder();
			int length = 1 + random.nextInt(20);
			while (text.length() < length)
				text.append((char) (random.nextInt(4) > 0 ? '0' + random.nextInt(10) : 32 + random.nextInt(95)));
			readable(text.toString());
		}
	}

	@Test
	void fewestSymbols() {
		// start B, H, i, 1, code C, 23, 45, check, stop
		assertEquals(9, Code128.encode("Hi12345").length);
		// start C, 12, 34, check, stop
		assertEquals(5, Code128.encode("1234").length);
		// start C, 12, 34, code B, 5, check, stop
		assertEquals(7, Code128.encode("12345").length);
		// (104 + 65 + 2*17 + 3*18 + 4*19 + 5*20 + 6*66) % 103 = 5
		// two pairs inside of a text do not pay for the two switches
		assertArrayEquals(new int[] { 104, 65, 17, 18, 19, 20, 66, 5, 106 }, Code128.encode("a1234b"));
	}

	@Test
	void textForFonts() {
		// start B, A, check (104 + 33) % 103 = 34, stop
		assertEquals("\u00CCAB\u00CE", Code128.codeIt("A"));
		assertEquals("\u00CD", Code128.codeIt("1234").substring(0, 1));
	}

	@Test
	void imageSize() {
		BufferedImage image = Code128.getImage("A", 50);
		assertEquals(2 * (3 * 11 + 13), image.getWidth());
		assertEquals(50, image.getHeight());
	}

	@Test
	void otherCharactersAreRefused() {
		assertNull(Code128.encode("\u010Daj"));
		assertNull(Code128.codeIt("a\tb"));
		assertNull(Code128.getImage("a\nb", 50));
		assertThrows(IllegalArgumentException.class, () -> Code128.getWidth("\u010Daj"));
	}

	/** Writes the text in the bundled font, two pixels a module. */
	private static BufferedImage write(String code) {
		Font font = Code128.getFont().deriveFont(2 * 2048 / 50f);
		BufferedImage image = new BufferedImage(2 * (11 * code.length() + 30), 100, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.BLACK);
		g.setFont(font);
		g.drawString(code, 0, 90);
		g.dispose();
		return image;
	}

	@Test
	void fontIsRead() throws Exception {
		assertEquals("Code 128", Code128.getFont().getFamily());
		for (char c = 32; c < 127; c++)
			assertEquals("x" + c, read(write(Code128.codeIt("x" + c))));
		for (int i = 0; i < 100; i++) {
			String text = String.format("%02d%02d", i, 99 - i);
			assertEquals(text, read(write(Code128.codeIt(text))));
			assertEquals(text, read(write(Code128.codeIt(text).replace(' ', Code128.SYMBOL_0))));
		}
		assertEquals("Hi 000012345", read(write(Code128.codeIt("Hi 000012345"))));
	}

	@Test
	void fontIsGenerated() throws Exception {
		assertArrayEquals(Code128FontGenerator.generate(), Files.readAllBytes(Code128FontGenerator.RESOURCE));
	}
}
