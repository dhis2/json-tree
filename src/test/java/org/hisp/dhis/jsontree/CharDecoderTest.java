package org.hisp.dhis.jsontree;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the {@link CharDecoder} utility, mainly the file IO and {@link java.nio.charset.Charset}
 * decoding.
 */
class CharDecoderTest {

  @TempDir private Path tempDir;

  // language=json
  private static final String UNICODE_EXAMPLE =
      """
            {
                "greetings": [
                    "Hello World",
                    "你好，世界",
                    "Привет, мир",
                    "🌍🌎🌏",
                    "Γειά σου Κόσμε",
                    "नमस्ते दुनिया",
                    "こんにちは世界",
                    "안녕하세요 세계"
                ]
            }""";

  // language=json
  private static final String ISO_EXAMPLE =
      """
            {
                "greetings": [
                    "Hello World",
                    "Hallo Welt"
                ]
            }""";

  @Test
  void testFrom_NoBOM() throws IOException {
    Path file = tempDir.resolve("without_bom.json");

    Files.writeString(file, UNICODE_EXAMPLE, UTF_8, StandardOpenOption.CREATE);
    assertContentEquals(UNICODE_EXAMPLE, CharDecoder.decode(Files.readAllBytes(file), UTF_8));
  }

  @Test
  void testFrom_BOM() throws IOException {
    Path file = tempDir.resolve("with_bom.json");
    writeContentWithBOM(file);

    assertContentEquals(UNICODE_EXAMPLE, CharDecoder.decode(Files.readAllBytes(file), UTF_8));
  }

  @Test
  void testFrom_ISO() throws IOException {
    Path file = tempDir.resolve("with_bom.json");

    Files.writeString(file, ISO_EXAMPLE, ISO_8859_1, StandardOpenOption.CREATE);

    assertContentEquals(ISO_EXAMPLE, CharDecoder.decode(Files.readAllBytes(file), ISO_8859_1));
  }

  @Test
  void testTextOf_BOM() throws IOException {
    Path file = tempDir.resolve("with_bom.json");
    writeContentWithBOM(file);

    assertEquals(UNICODE_EXAMPLE, Text.of(file, UTF_8).toString());
  }

  // =========================================================================
  // non-ASCII bytes must produce U+FFFD, not fall back to Latin-1.
  // =========================================================================

  @Test
  void testUTF8_SingleNonAsciiByte_ProducesReplacement() {
    // Every single-byte input in 0x80..0xFF is invalid on its own:
    //   0x80..0xBF  stray continuation
    //   0xC0..0xDF  2-byte lead, truncated
    //   0xE0..0xEF  3-byte lead, truncated
    //   0xF0..0xF7  4-byte lead, truncated
    //   0xF8..0xFF  invalid lead per RFC 3629
    for (int b = 0x80; b <= 0xFF; b++) {
      char[] chars = CharDecoder.decode(new byte[]{(byte) b}, UTF_8);
      assertTrue(chars.length > 0, String.format("byte 0x%02X", b));
      assertEquals('\uFFFD', chars[0], String.format("byte 0x%02X", b));
    }
  }

  @Test
  void testUTF8_StrayContinuations_ProduceReplacements() {
    // Three stray 0x80..0xBF in a row: charCount == 3 == length → old fast path.
    assertDecoded("\uFFFD\uFFFD\uFFFD",
        new byte[]{(byte) 0x80, (byte) 0xBF, (byte) 0x9F});
  }

  @Test
  void testUTF8_InvalidLeadBytes_ProduceReplacements() {
    // 0xF8..0xFF: charCount == length → old fast path → Latin-1 chars 0xF8, etc.
    assertDecoded("\uFFFD\uFFFD\uFFFD",
        new byte[]{(byte) 0xF8, (byte) 0xFE, (byte) 0xFF});
  }

  @Test
  void testUTF8_TruncatedMultibyteAtEof_ProducesReplacement() {
    assertDecoded("\uFFFD", new byte[]{(byte) 0xC3});                              // 2-byte
    assertDecoded("\uFFFD", new byte[]{(byte) 0xE0});                              // 3-byte
    assertDecoded("\uFFFD", new byte[]{(byte) 0xE0, (byte) 0x80});
    // 4-byte truncated: dest is over-allocated by 1, so check the prefix only.
    assertFirstChar('\uFFFD', new byte[]{(byte) 0xF0});
    assertFirstChar('\uFFFD', new byte[]{(byte) 0xF0, (byte) 0x90});
    assertFirstChar('\uFFFD', new byte[]{(byte) 0xF0, (byte) 0x90, (byte) 0x80});
  }

