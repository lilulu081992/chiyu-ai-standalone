package com.chiyu.common;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;

/**
 * 修复「UTF-8 字节被按 cp1252/latin1 误读一遍」形成的乱码。
 * <p>
 * 典型现象：中文“客单价”入库后变成 {@code å®¢å•ä»·}。原文字节是 UTF-8，
 * 被 Windows-1252 解码成字符串后又以 UTF-8 存回数据库，属于可逆变换。
 * <p>
 * 只在「原文不含中日韩字符、反解后含中日韩字符」时才改写，避免把合法的
 * 外文姓名、英文备注误当乱码。修复后仍写 UTF-8，由数据库 utf8mb4 列保存。
 */
public final class TextRepair {

    private static final Charset CP1252 = Charset.forName("windows-1252");
    private static final Charset LATIN1 = Charset.forName("ISO-8859-1");

    private TextRepair() {
    }

    /** 可安全重复调用：已经正常的中文不会被改动。 */
    public static String repair(String value) {
        if (value == null || value.isBlank() || hasCjk(value)) {
            return value;
        }
        byte[] raw = toBytes(value);
        if (raw == null || raw.length == 0) {
            return value;
        }
        CharsetDecoder decoder = Charset.forName("UTF-8").newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer decoded = decoder.decode(ByteBuffer.wrap(raw));
            String fixed = decoded.toString();
            return fixed.equals(value) || !hasCjk(fixed) ? value : fixed;
        } catch (CharacterCodingException e) {
            return value;
        }
    }

    /**
     * 逐字符回退到原始字节：先按 cp1252（覆盖智能引号、破折号、罗马数字等），
     * 再按 latin1（覆盖 cp1252 无映射的 C1 控制区 0x80-0x9F）。
     */
    private static byte[] toBytes(String value) {
        CharsetEncoder cp1252 = CP1252.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharsetEncoder latin1 = LATIN1.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        byte[] out = new byte[value.length() * 3];
        int n = 0;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            int written = encodeOne(cp1252, ch, out, n);
            if (written < 0) {
                written = encodeOne(latin1, ch, out, n);
            }
            if (written < 0) {
                return null;
            }
            n += written;
        }
        byte[] result = new byte[n];
        System.arraycopy(out, 0, result, 0, n);
        return result;
    }

    private static int encodeOne(CharsetEncoder encoder, char ch, byte[] out, int offset) {
        try {
            ByteBuffer bb = encoder.encode(CharBuffer.wrap(new char[]{ch}));
            int len = bb.remaining();
            if (offset + len > out.length) {
                return -1;
            }
            bb.get(out, offset, len);
            return len;
        } catch (CharacterCodingException e) {
            return -1;
        }
    }

    private static boolean hasCjk(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= '\u4e00' && ch <= '\u9fff')
                    || (ch >= '\u3400' && ch <= '\u4dbf')
                    || (ch >= '\uf900' && ch <= '\ufaff')) {
                return true;
            }
        }
        return false;
    }
}
