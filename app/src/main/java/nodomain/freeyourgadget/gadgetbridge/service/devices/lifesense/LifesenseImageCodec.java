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

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/**
 * Image messages of the ANCS-like notification service (0xFCC0). The watch shows some texts, like
 * the city of the weather, only as images: the phone renders the text to a monochrome bitmap and
 * sends a summary on FCC9, the watch acks on FCCA, then the phone sends the image content on FCC9.
 */
public final class LifesenseImageCodec {
    public static final int IMAGE_CMD_WEATHER = 3;

    private static final int APP_WEATHER = 3;
    private static final int COLOR_MONOCHROME = 1;
    private static final int ALGORITHM_QUICKLZ = 1;
    private static final int MIN_WRITE_SIZE = 20;

    // PictureSize.WeatherInfo of the official app
    private static final int WEATHER_MAX_WIDTH = 320;
    private static final int WEATHER_HEIGHT = 32;
    private static final int WEATHER_TEXT_SIZE = 28;

    /** A rendered image: dimensions and the compressed monochrome bitmap. */
    public static class Image {
        public final int width;
        public final int height;
        public final byte[] data;

        Image(final int width, final int height, final byte[] data) {
            this.width = width;
            this.height = height;
            this.data = data;
        }
    }

    private LifesenseImageCodec() {
    }

    /** Renders the text like the official app does for the weather city: centered, black on white, no anti-aliasing. */
    @Nullable
    public static Image renderWeatherText(final String text) {
        final TextPaint paint = new TextPaint();
        paint.setTextSize(WEATHER_TEXT_SIZE);
        paint.setAntiAlias(false);
        paint.setFilterBitmap(false);
        paint.setColor(Color.BLACK);
        final int width = Math.min(WEATHER_MAX_WIDTH, (int) Math.ceil(paint.measureText(text)));
        if (width <= 0) {
            return null;
        }
        final StaticLayout layout = new StaticLayout(text, paint, width, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
        final int height = Math.min(layout.getHeight(), WEATHER_HEIGHT);
        final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        layout.draw(canvas);

        final int paddedWidth = ((width + 31) / 32) * 32;
        final int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        bitmap.recycle();
        return new Image(paddedWidth, height, LifesenseQuickLz.compress(packMonochrome(pixels, width, height, paddedWidth)));
    }

    /** 1 bit per pixel, MSB first, rows padded to the padded width, non-white pixels are set. */
    static byte[] packMonochrome(final int[] pixels, final int width, final int height, final int paddedWidth) {
        final byte[] packed = new byte[paddedWidth * height / 8];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (Color.red(pixels[y * width + x]) < 255) {
                    final int bit = y * paddedWidth + x;
                    packed[bit / 8] |= (byte) (0x80 >> (bit % 8));
                }
            }
        }
        return packed;
    }

    /**
     * {@code [imgCmd][01][category][width:2][height:2][color][algorithm][hh][mm][appId:2][00 x8][length:2][00 01][sum16]}
     */
    public static byte[] encodeWeatherSummary(final Image image) {
        final Calendar now = Calendar.getInstance();
        return encodeWeatherSummary(image, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
    }

    static byte[] encodeWeatherSummary(final Image image, final int hour, final int minute) {
        // exactly 27 bytes, the watch drops the connection on trailing bytes
        final ByteBuffer buf = ByteBuffer.allocate(27);
        buf.put((byte) IMAGE_CMD_WEATHER);
        buf.put((byte) 0x01);
        buf.put((byte) 0x00); // category: added
        buf.putShort((short) image.width);
        buf.putShort((short) image.height);
        buf.put((byte) COLOR_MONOCHROME);
        buf.put((byte) ALGORITHM_QUICKLZ);
        buf.put((byte) hour);
        buf.put((byte) minute);
        buf.putShort((short) APP_WEATHER);
        buf.put(new byte[8]);
        buf.putShort((short) image.data.length);
        buf.putShort((short) 1);
        buf.putShort((short) LifesenseAncsCodec.sum16(Arrays.copyOf(buf.array(), buf.position())));
        return buf.array();
    }

    /** {@code [imgCmd][02][length:2][00 00][data][sum16]} */
    public static byte[] encodeContent(final int imageCmd, final Image image) {
        final ByteBuffer buf = ByteBuffer.allocate(image.data.length + 8);
        buf.put((byte) imageCmd);
        buf.put((byte) 0x02);
        buf.putShort((short) image.data.length);
        buf.putShort((short) 0);
        buf.put(image.data);
        buf.putShort((short) LifesenseAncsCodec.sum16(Arrays.copyOf(buf.array(), buf.position())));
        return buf.array();
    }

    /**
     * Splits a message into writes of the given size: {@code [01][totalLen:2][data]}, then
     * {@code [idx][data]}, with the following writes zero-padded. The official app uses the
     * MTU - 3 as write size, at least 20.
     */
    public static List<byte[]> wrap(final byte[] message, final int requestedWriteSize) {
        final int writeSize = Math.max(MIN_WRITE_SIZE, requestedWriteSize);
        final List<byte[]> writes = new ArrayList<>();
        final int firstChunk = writeSize - 3;
        if (message.length <= firstChunk) {
            final ByteBuffer buf = ByteBuffer.allocate(message.length + 3);
            buf.put((byte) 0x01);
            buf.putShort((short) message.length);
            buf.put(message);
            writes.add(buf.array());
            return writes;
        }
        final ByteBuffer first = ByteBuffer.allocate(writeSize);
        first.put((byte) 0x01);
        first.putShort((short) message.length);
        first.put(message, 0, firstChunk);
        writes.add(first.array());
        int idx = 2;
        for (int pos = firstChunk; pos < message.length; pos += writeSize - 1, idx++) {
            final byte[] write = new byte[writeSize];
            write[0] = (byte) idx;
            System.arraycopy(message, pos, write, 1, Math.min(writeSize - 1, message.length - pos));
            writes.add(write);
        }
        return writes;
    }
}
