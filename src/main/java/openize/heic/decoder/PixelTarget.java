/*
 * Openize.HEIC
 * Copyright (c) 2024-2026 Openize Pty Ltd.
 *
 * This file is part of Openize.HEIC.
 *
 * Openize.HEIC is available under Openize license, which is
 * available along with Openize.HEIC sources.
 */

package openize.heic.decoder;

/**
 * View of a caller's output array. Coordinates are local to the source frame,
 * while the origin and signed strides are measured in destination pixels.
 */
final class PixelTarget
{
    final int left, top, right, bottom;
    final int stepX;
    private final int origin, stepY;
    private final PixelFormat format;
    private final byte[] bytes;
    private final int[] ints;
    private final boolean alpha;

    PixelTarget(Rectangle bounds, PixelFormat format, byte[] bytes, int[] ints)
    {
        this(bounds.getLeft(), bounds.getTop(), bounds.getRight(), bounds.getBottom(),
                0, 1, bounds.getWidth(), format, bytes, ints, false);
    }

    private PixelTarget(int left, int top, int right, int bottom, int origin, int stepX, int stepY,
                        PixelFormat format, byte[] bytes, int[] ints, boolean alpha)
    {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.origin = origin;
        this.stepX = stepX;
        this.stepY = stepY;
        this.format = format;
        this.bytes = bytes;
        this.ints = ints;
        this.alpha = alpha;
    }

    boolean isEmpty()
    {
        return left >= right || top >= bottom;
    }

    int rowStart(int y)
    {
        return origin + (y - top) * stepY;
    }

    PixelTarget region(int x, int y, int width, int height)
    {
        int x0 = Math.max(left, x);
        int y0 = Math.max(top, y);
        int x1 = Math.min(right, Math.addExact(x, width));
        int y1 = Math.min(bottom, Math.addExact(y, height));
        int start = rowStart(y0) + (x0 - left) * stepX;
        return new PixelTarget(x0 - x, y0 - y, x1 - x, y1 - y, start, stepX, stepY,
                format, bytes, ints, alpha);
    }

    PixelTarget orient(int width, int height, int rotation, int mirror)
    {
        if (rotation == 0 && mirror == 0)
            return this;

        // Map the visible rectangle back to source coordinates before decoding.
        boolean flipX = (rotation == 2 || rotation == 3) ^ (mirror == 2);
        boolean flipY = (rotation == 1 || rotation == 2) ^ (mirror == 1);
        int start = origin;
        if (flipX)
            start += (right - left - 1) * stepX;
        if (flipY)
            start += (bottom - top - 1) * stepY;

        int x0 = flipX ? width - right : left;
        int x1 = flipX ? width - left : right;
        int y0 = flipY ? height - bottom : top;
        int y1 = flipY ? height - top : bottom;
        int dx = flipX ? -stepX : stepX;
        int dy = flipY ? -stepY : stepY;
        if ((rotation & 1) != 0)
            return new PixelTarget(y0, x0, y1, x1, start, dy, dx, format, bytes, ints, alpha);
        return new PixelTarget(x0, y0, x1, y1, start, dx, dy, format, bytes, ints, alpha);
    }

    boolean needsAlpha()
    {
        // The int[] API keeps the fourth channel even for Rgb24.
        return !alpha && (ints != null || format != PixelFormat.Rgb24);
    }

    PixelTarget alphaOnly()
    {
        return new PixelTarget(left, top, right, bottom, origin, stepX, stepY, format, bytes, ints, true);
    }

    void fillBlack()
    {
        for (int y = top; y < bottom; y++)
        {
            int index = rowStart(y);
            for (int x = left; x < right; x++, index += stepX)
                write(index, 0, 0, 0);
        }
    }

    void write(int index, int r, int g, int b)
    {
        if (alpha)
        {
            if (bytes != null)
                bytes[index * 4 + (format == PixelFormat.Argb32 ? 0 : 3)] = (byte) r;
            else if (format == PixelFormat.Argb32)
                ints[index] = (ints[index] & 0x00FFFFFF) | (r << 24);
            else
                ints[index] = (ints[index] & 0xFFFFFF00) | r;
            return;
        }

        if (format == PixelFormat.Bgra32)
        {
            int tmp = r;
            r = b;
            b = tmp;
        }
        if (ints != null)
        {
            int rgb = (r << 16) | (g << 8) | b;
            ints[index] = format == PixelFormat.Argb32 ? 0xFF000000 | rgb : (rgb << 8) | 255;
            return;
        }

        int offset = index * (format == PixelFormat.Rgb24 ? 3 : 4);
        if (format == PixelFormat.Argb32)
            bytes[offset++] = (byte) 255;
        bytes[offset++] = (byte) r;
        bytes[offset++] = (byte) g;
        bytes[offset++] = (byte) b;
        if (format == PixelFormat.Rgba32 || format == PixelFormat.Bgra32)
            bytes[offset] = (byte) 255;
    }
}
