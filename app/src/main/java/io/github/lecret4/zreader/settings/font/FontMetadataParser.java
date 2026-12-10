package io.github.lecret4.zreader.settings.font;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * 纯 Java SFNT (.ttf / .otf / .ttc) 字体文件头校验与名称解析器。
 * 仅按偏移按需读取表目录与 name 表，不在内存中加载整份字体文件。
 */
public final class FontMetadataParser {

    public static final class WeightAxisInfo {
        public static final WeightAxisInfo UNSUPPORTED = new WeightAxisInfo(false, 0f, 0f, 0f);

        public final boolean supported;
        public final float minWeight;
        public final float defaultWeight;
        public final float maxWeight;

        private WeightAxisInfo(boolean supported, float minWeight, float defaultWeight, float maxWeight) {
            this.supported = supported;
            this.minWeight = minWeight;
            this.defaultWeight = defaultWeight;
            this.maxWeight = maxWeight;
        }

        @NonNull
        public static WeightAxisInfo supported(float minWeight, float defaultWeight, float maxWeight) {
            return new WeightAxisInfo(true, minWeight, defaultWeight, maxWeight);
        }
    }

    public static final class ParseResult {
        public final boolean valid;
        @Nullable
        public final String extension;
        @Nullable
        public final String displayName;
        @NonNull
        public final WeightAxisInfo weightAxis;

        private ParseResult(boolean valid,
                            @Nullable String extension,
                            @Nullable String displayName,
                            @NonNull WeightAxisInfo weightAxis) {
            this.valid = valid;
            this.extension = extension;
            this.displayName = displayName;
            this.weightAxis = weightAxis;
        }

        @NonNull
        public static ParseResult invalid() {
            return new ParseResult(false, null, null, WeightAxisInfo.UNSUPPORTED);
        }

        @NonNull
        public static ParseResult valid(@NonNull String extension, @Nullable String displayName) {
            return new ParseResult(true, extension, displayName, WeightAxisInfo.UNSUPPORTED);
        }

        @NonNull
        public static ParseResult valid(@NonNull String extension,
                                        @Nullable String displayName,
                                        @NonNull WeightAxisInfo weightAxis) {
            return new ParseResult(true, extension, displayName, weightAxis);
        }
    }

    private interface RandomReader {
        long length() throws IOException;
        void seek(long pos) throws IOException;
        int readUnsignedByte() throws IOException;
        int readUnsignedShort() throws IOException;
        long readUnsignedInt() throws IOException;
        void readFully(byte[] dst) throws IOException;
    }

    private static final int TAG_TTF_1 = 0x00010000;
    private static final int TAG_TTF_TRUE = 0x74727565; // 'true'
    private static final int TAG_OTF_OTTO = 0x4F54544F; // 'OTTO'
    private static final int TAG_TTC_TTCF = 0x74746366; // 'ttcf'
    private static final int TAG_NAME = 0x6E616D65;     // 'name'
    private static final int TAG_FVAR = 0x66766172;     // 'fvar'
    private static final int TAG_AXIS_WGHT = 0x77676874; // 'wght'

    private FontMetadataParser() {
    }

    @NonNull
    public static ParseResult parse(@Nullable File file) {
        if (file == null || !file.exists() || !file.isFile() || file.length() < 12) {
            return ParseResult.invalid();
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            return parseReader(new RafReader(raf), true, true);
        } catch (IOException e) {
            return ParseResult.invalid();
        }
    }

    @NonNull
    public static WeightAxisInfo parseWeightAxis(@Nullable File file) {
        if (file == null || !file.exists() || !file.isFile() || file.length() < 12) {
            return WeightAxisInfo.UNSUPPORTED;
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            return parseReader(new RafReader(raf), false, true).weightAxis;
        } catch (IOException e) {
            return WeightAxisInfo.UNSUPPORTED;
        }
    }

