package io.github.shaonialife.carptocar.zeeho;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Minimal flat-object JSON support for the small, fixed PXC control messages. */
public final class PxcJson {
    private PxcJson() {}

    public static byte[] encode(Object... pairs) {
        if ((pairs.length & 1) != 0) throw new IllegalArgumentException("key/value pairs required");
        StringBuilder out = new StringBuilder("{");
        for (int i = 0; i < pairs.length; i += 2) {
            if (i != 0) out.append(',');
            quote(out, (String) pairs[i]); out.append(':');
            Object value = pairs[i + 1];
            if (value instanceof String) quote(out, (String) value);
            else if (value instanceof Number || value instanceof Boolean) out.append(value);
            else throw new IllegalArgumentException("unsupported JSON value");
        }
        return out.append('}').toString().getBytes(StandardCharsets.UTF_8);
    }

    public static String stringField(byte[] json, String key) throws IOException {
        String text = new String(json, StandardCharsets.UTF_8);
        int valueAt = valueAt(text, key);
        if (valueAt >= text.length() || text.charAt(valueAt) != '"') throw new IOException("missing string " + key);
        StringBuilder decoded = new StringBuilder();
        for (int i = valueAt + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') return decoded.toString();
            if (c == '\\') {
                if (++i >= text.length()) break;
                c = text.charAt(i);
                if (c == 'u') {
                    if (i + 4 >= text.length()) break;
                    try { decoded.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16)); }
                    catch (NumberFormatException error) { throw new IOException("bad unicode escape", error); }
                    i += 4; continue;
                }
                switch (c) {
                    case 'n': c = '\n'; break;
                    case 'r': c = '\r'; break;
                    case 't': c = '\t'; break;
                    case 'b': c = '\b'; break;
                    case 'f': c = '\f'; break;
                    case '"': case '\\': case '/': break;
                    default: throw new IOException("bad JSON escape");
                }
            }
            decoded.append(c);
        }
        throw new IOException("unterminated string " + key);
    }

    public static boolean booleanField(byte[] json, String key) throws IOException {
        String text = new String(json, StandardCharsets.UTF_8);
        int at = valueAt(text, key);
        if (text.startsWith("true", at)) return true;
        if (text.startsWith("false", at)) return false;
        throw new IOException("missing boolean " + key);
    }

    private static int valueAt(String text, String key) throws IOException {
        int at = text.indexOf('"' + key + '"');
        if (at < 0) throw new IOException("missing " + key);
        at += key.length() + 2;
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        if (at >= text.length() || text.charAt(at++) != ':') throw new IOException("bad JSON field");
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        return at;
    }

    private static void quote(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default: if (c < 32) out.append(String.format("\\u%04x", (int) c)); else out.append(c);
            }
        }
        out.append('"');
    }
}
