package io.github.shaonialife.carptocar.zeeho;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

/** PXC packet framing, ported from CarWithin/TailingProtocol.swift (AGPL-3.0). */
public final class PxcProtocol {
    public static final int MAX_CONTROL = 65536;
    public static final int MAX_AUXILIARY = 8192;
    public static final int MAX_FRAME = 8 * 1024 * 1024;

    private PxcProtocol() {}

    public static final class Control {
        public final int command;
        public final int identifier;
        public final byte[] payload;
        Control(int command, int identifier, byte[] payload) {
            this.command = command; this.identifier = identifier; this.payload = payload;
        }
    }

    public static final class Auxiliary {
        public final int command;
        public final int token;
        public final byte[] payload;
        Auxiliary(int command, int token, byte[] payload) {
            this.command = command; this.token = token; this.payload = payload;
        }
    }

    public static byte[] control(int command, int identifier, byte[] payload) throws IOException {
        if (payload == null || payload.length > MAX_CONTROL - 16) throw new IOException("control payload too large");
        ByteArrayOutputStream out = new ByteArrayOutputStream(16 + payload.length);
        write32(out, command); write32(out, 16 + payload.length);
        write32(out, command ^ (16 + payload.length)); write32(out, identifier);
        out.write(payload);
        return out.toByteArray();
    }

    public static Control readControl(InputStream in) throws IOException {
        byte[] head = readFully(in, 16);
        int command = get32(head, 0), length = get32(head, 4);
        if (length < 16 || length > MAX_CONTROL || get32(head, 8) != (command ^ length)) {
            throw new IOException("invalid control header");
        }
        return new Control(command, get32(head, 12), readFully(in, length - 16));
    }

    public static byte[] auxiliary(int command, int token, byte[] payload) throws IOException {
        if (payload == null || payload.length > MAX_AUXILIARY) throw new IOException("aux payload too large");
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + payload.length);
        write16(out, command); write16(out, payload.length); write32(out, token); out.write(payload);
        return out.toByteArray();
    }

    public static Auxiliary readAuxiliary(InputStream in) throws IOException {
        byte[] head = readFully(in, 8);
        int length = get16(head, 2);
        if (length > MAX_AUXILIARY) throw new IOException("aux payload too large");
        return new Auxiliary(get16(head, 0), get32(head, 4), readFully(in, length));
    }

    public static byte[] h264(byte[] accessUnit, boolean includePrefix) throws IOException {
        if (accessUnit == null || accessUnit.length <= 4 || accessUnit.length > MAX_FRAME ||
                accessUnit[0] != 0 || accessUnit[1] != 0) {
            throw new IOException("invalid Annex B access unit");
        }
        boolean threeByte = accessUnit[2] == 1;
        if (!threeByte && (accessUnit[2] != 0 || accessUnit[3] != 1)) throw new IOException("invalid Annex B start code");
        int size = accessUnit.length + (threeByte ? 1 : 0);
        ByteArrayOutputStream out = new ByteArrayOutputStream(size + 12);
        if (includePrefix) out.write(new byte[8]);
        write32(out, size);
        if (threeByte) out.write(0);
        out.write(accessUnit);
        return out.toByteArray();
    }

    public static byte[] readFully(InputStream in, int size) throws IOException {
        if (size < 0 || size > MAX_FRAME) throw new IOException("invalid read size");
        byte[] data = new byte[size]; int offset = 0;
        while (offset < size) {
            int count = in.read(data, offset, size - offset);
            if (count < 0) throw new EOFException("packet truncated (" + offset + "/" + size + " bytes)");
            if (count == 0) continue;
            offset += count;
        }
        return data;
    }

    public static int get16(byte[] data, int offset) {
        return (data[offset] & 255) | ((data[offset + 1] & 255) << 8);
    }

    public static int get32(byte[] data, int offset) {
        return get16(data, offset) | (get16(data, offset + 2) << 16);
    }

    public static void write16(ByteArrayOutputStream out, int value) {
        out.write(value & 255); out.write((value >>> 8) & 255);
    }

    public static void write32(ByteArrayOutputStream out, int value) {
        write16(out, value); write16(out, value >>> 16);
    }
}