    @NonNull
    public static ParseResult parse(@Nullable byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return ParseResult.invalid();
        }
        try {
            return parseReader(new ByteArrayReader(bytes), true, true);
        } catch (IOException e) {
            return ParseResult.invalid();
        }
    }

    /**
     * 基于文件头快速判断是否为合法字体及对应扩展名（支持流式前置校验）
     */
    @Nullable
    public static String detectExtensionFromHeader(@Nullable byte[] header12) {
        if (header12 == null || header12.length < 12) {
            return null;
        }
        int tag = readIntBE(header12, 0);
        if (tag == TAG_TTF_1 || tag == TAG_TTF_TRUE) {
            int numTables = readShortBE(header12, 4);
            return (numTables > 0 && numTables < 512) ? "ttf" : null;
        }
        if (tag == TAG_OTF_OTTO) {
            int numTables = readShortBE(header12, 4);
            return (numTables > 0 && numTables < 512) ? "otf" : null;
        }
        if (tag == TAG_TTC_TTCF) {
            long numFonts = ((long) readIntBE(header12, 8)) & 0xFFFFFFFFL;
            return (numFonts > 0 && numFonts < 256) ? "ttc" : null;
        }
        return null;
    }

    @NonNull
    public static String cleanDisplayNameFromFileName(@Nullable String fileName) {
        if (fileName == null) {
            return "";
        }
        String trimmed = fileName.trim();
        String cleaned = trimmed.replaceFirst("(?i)\\.(ttf|otf|ttc)$", "").trim();
        return cleaned.isEmpty() ? trimmed : cleaned;
    }

    @NonNull
    private static ParseResult parseReader(@NonNull RandomReader reader,
                                           boolean readNameTable,
                                           boolean readFvarTable) throws IOException {
        long totalLen = reader.length();
        if (totalLen < 12) {
            return ParseResult.invalid();
        }
        reader.seek(0);
        long firstTag = reader.readUnsignedInt();
        String ext;
        long sfntOffset = 0L;

        if (firstTag == (TAG_TTC_TTCF & 0xFFFFFFFFL)) {
            ext = "ttc";
            reader.readUnsignedInt(); // ttc version
            long numFonts = reader.readUnsignedInt();
            if (numFonts <= 0 || numFonts >= 256 || 16 > totalLen) {
                return ParseResult.invalid();
            }
            sfntOffset = reader.readUnsignedInt();
            if (sfntOffset < 12 || sfntOffset + 12 > totalLen) {
                return ParseResult.invalid();
            }
        } else {
            ext = mapSfntVersionToExt((int) firstTag);
            if (ext == null) {
                return ParseResult.invalid();
            }
        }

        reader.seek(sfntOffset);
        int sfntVersion = (int) reader.readUnsignedInt();
        String actualExt = mapSfntVersionToExt(sfntVersion);
        if (actualExt == null) {
            return ParseResult.invalid();
        }
        if (!"ttc".equals(ext)) {
            ext = actualExt;
        }

        int numTables = reader.readUnsignedShort();
        reader.readUnsignedShort(); // searchRange
        reader.readUnsignedShort(); // entrySelector
        reader.readUnsignedShort(); // rangeShift

        if (numTables <= 0 || numTables >= 512) {
            return ParseResult.invalid();
        }
        long tableDirEnd = sfntOffset + 12L + (long) numTables * 16L;
        if (tableDirEnd > totalLen) {
            return ParseResult.invalid();
        }

        long nameTableOffset = -1L;
        long nameTableLength = 0L;
        long fvarTableOffset = -1L;
        long fvarTableLength = 0L;
        for (int i = 0; i < numTables; i++) {
            int tag = (int) reader.readUnsignedInt();
            reader.readUnsignedInt(); // checksum
            long offset = reader.readUnsignedInt();
            long length = reader.readUnsignedInt();
            if (offset + length > totalLen) {
                return ParseResult.invalid();
            }
            if (tag == TAG_NAME) {
                nameTableOffset = offset;
                nameTableLength = length;
            } else if (tag == TAG_FVAR) {
                fvarTableOffset = offset;
                fvarTableLength = length;
            }
        }

        String displayName = null;
        if (readNameTable && nameTableOffset >= 0 && nameTableLength >= 6 && nameTableLength <= 4 * 1024 * 1024) {
            displayName = parseNameTable(reader, nameTableOffset, nameTableLength);
        }
        WeightAxisInfo weightAxis = WeightAxisInfo.UNSUPPORTED;
        if (readFvarTable && fvarTableOffset >= 0 && fvarTableLength >= 16 && fvarTableLength <= 4 * 1024 * 1024) {
            weightAxis = parseFvarWeightAxis(reader, fvarTableOffset, fvarTableLength);
        }
        return ParseResult.valid(ext, displayName, weightAxis);
    }

    @NonNull
    private static WeightAxisInfo parseFvarWeightAxis(@NonNull RandomReader reader,
                                                      long tableOffset,
                                                      long tableLength) throws IOException {
        reader.seek(tableOffset);
        int majorVersion = reader.readUnsignedShort();
        reader.readUnsignedShort(); // minorVersion
        int axesArrayOffset = reader.readUnsignedShort();
        reader.readUnsignedShort(); // reserved
        int axisCount = reader.readUnsignedShort();
        int axisSize = reader.readUnsignedShort();

        if (majorVersion != 1 || axesArrayOffset < 16 || axisSize < 20 || axisCount <= 0 || axisCount > 64) {
            return WeightAxisInfo.UNSUPPORTED;
        }
        long axesEnd = (long) axesArrayOffset + (long) axisCount * (long) axisSize;
        if (axesEnd > tableLength) {
            return WeightAxisInfo.UNSUPPORTED;
        }

        for (int i = 0; i < axisCount; i++) {
            long axisPos = tableOffset + (long) axesArrayOffset + (long) i * (long) axisSize;
            reader.seek(axisPos);
            int axisTag = (int) reader.readUnsignedInt();
            float minValue = ((int) reader.readUnsignedInt()) / 65536.0f;
            float defaultValue = ((int) reader.readUnsignedInt()) / 65536.0f;
            float maxValue = ((int) reader.readUnsignedInt()) / 65536.0f;
            if (axisTag == TAG_AXIS_WGHT) {
                if (minValue > maxValue || defaultValue < minValue || defaultValue > maxValue) {
                    return WeightAxisInfo.UNSUPPORTED;
                }
                return WeightAxisInfo.supported(minValue, defaultValue, maxValue);
            }
        }
        return WeightAxisInfo.UNSUPPORTED;
    }

    @Nullable
    private static String parseNameTable(@NonNull RandomReader reader, long tableOffset, long tableLength) throws IOException {
        reader.seek(tableOffset);
        int format = reader.readUnsignedShort();
        int count = reader.readUnsignedShort();
        int stringOffset = reader.readUnsignedShort();
        if (format > 1 || count <= 0 || 6L + (long) count * 12L > tableLength || stringOffset > tableLength) {
            return null;
        }

        String bestName = null;
        int bestScore = -1;

        for (int i = 0; i < count; i++) {
            long recPos = tableOffset + 6L + (long) i * 12L;
            reader.seek(recPos);
            int platformId = reader.readUnsignedShort();
            int encodingId = reader.readUnsignedShort();
            int languageId = reader.readUnsignedShort();
            int nameId = reader.readUnsignedShort();
            int length = reader.readUnsignedShort();
            int offset = reader.readUnsignedShort();

            if (nameId != 4 && nameId != 1 && nameId != 16) {
                continue;
            }
            if (length <= 0 || length > 512) {
                continue;
            }
            long strPos = (long) stringOffset + (long) offset;
            if (strPos + length > tableLength) {
                continue;
            }

            int score = scoreRecord(platformId, encodingId, languageId, nameId);
            if (score <= bestScore) {
                continue;
            }

            reader.seek(tableOffset + strPos);
            byte[] raw = new byte[length];
            reader.readFully(raw);
            String decoded = decodeNameString(platformId, encodingId, raw);
            if (decoded != null && !decoded.isEmpty()) {
                bestScore = score;
                bestName = decoded;
            }
        }
        return bestName;
    }

    private static int scoreRecord(int platformId, int encodingId, int languageId, int nameId) {
        int score = 0;
        if (platformId == 3 && (encodingId == 1 || encodingId == 10)) {
            score += 1000;
            if (languageId == 0x0804) {
                score += 300;
            } else if (languageId == 0x0404 || languageId == 0x0C04 || languageId == 0x1004) {
                score += 250;
            } else if (languageId == 0x0409) {
                score += 200;
            } else {
                score += 100;
            }
        } else if (platformId == 0) {
            score += 900;
        } else if (platformId == 1 && encodingId == 0) {
            score += 400;
            if (languageId == 0) {
                score += 50;
            }
        } else {
            return -1;
        }

        if (nameId == 4) {
            score += 30;
        } else if (nameId == 16) {
            score += 20;
        } else if (nameId == 1) {
            score += 10;
        }
        return score;
    }

    @Nullable
    private static String decodeNameString(int platformId, int encodingId, @NonNull byte[] raw) {
        String s;
        if (platformId == 3 || platformId == 0) {
            s = new String(raw, StandardCharsets.UTF_16BE);
        } else if (platformId == 1 && encodingId == 0) {
            s = new String(raw, StandardCharsets.ISO_8859_1);
        } else {
            return null;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    @Nullable
    private static String mapSfntVersionToExt(int version) {
        if (version == TAG_TTF_1 || version == TAG_TTF_TRUE) {
            return "ttf";
        }
        if (version == TAG_OTF_OTTO) {
            return "otf";
        }
        return null;
    }

    private static int readIntBE(@NonNull byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
                | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFF);
    }

    private static int readShortBE(@NonNull byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static final class RafReader implements RandomReader {
        private final RandomAccessFile raf;

        RafReader(RandomAccessFile raf) {
            this.raf = raf;
        }

        @Override
        public long length() throws IOException {
            return raf.length();
        }

        @Override
        public void seek(long pos) throws IOException {
            raf.seek(pos);
        }

        @Override
        public int readUnsignedByte() throws IOException {
            return raf.readUnsignedByte();
        }

        @Override
        public int readUnsignedShort() throws IOException {
            return raf.readUnsignedShort();
        }

        @Override
        public long readUnsignedInt() throws IOException {
            return ((long) raf.readInt()) & 0xFFFFFFFFL;
        }

        @Override
        public void readFully(byte[] dst) throws IOException {
            raf.readFully(dst);
        }
    }

    private static final class ByteArrayReader implements RandomReader {
        private final byte[] data;
        private int pos = 0;

        ByteArrayReader(byte[] data) {
            this.data = data;
        }

        @Override
        public long length() {
            return data.length;
        }

        @Override
        public void seek(long pos) throws IOException {
            if (pos < 0 || pos > data.length) {
                throw new EOFException();
            }
            this.pos = (int) pos;
        }

        @Override
        public int readUnsignedByte() throws IOException {
            if (pos >= data.length) throw new EOFException();
            return data[pos++] & 0xFF;
        }

        @Override
        public int readUnsignedShort() throws IOException {
            if (pos + 2 > data.length) throw new EOFException();
            int v = ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
            pos += 2;
            return v;
        }

        @Override
        public long readUnsignedInt() throws IOException {
            if (pos + 4 > data.length) throw new EOFException();
            long v = (((long) (data[pos] & 0xFF)) << 24)
                    | (((long) (data[pos + 1] & 0xFF)) << 16)
                    | (((long) (data[pos + 2] & 0xFF)) << 8)
                    | ((long) (data[pos + 3] & 0xFF));
            pos += 4;
            return v;
        }

        @Override
        public void readFully(byte[] dst) throws IOException {
            if (pos + dst.length > data.length) throw new EOFException();
            System.arraycopy(data, pos, dst, 0, dst.length);
            pos += dst.length;
        }
    }
}
