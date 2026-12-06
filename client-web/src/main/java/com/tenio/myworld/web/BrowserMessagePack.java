package com.tenio.myworld.web;

import com.tenio.client.data.DataMap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Portable MessagePack subset for the demo's flat maps and scalar values. */
final class BrowserMessagePack {

    byte[] encode(DataMap message) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            if (message.size() > 15) {
                throw new IOException("Too many fields");
            }
            output.writeByte(0x80 | message.size());
            for (String key : message.getKeys()) {
                writeString(output, key);
                Object field = message.get(key);
                if (field instanceof String text) {
                    writeString(output, text);
                } else if (field instanceof Boolean flag) {
                    output.writeByte(flag ? 0xc3 : 0xc2);
                } else if (field instanceof Number number) {
                    output.writeByte(0xd2);
                    output.writeInt(number.intValue());
                } else {
                    throw new IOException("Unsupported world message field");
                }
            }
        }
        return bytes.toByteArray();
    }

    DataMap decode(byte[] payload) throws IOException {
        try (var input = new DataInputStream(new ByteArrayInputStream(payload))) {
            int header = input.readUnsignedByte();
            if ((header & 0xf0) != 0x80) {
                throw new IOException("Expected a flat MessagePack map");
            }
            var result = new DataMap();
            for (int field = 0; field < (header & 0x0f); field++) {
                String key = readString(input, input.readUnsignedByte());
                result.put(key, readField(input));
            }
            if (input.available() != 0) {
                throw new IOException("Trailing MessagePack data");
            }
            return result;
        }
    }

    private static Object readField(DataInputStream input) throws IOException {
        int tag = input.readUnsignedByte();
        if (tag <= 0x7f) {
            return tag;
        }
        if (tag >= 0xe0) {
            return (int) (byte) tag;
        }
        if ((tag & 0xe0) == 0xa0 || tag == 0xd9 || tag == 0xda) {
            return readString(input, tag);
        }
        return switch (tag) {
            case 0xc2 -> false;
            case 0xc3 -> true;
            case 0xca -> input.readFloat();
            case 0xcb -> input.readDouble();
            case 0xcc -> input.readUnsignedByte();
            case 0xcd -> input.readUnsignedShort();
            case 0xce, 0xd2 -> input.readInt();
            case 0xd0 -> input.readByte();
            case 0xd1 -> input.readShort();
            default -> throw new IOException("Unsupported world MessagePack tag " + tag);
        };
    }

    private static void writeString(DataOutputStream output, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 31) {
            output.writeByte(0xa0 | bytes.length);
        } else if (bytes.length <= 255) {
            output.writeByte(0xd9);
            output.writeByte(bytes.length);
        } else {
            throw new IOException("World request string is too long");
        }
        output.write(bytes);
    }

    private static String readString(DataInputStream input, int tag) throws IOException {
        int length;
        if ((tag & 0xe0) == 0xa0) {
            length = tag & 0x1f;
        } else if (tag == 0xd9) {
            length = input.readUnsignedByte();
        } else if (tag == 0xda) {
            length = input.readUnsignedShort();
        } else {
            throw new IOException("Expected a MessagePack string");
        }
        if (length > input.available() || length > 4096) {
            throw new IOException("Invalid world message string length");
        }
        byte[] text = new byte[length];
        input.readFully(text);
        return new String(text, StandardCharsets.UTF_8);
    }
}
