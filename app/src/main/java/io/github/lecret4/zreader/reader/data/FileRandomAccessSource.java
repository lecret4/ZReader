package io.github.lecret4.zreader.reader.data;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * 基于标准 Java File 的本地文件随机访问数据源实现
 */
public class FileRandomAccessSource implements RandomAccessSource {

    private final RandomAccessFile raf;
    private final long length;

    public FileRandomAccessSource(File file) throws IOException {
        if (file == null || !file.exists()) {
            android.content.Context ctx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            String msg = (ctx != null)
                    ? ctx.getString(io.github.lecret4.zreader.R.string.reader_err_file_not_found, String.valueOf(file))
                    : ("File does not exist: " + file);
            throw new IOException(msg);
        }
        this.raf = new RandomAccessFile(file, "r");
        this.length = raf.length();
    }

    @Override
    public long length() throws IOException {
        return length;
    }

    @Override
    public void seek(long pos) throws IOException {
        raf.seek(Math.max(0, Math.min(length, pos)));
    }

    @Override
    public long getPosition() throws IOException {
        return raf.getFilePointer();
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        return raf.read(b, off, len);
    }

    @Override
    public int read(byte[] b) throws IOException {
        return raf.read(b);
    }

    @Override
    public int read() throws IOException {
        return raf.read();
    }

    @Override
    public void close() throws IOException {
        raf.close();
    }
}
