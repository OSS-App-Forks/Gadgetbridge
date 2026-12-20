/*  Copyright (C) 2026 Gadgetbridge contributors

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.lifesense;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.model.NotificationType;

/**
 * Encoding for the ANCS-like notification service (0xFCC0) of Lifesense watches.
 * <p>
 * Notifications are sent in two steps: the phone writes the title to FCC6, then the watch
 * requests the body on FCC7 with command 0xA1, which the phone answers with 0xC1 packets.
 * Messages are split into writes of at most 20 bytes, see {@link #wrap(byte[])}.
 */
public final class LifesenseAncsCodec {
    public static final int WATCH_CMD_CALL_STATUS = 0x01;
    public static final int WATCH_CMD_MESSAGE_STATUS = 0x04;
    public static final int WATCH_CMD_CALL_CONTROL = 0xa0;
    public static final int WATCH_CMD_CONTENT_REQUEST = 0xa1;

    public static final int CALL_CONTROL_ANSWER = 1;
    public static final int CALL_CONTROL_MUTE = 2;

    public static final int ATTRIBUTE_TITLE = 2;
    public static final int ATTRIBUTE_CONTENT = 3;

    private static final int MESSAGE_TYPE_SOCIAL = 4;
    private static final int MAX_TITLE_LENGTH = 240;
    private static final int MAX_CALLER_LENGTH = 249;
    /** The official app uses 256, but the total length of a wrapped message only has one byte. */
    private static final int MAX_CONTENT_PART = 200;
    private static final int WRITE_SIZE = 20;

    /** Sent when a call was answered, rejected or ended. */
    public static final byte[] CALL_END = new byte[]{0x01, 0x04, 0x01, 0x02, 0x00, 0x03};

    // App ids, from LSAppCategory in the official SDK
    private static final int APP_SMS = 0;
    private static final int APP_WECHAT = 1;
    private static final int APP_QQ = 2;
    private static final int APP_FACEBOOK = 7;
    private static final int APP_TWITTER = 8;
    private static final int APP_LINE = 9;
    private static final int APP_GMAIL = 10;
    private static final int APP_WHATSAPP = 11;
    private static final int APP_INSTAGRAM = 12;
    private static final int APP_GOOGLE_MAPS = 14;
    private static final int APP_LINKEDIN = 16;
    private static final int APP_MESSENGER = 17;
    private static final int APP_VK = 21;
    private static final int APP_YOUTUBE = 22;
    private static final int APP_SKYPE = 25;
    private static final int APP_TELEGRAM = 26;
    private static final int APP_VIBER = 28;
    private static final int APP_OUTLOOK = 30;
    private static final int APP_CALENDAR = 31;
    private static final int APP_SNAPCHAT = 32;
    private static final int APP_KAKAO = 0xfffe;
    private static final int APP_OTHER = 0xfff2;

    private LifesenseAncsCodec() {
    }

    public static int appId(final NotificationType type) {
        if (type == null) {
            return APP_OTHER;
        }
        switch (type) {
            case GENERIC_SMS:
            case GOOGLE_MESSENGER:
                return APP_SMS;
            case WECHAT:
                return APP_WECHAT;
            case QQ:
                return APP_QQ;
            case FACEBOOK:
                return APP_FACEBOOK;
            case TWITTER:
                return APP_TWITTER;
            case LINE:
                return APP_LINE;
            case GMAIL:
            case GENERIC_EMAIL:
                return APP_GMAIL;
            case WHATSAPP:
                return APP_WHATSAPP;
            case INSTAGRAM:
                return APP_INSTAGRAM;
            case GOOGLE_MAPS:
            case GENERIC_NAVIGATION:
                return APP_GOOGLE_MAPS;
            case LINKEDIN:
                return APP_LINKEDIN;
            case FACEBOOK_MESSENGER:
                return APP_MESSENGER;
            case VK:
                return APP_VK;
            case YOUTUBE:
                return APP_YOUTUBE;
            case SKYPE:
                return APP_SKYPE;
            case TELEGRAM:
                return APP_TELEGRAM;
            case VIBER:
                return APP_VIBER;
            case OUTLOOK:
                return APP_OUTLOOK;
            case GENERIC_CALENDAR:
            case BUSINESS_CALENDAR:
                return APP_CALENDAR;
            case SNAPCHAT:
                return APP_SNAPCHAT;
            case KAKAO_TALK:
                return APP_KAKAO;
            default:
                return APP_OTHER;
        }
    }

    /** {@code [04][00 = added][appId:2][00][msgId:4][titleLen:2][title][sum16]} */
    public static byte[] encodeMessageTitle(final int appId, final int msgId, final String title) {
        final byte[] titleBytes = truncateUtf8(title, MAX_TITLE_LENGTH);
        final ByteBuffer buf = ByteBuffer.allocate(titleBytes.length + 13);
        buf.put((byte) MESSAGE_TYPE_SOCIAL);
        buf.put((byte) 0x00); // category: added
        buf.putShort((short) appId);
        buf.put((byte) 0x00); // count
        buf.putInt(msgId);
        buf.putShort((short) titleBytes.length);
        buf.put(titleBytes);
        return withSum16(buf);
    }