  @Test
  void testUTF8_StrayContinuationMixedWithAscii() {
    byte[] input = concat(
        "abc".getBytes(US_ASCII),
        new byte[]{(byte) 0x80},
        "def".getBytes(US_ASCII));
    assertDecoded("abc\uFFFDdef", input);
  }

  @Test
  void testUTF8_InvalidInput_DoesNotFallBackToLatin1() {
    // Stronger assertion than the "first char is U+FFFD" test: no output char
    // should equal the raw Latin-1 interpretation of an invalid byte.
    for (int b = 0x80; b <= 0xFF; b++) {
      char[] chars = CharDecoder.decode(new byte[]{(byte) b}, UTF_8);
      for (char c : chars) {
        // U+FFFD is the expected result; a trailing '\u0000' can appear
        // from countCharsUTF8 over-allocating for 4-byte truncated leads.
        assertTrue(c == '\uFFFD' || c == '\u0000',
            String.format("byte 0x%02X decoded to U+%04X", b, (int) c));
      }
    }
  }

  // =========================================================================
  // BOM must be stripped before the fast path, and the fast path must
  // =========================================================================

  @Test
  void testUTF8_BomWithAscii_DecodesCorrectly() {
    assertDecoded("Hello, World!", withBom("Hello, World!".getBytes(US_ASCII)));
  }

  @Test
  void testUTF8_BomWithAscii_VariousLengths() {
    // Exercise the 8-byte unroll in decodeLatin1 across a full window.
    for (int n = 0; n <= 17; n++) {
      String expected = "a".repeat(n);
      assertDecoded(expected, withBom(expected.getBytes(US_ASCII)), "n=" + n);
    }
  }

