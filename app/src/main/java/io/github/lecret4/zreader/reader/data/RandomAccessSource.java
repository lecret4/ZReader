package io.github.lecret4.zreader.reader.data;

import java.io.Closeable;
import java.io.IOException;

/**
 * 随机只读数据源统一接口 (RandomAccessSource)
 */
public interface RandomAccessSource extends Closeable {

    long length() throws IOException;

    void seek(long pos) throws IOException;

    long getPosition() throws IOException;

    int read(byte[] b, int off, int len) throws IOException;

    int read(byte[] b) throws IOException;

    int read() throws IOException;

    default byte[] readRange(long start, long end) throws IOException {
        long currentLen = length();
        if (start < 0 || start > currentLen || end < start) {
            throw new IllegalArgumentException("Invalid range: [" + start + ", " + end + "], length: " + currentLen);
        }
        long actualEnd = Math.min(end, currentLen);
        int readSize = (int) (actualEnd - start);
        byte[] buffer = new byte[readSize];
        seek(start);
        int totalRead = 0;
        while (totalRead < readSize) {
            int read = read(buffer, totalRead, readSize - totalRead);
            if (read == -1) break;
            totalRead += read;
        }
        if (totalRead < readSize) {
            byte[] trimmed = new byte[totalRead];
            System.arraycopy(buffer, 0, trimmed, 0, totalRead);
            return trimmed;
        }
        return buffer;
    }
}
