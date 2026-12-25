/*
 * Copyright 2026 Glenn Sanson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package fr.b0x.appletRunner.compat.jaxb;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Compatibility replacement for {@code javax.xml.bind.DatatypeConverter} (removed in JDK 11).
 */
public final class CompatDatatypeConverter {

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private CompatDatatypeConverter() {
    }

    public static byte[] parseBase64Binary(String lexicalXSDBase64Binary) {
        return lexicalXSDBase64Binary != null ? Base64.getMimeDecoder().decode(lexicalXSDBase64Binary.trim()) : new byte[0];
    }

    public static String printBase64Binary(byte[] val) {
        return val != null ? Base64.getEncoder().encodeToString(val) : "";
    }

    public static byte[] parseHexBinary(String s) {
        return s != null ? HEX.parseHex(s.trim()) : new byte[0];
    }

    public static String printHexBinary(byte[] val) {
        return val != null ? HEX.formatHex(val) : "";
    }

    public static String parseString(String lexicalXSDString) {
        return lexicalXSDString;
    }

    public static String printString(String val) {
        return val;
    }

    public static int parseInt(String lexicalXSDInt) {
        return Integer.parseInt(lexicalXSDInt.trim());
    }

    public static String printInt(int val) {
        return Integer.toString(val);
    }

    public static long parseLong(String lexicalXSDLong) {
        return Long.parseLong(lexicalXSDLong.trim());
    }

    public static String printLong(long val) {
        return Long.toString(val);
    }

    public static short parseShort(String lexicalXSDShort) {
        return Short.parseShort(lexicalXSDShort.trim());
    }

    public static String printShort(short val) {
        return Short.toString(val);
    }

    public static boolean parseBoolean(String lexicalXSDBoolean) {
        String s = lexicalXSDBoolean != null ? lexicalXSDBoolean.trim() : "";
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    public static String printBoolean(boolean val) {
        return Boolean.toString(val);
    }

    public static byte parseByte(String lexicalXSDByte) {
        return Byte.parseByte(lexicalXSDByte.trim());
    }

    public static String printByte(byte val) {
        return Byte.toString(val);
    }

    public static float parseFloat(String lexicalXSDFloat) {
        return Float.parseFloat(lexicalXSDFloat.trim());
    }

    public static String printFloat(float val) {
        return Float.toString(val);
    }

    public static double parseDouble(String lexicalXSDDouble) {
        return Double.parseDouble(lexicalXSDDouble.trim());
    }

    public static String printDouble(double val) {
        return Double.toString(val);
    }

    public static BigInteger parseInteger(String lexicalXSDInteger) {
        return new BigInteger(lexicalXSDInteger.trim());
    }

    public static String printInteger(BigInteger val) {
        return val.toString();
    }

    public static BigDecimal parseDecimal(String lexicalXSDDecimal) {
        return new BigDecimal(lexicalXSDDecimal.trim());
    }

    public static String printDecimal(BigDecimal val) {
        return val.toPlainString();
    }
}