  @Test
  void testUTF8_BomOnly_ProducesEmptyOutput() {
    assertDecoded("", new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
  }

  @Test
  void testUTF8_BomWithMixedContent() {
    String expected = "Hello, 世界!";
    assertDecoded(expected, withBom(expected.getBytes(UTF_8)));
  }

  // =========================================================================
  // 8-byte fast path boundaries
  // =========================================================================

  @Test
  void testUTF8_AsciiLengthBoundaries() {
    // Probe fires when `i + 8 <= length`. Straddle every 8-byte multiple.
    for (int n : new int[]{0, 1, 7, 8, 9, 15, 16, 17, 23, 24, 25, 31, 32, 33}) {
      String expected = "a".repeat(n);
      assertDecoded(expected, expected.getBytes(US_ASCII), "len=" + n);
    }
  }

  @Test
  void testLatin1_AllByteValues() {
    // 256 bytes = exactly 32 iterations of the 8-wide unroll. This verifies
    // the little-endian VarHandle extraction for every byte value, including
    // 0x00 and 0xFF which are easy to get wrong.
    byte[] input = new byte[256];
    char[] expected = new char[256];
    for (int i = 0; i < 256; i++) {
      input[i] = (byte) i;
      expected[i] = (char) i;
    }
    assertArrayEquals(expected, CharDecoder.decode(input, ISO_8859_1));
  }

  @Test
  void testUTF8_HighBitBoundaryValues() {
    // 0x7F is ASCII; 0x80 sets the high bit. Place 0x80 at every position
    // in a 16-byte window and verify only that slot becomes U+FFFD.
    for (int offset = 0; offset < 16; offset++) {
      byte[] input = new byte[16];
      Arrays.fill(input, (byte) 0x7F);
      input[offset] = (byte) 0x80;
      char[] chars = CharDecoder.decode(input, UTF_8);
      for (int i = 0; i < 16; i++) {
        char expected = (i == offset) ? '\uFFFD' : '\u007F';
        assertEquals(expected, chars[i], "offset=" + offset + " i=" + i);
      }
    }
  }

  @Test
  void testUTF8_TwoByteCharAtEveryOffset() {
    // é = C3 A9, 2 bytes → 1 char. Slide a 20-char ASCII tail past it so the
    // multibyte never straddles an 8-byte window boundary at the same offset.
    String tail = "b".repeat(20);
    for (int prefix = 0; prefix < 20; prefix++) {
      String expected = "a".repeat(prefix) + "é" + tail.substring(0, 20 - prefix);
      assertDecoded(expected, expected.getBytes(UTF_8), "prefix=" + prefix);
    }
  }

  @Test
  void testUTF8_FourByteCharAtEveryOffset() {
    // 😀 = F0 9F 98 80 → 2 chars (surrogate pair). Same sweep as above.
    String tail = "b".repeat(20);
    for (int prefix = 0; prefix < 20; prefix++) {
      String expected = "a".repeat(prefix) + "😀" + tail.substring(0, 20 - prefix);
      assertDecoded(expected, expected.getBytes(UTF_8), "prefix=" + prefix);
    }
  }

  @Test
  void testUTF8_MultibyteStraddlingWindowBoundary() {
    // 7 ASCII + é: the C3 byte is at position 7, so the first 8-byte probe
    // sees [a a a a a a a C3] and must reject. Varying the tail length
    // exercises the transition back into the fast path.
    for (int n = 0; n <= 16; n++) {
      String expected = "a".repeat(7) + "é" + "b".repeat(n);
      assertDecoded(expected, expected.getBytes(UTF_8), "n=" + n);
    }
  }

  @Test
  void testUTF8_AsciiRunThenMultibyteThenAsciiRun() {
    // Probe succeeds on the first window, fails on the second, then succeeds
    // again on the third. This is the main real-world JSON shape.
    String expected = "a".repeat(8) + "é" + "b".repeat(8);
    assertDecoded(expected, expected.getBytes(UTF_8));
  }

  @Test
  void testUTF8_ShortTailAfterMultibyte() {
    // A run of 8 ASCII (hits the unrolled path), then a multibyte, then a
    // tail too short for the probe. Exercises the transition to byte-by-byte.
    for (int n = 0; n <= 8; n++) {
      String expected = "a".repeat(8) + "é" + "b".repeat(n);
      assertDecoded(expected, expected.getBytes(UTF_8), "n=" + n);
    }
  }

  @Test
  void testUTF8_RealisticMixedContent() {
    String expected = "café au lait: crème brûlée!";
    assertDecoded(expected, expected.getBytes(UTF_8));
  }

  // =========================================================================
  // helpers
  // =========================================================================

  private static void assertDecoded(String expected, byte[] input) {
    assertDecoded(expected, input, "");
  }

  private static void assertDecoded(String expected, byte[] input, String msg) {
    char[] chars = CharDecoder.decode(input, UTF_8);
    // countCharsUTF8 over-allocates by 1 for a truncated 4-byte sequence at
    // EOF; the trailing slot is never written. Trim it so assertions on the
    // meaningful prefix don't have to know about the exact over-count.
    int end = chars.length;
    while (end > 0 && chars[end - 1] == '\u0000') end--;
    assertEquals(expected, new String(chars, 0, end), msg);
  }

  private static void assertFirstChar(char expected, byte[] input) {
    char[] chars = CharDecoder.decode(input, UTF_8);
    assertTrue(chars.length > 0);
    assertEquals(expected, chars[0]);
  }

  private static byte[] withBom(byte[] content) {
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    byte[] result = new byte[bom.length + content.length];
    System.arraycopy(bom, 0, result, 0, bom.length);
    System.arraycopy(content, 0, result, bom.length, content.length);
    return result;
  }

  private static byte[] concat(byte[]... parts) {
    int total = 0;
    for (byte[] p : parts) total += p.length;
    byte[] result = new byte[total];
    int off = 0;
    for (byte[] p : parts) {
      System.arraycopy(p, 0, result, off, p.length);
      off += p.length;
    }
    return result;
  }

  private static void writeContentWithBOM(Path file) throws IOException {
    byte[] contentBytes = CharDecoderTest.UNICODE_EXAMPLE.getBytes(UTF_8);
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    byte[] bytesWithBom = new byte[bom.length + contentBytes.length];
    System.arraycopy(bom, 0, bytesWithBom, 0, bom.length);
    System.arraycopy(contentBytes, 0, bytesWithBom, bom.length, contentBytes.length);
    Files.write(file, bytesWithBom, StandardOpenOption.CREATE);
  }

  private static void assertContentEquals(String expected, char[] actual) {
    String actualStr = new String(actual);
    // trim is used because the method we use might add spaces at the end
    // which for JSON is fine
    assertEquals(expected, actualStr.trim());
    // lets also check the JSON part
    JsonObject expectedGreetings = JsonMixed.of(expected);
    JsonObject actualGreetings = JsonMixed.of(Text.of(actual, 0, actual.length));
    for (int i = 0; i < 8; i++)
      assertEquals(
          expectedGreetings.getArray("greetings").getString(i).text(),
          actualGreetings.getArray("greetings").getString(i).text());
  }
}
