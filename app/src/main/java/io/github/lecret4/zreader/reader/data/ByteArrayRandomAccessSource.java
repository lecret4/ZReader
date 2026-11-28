package io.github.lecret4.zreader.reader.data;

import java.io.IOException;

/**
 * 内存字节数组随机访问数据源实现
 */
public class ByteArrayRandomAccessSource implements RandomAccessSource {

    private final byte[] data;
    private long position = 0;

    public ByteArrayRandomAccessSource(byte[] data) {
        this.data = (data != null) ? data : new byte[0];
    }

    public ByteArrayRandomAccessSource(String text, java.nio.charset.Charset charset) {
        this(text != null ? text.getBytes(charset != null ? charset : java.nio.charset.StandardCharsets.UTF_8) : new byte[0]);
    }

    @Override
    public long length() throws IOException {
        return data.length;
    }

    @Override
    public void seek(long pos) throws IOException {
        this.position = Math.max(0, Math.min(data.length, pos));
    }

    @Override
    public long getPosition() throws IOException {
        return position;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (position >= data.length) return -1;
        int available = (int) (data.length - position);
        int toRead = Math.min(len, available);
        System.arraycopy(data, (int) position, b, off, toRead);
        position += toRead;
        return toRead;
    }

    @Override
    public int read(byte[] b) throws IOException {
        return read(b, 0, b.length);
    }

    @Override
    public int read() throws IOException {
        if (position >= data.length) return -1;
        return data[(int) position++] & 0xFF;
    }

    @Override
    public void close() throws IOException {
    }
}