    /** {@code [C1][type][msgId:4][partCount][partIdx][attribute][partLen:2][content][sum16]}, one per part */
    public static List<byte[]> encodeMessageContent(final int type, final int msgId, final int attribute,
                                                    final String content, final int maxLength) {
        final byte[] contentBytes = truncateUtf8(content, maxLength);
        final List<byte[]> parts = new ArrayList<>();
        final int partCount = Math.max(1, (contentBytes.length + MAX_CONTENT_PART - 1) / MAX_CONTENT_PART);
        for (int i = 0; i < partCount; i++) {
            final int start = i * MAX_CONTENT_PART;
            final int end = Math.min(contentBytes.length, start + MAX_CONTENT_PART);
            final ByteBuffer buf = ByteBuffer.allocate(end - start + 13);
            buf.put((byte) 0xc1);
            buf.put((byte) type);
            buf.putInt(msgId);
            buf.put((byte) partCount);
            buf.put((byte) (i + 1));
            buf.put((byte) attribute);
            buf.putShort((short) (end - start));
            buf.put(contentBytes, start, end - start);
            parts.add(withSum16(buf));
        }
        return parts;
    }

    /**
     * Incoming call: {@code [len][01 00][name][sum16]}, split into 19 byte pieces prefixed with
     * a 1-based index. This does not use {@link #wrap(byte[])}.
     */
    public static List<byte[]> encodeIncomingCall(final String name) {
        final byte[] nameBytes = truncateUtf8(name, MAX_CALLER_LENGTH);
        final ByteBuffer body = ByteBuffer.allocate(nameBytes.length + 2);
        body.put((byte) 0x01);
        body.put((byte) 0x00);
        body.put(nameBytes);
        final int sum = sum16(body.array());
        final ByteBuffer blob = ByteBuffer.allocate(body.capacity() + 3);
        blob.put((byte) (nameBytes.length + 4));
        blob.put(body.array());
        blob.putShort((short) sum);

        final byte[] bytes = blob.array();
        final List<byte[]> writes = new ArrayList<>();
        for (int pos = 0, idx = 1; pos < bytes.length; pos += WRITE_SIZE - 1, idx++) {
            final int len = Math.min(WRITE_SIZE - 1, bytes.length - pos);
            final byte[] write = new byte[len + 1];
            write[0] = (byte) idx;
            System.arraycopy(bytes, pos, write, 1, len);
            writes.add(write);
        }
        return writes;
    }

    /** Ack for a call control command from the watch: {@code [01][05][C0][category][01][sum16]} */
    public static byte[] encodeCallControlAck(final int category) {
        final byte[] payload = new byte[]{(byte) 0xc0, (byte) category, 0x01};
        final int sum = sum16(payload);
        return new byte[]{0x01, 0x05, payload[0], payload[1], payload[2], (byte) (sum >> 8), (byte) sum};
    }

    /**
     * Splits a message into writes: {@code [01][totalLen][first 18 bytes]}, then
     * {@code [idx][next 19 bytes]}, with the last write zero-padded.
     */
    public static List<byte[]> wrap(final byte[] message) {
        final List<byte[]> writes = new ArrayList<>();
        if (message.length <= WRITE_SIZE - 2) {
            final byte[] write = new byte[message.length + 2];
            write[0] = 0x01;
            write[1] = (byte) message.length;
            System.arraycopy(message, 0, write, 2, message.length);
            writes.add(write);
            return writes;
        }
        byte[] write = new byte[WRITE_SIZE];
        write[0] = 0x01;
        write[1] = (byte) message.length;
        System.arraycopy(message, 0, write, 2, WRITE_SIZE - 2);
        writes.add(write);
        int idx = 2;
        for (int pos = WRITE_SIZE - 2; pos < message.length; pos += WRITE_SIZE - 1, idx++) {
            write = new byte[WRITE_SIZE];
            write[0] = (byte) idx;
            System.arraycopy(message, pos, write, 1, Math.min(WRITE_SIZE - 1, message.length - pos));
            writes.add(write);
        }
        return writes;
    }

    static int sum16(final byte[] bytes) {
        int sum = 0;
        for (final byte b : bytes) {
            sum += b & 0xff;
        }
        return sum & 0xffff;
    }

    private static byte[] withSum16(final ByteBuffer buf) {
        final byte[] body = Arrays.copyOf(buf.array(), buf.position());
        buf.putShort((short) sum16(body));
        return buf.array();
    }

    /** Truncates to at most maxBytes of UTF-8, without cutting a character in half. */
    static byte[] truncateUtf8(final String s, final int maxBytes) {
        if (s == null) {
            return new byte[0];
        }
        final byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return bytes;
        }
        int end = maxBytes;
        while (end > 0 && (bytes[end] & 0xc0) == 0x80) {
            end--;
        }
        return Arrays.copyOf(bytes, end);
    }
}
