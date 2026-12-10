package io.github.lecret4.zreader.reader.data;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * 针对 Android SAF content:// 虚拟 Uri 的随机只读数据源实现
 */
public class SafRandomAccessSource implements RandomAccessSource {

    private final ParcelFileDescriptor pfd;
    private final FileInputStream fis;
    private final FileChannel channel;
    private final long length;

    public SafRandomAccessSource(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        this.pfd = resolver.openFileDescriptor(uri, "r");
        if (this.pfd == null) {
            String msg = (context != null)
                    ? context.getString(io.github.lecret4.zreader.R.string.reader_err_saf_open_failed, String.valueOf(uri))
                    : ("Failed to open SAF file descriptor: " + uri);
            throw new IOException(msg);
        }
        this.fis = new FileInputStream(pfd.getFileDescriptor());
        this.channel = fis.getChannel();
        this.length = channel.size();
    }

    public SafRandomAccessSource(ParcelFileDescriptor pfd) throws IOException {
        if (pfd == null) {
            Context appCtx = io.github.lecret4.zreader.util.AppServices.getLocalizedAppContext();
            String msg = (appCtx != null)
                    ? appCtx.getString(io.github.lecret4.zreader.R.string.reader_err_pfd_null)
                    : "ParcelFileDescriptor must not be null";
            throw new IOException(msg);
        }
        this.pfd = pfd;
        this.fis = new FileInputStream(pfd.getFileDescriptor());
        this.channel = fis.getChannel();
        this.length = channel.size();
    }

    @Override
    public long length() throws IOException {
        return length;
    }

    @Override
    public void seek(long pos) throws IOException {
        channel.position(Math.max(0, Math.min(length, pos)));
    }

    @Override
    public long getPosition() throws IOException {
        return channel.position();
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(b, off, len);
        return channel.read(buffer);
    }

    @Override
    public int read(byte[] b) throws IOException {
        return read(b, 0, b.length);
    }

    @Override
    public int read() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(1);
        int read = channel.read(buffer);
        if (read <= 0) return -1;
        buffer.flip();
        return buffer.get() & 0xFF;
    }

    @Override
    public void close() throws IOException {
        try {
            channel.close();
        } finally {
            try {
                fis.close();
            } finally {
                pfd.close();
            }
        }
    }
}
