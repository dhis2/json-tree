package org.hisp.dhis.jsontree;

import static java.lang.System.Logger.Level.WARNING;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Utility class for decoding bytes to {@code char[]}.
 *
 * @author Jan Bernitt
 * @since 1.9
 */
final class CharDecoder {

  private static final System.Logger log = System.getLogger(CharDecoder.class.getName());

  /**
   * @implNote With lazy parsing one precondition is that we need to have the entire input in
   *     memory. Therefore, the general approach to IO is not to stream or buffer but to get the
   *     JSON into memory as efficient as possible. Mainly this is about avoiding extra intermediate
   *     representations and short-lived objects during the charset decoding.
   * @param bytes binary of a JSON file
   * @param encoding the encoding assumed
   * @return the character in the file
   */
  static char[] decode(byte[] bytes, Charset encoding) {
    if (StandardCharsets.UTF_8.equals(encoding)) return decodeUTF8(bytes);
    if (StandardCharsets.US_ASCII.equals(encoding)) return decodeAscii(bytes);
    if (StandardCharsets.ISO_8859_1.equals(encoding)) return decodeIso88591(bytes);
    return new String(bytes, encoding).toCharArray();
  }

  private static char[] decodeAscii(byte[] src) {
    char[] dest = new char[src.length];
    for (int i = 0; i < src.length; i++) {
      int b = src[i] & 0xFF;
      dest[i] = (b <= 0x7F) ? (char) b : '\uFFFD'; // US-ASCII is strictly 7‑bit
    }
    return dest;
  }

  private static final VarHandle LONG_LE =
      MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
  private static final long HIGH_BITS = 0x8080808080808080L;

  private static char[] decodeIso88591(byte[] src) {
    return decodeLatin1(src, 0, src.length);
  }

  private static char[] decodeLatin1(byte[] src, int start, int end) {
    int n = end - start;
    char[] dest = new char[n];
    int i = 0; // dest index; src index is start + i
    while (i + 8 <= n) {
      long w = (long) LONG_LE.get(src, start + i);
      dest[i    ] = (char) ( w         & 0xFF);
      dest[i + 1] = (char) ((w >>>  8) & 0xFF);
      dest[i + 2] = (char) ((w >>> 16) & 0xFF);
      dest[i + 3] = (char) ((w >>> 24) & 0xFF);
      dest[i + 4] = (char) ((w >>> 32) & 0xFF);
      dest[i + 5] = (char) ((w >>> 40) & 0xFF);
      dest[i + 6] = (char) ((w >>> 48) & 0xFF);
      dest[i + 7] = (char) ((w >>> 56) & 0xFF);
      i += 8;
    }
    while (i < n) dest[i] = (char) (src[start + i++] & 0xFF);
    return dest;
  }

  private static char[] decodeUTF8(byte[] src) {
    int i = 0;
    int length = src.length;
    if (length >= 3
        && src[i] == (byte) 0xEF
        && src[i + 1] == (byte) 0xBB
        && src[i + 2] == (byte) 0xBF) {
      i = 3; // skip the BOM bytes
    }
    int countOrNeg = countCharsUTF8(src, i, length);
    // extra fast path: entire input is ASCII
    if (countOrNeg < 0) return decodeLatin1(src, i, length);  // pure ASCII
    int charCount = countOrNeg;
    int errors = 0;
    int offset = 0;
    char[] dest = new char[charCount];
    while (i < length) {
      // fast path: next 8 bytes are all ASCII
      if (i + 8 <= length && offset + 8 <= dest.length) {
        long w = (long) LONG_LE.get(src, i);
        if ((w & HIGH_BITS) == 0) {
          dest[offset    ] = (char) ( w         & 0xFF);
          dest[offset + 1] = (char) ((w >>>  8) & 0xFF);
          dest[offset + 2] = (char) ((w >>> 16) & 0xFF);
          dest[offset + 3] = (char) ((w >>> 24) & 0xFF);
          dest[offset + 4] = (char) ((w >>> 32) & 0xFF);
          dest[offset + 5] = (char) ((w >>> 40) & 0xFF);
          dest[offset + 6] = (char) ((w >>> 48) & 0xFF);
          dest[offset + 7] = (char) ((w >>> 56) & 0xFF);
          i += 8;
          offset += 8;
          continue;
        }
      }
      // slow path: byte-by-byte decode
      int b = src[i++] & 0xFF; // treat as unsigned
      if (b < 0x80) { // 0xxxxxxx (ASCII)
        dest[offset++] = (char) b;
      } else if ((b & 0xE0) == 0xC0) { // 110xxxxx → 2 bytes
        if (i < length) {
          int cp = ((b & 0x1F) << 6) | (src[i++] & 0x3F);
          dest[offset++] = (char) cp;
        } else {
          dest[offset++] = '�'; // Invalid UTF‑8, replacement character;
          errors++;
        }
      } else if ((b & 0xF0) == 0xE0) { // 1110xxxx → 3 bytes
        if (i + 1 < length) {
          int cp = ((b & 0x0F) << 12) | ((src[i++] & 0x3F) << 6) | (src[i++] & 0x3F);
          dest[offset++] = (char) cp;
        } else {
          i = length;
          dest[offset++] = '�'; // Invalid UTF‑8, replacement character;
          errors++;
        }
      } else if ((b & 0xF8) == 0xF0) { // 11110xxx → 4 bytes (supplementary)
        if (i + 2 < length) {
          int cp =
              ((b & 0x07) << 18)
                  | ((src[i++] & 0x3F) << 12)
                  | ((src[i++] & 0x3F) << 6)
                  | (src[i++] & 0x3F);
          // Convert to surrogate pair
          cp -= 0x10000;
          dest[offset++] = (char) (0xD800 | (cp >> 10));
          dest[offset++] = (char) (0xDC00 | (cp & 0x3FF));
        } else {
          i = length;
          dest[offset++] = '�'; // Invalid UTF‑8, replacement character;
          errors++;
        }
      } else {
        dest[offset++] = '�'; // Invalid UTF‑8, replacement character
        errors++;
      }
    }
    if (errors > 0) log.log(WARNING, "UTF-8 contained %d illegal byte sequences".formatted(errors));
    return dest;
  }

  /**
   * @return the number of {@code char}s to allocate. If the input is pure
   *         ASCII the return value is negated, i.e. {@code -N} means
   *         "N chars, all ASCII". The caller must only use the magnitude
   *         when {@code >= 0}; when {@code < 0} it takes the fast path.
   */
  private static int countCharsUTF8(byte[] src, int start, int length) {
    int count = 0;
    int i = start;
    int anyHigh = 0;
    while (i < length) {
      int b = src[i] & 0xFF;
      anyHigh |= b;
      if (b < 0xC0) {          // 0xxxxxxx ASCII or 10xxxxxx stray
        i += 1; count += 1;
      } else if (b < 0xE0) {   // 110xxxxx
        i += 2; count += 1;
      } else if (b < 0xF0) {   // 1110xxxx
        i += 3; count += 1;
      } else if (b < 0xF8) {   // 11110xxx
        i += 4; count += 2;
      } else {                 // 0xF8-0xFF invalid lead
        i += 1; count += 1;
      }
    }
    return (anyHigh & 0x80) == 0 ? -count : count;
  }
}
