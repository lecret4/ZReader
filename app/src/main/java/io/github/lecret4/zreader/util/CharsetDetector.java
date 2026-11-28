package io.github.lecret4.zreader.util;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * 智能文本编码探测器
 * 针对中文长篇小说与同人文常见的编码进行自动嗅探（UTF-8, GBK / GB18030, UTF-16等），
 * 彻底解决在 Android 设备上打开中文 TXT 经常出现“锟斤拷”乱码的痛点。
 */
public class CharsetDetector {

    private static final int BUFFER_SAMPLE_SIZE = 64 * 1024; // 读取前 64KB 进行样本分析

    /**
     * 自动探测输入流的字符编码
     * 注意：传入的 InputStream 必须支持 mark/reset，或由本方法内部包装
     *
     * @param in 待检测的文件输入流
     * @return 探测出的 Charset，默认为 UTF-8 或 GB18030
     * @throws IOException 读取异常
     */
    public static Charset detectCharset(InputStream in) throws IOException {
        if (!in.markSupported()) {
            in = new BufferedInputStream(in, BUFFER_SAMPLE_SIZE + 1024);
        }

        in.mark(BUFFER_SAMPLE_SIZE + 1024);
        byte[] sample = new byte[BUFFER_SAMPLE_SIZE];
        int len = 0;
        int count;
        while (len < BUFFER_SAMPLE_SIZE && (count = in.read(sample, len, BUFFER_SAMPLE_SIZE - len)) != -1) {
            len += count;
        }
        in.reset();

        if (len <= 0) {
            return StandardCharsets.UTF_8;
        }

        // 1. 首先检查 BOM (Byte Order Mark)
        if (len >= 3 && (sample[0] & 0xFF) == 0xEF && (sample[1] & 0xFF) == 0xBB && (sample[2] & 0xFF) == 0xBF) {
            return StandardCharsets.UTF_8;
        } else if (len >= 2 && (sample[0] & 0xFF) == 0xFF && (sample[1] & 0xFF) == 0xFE) {
            return StandardCharsets.UTF_16LE;
        } else if (len >= 2 && (sample[0] & 0xFF) == 0xFE && (sample[1] & 0xFF) == 0xFF) {
            return StandardCharsets.UTF_16BE;
        }

        // 2. 无 BOM 时，读取样本数据检验是否为合法的 UTF-8 编码
        if (isValidUtf8(sample, len)) {
            return StandardCharsets.UTF_8;
        }

        // 3. UTF-8 校验失败，针对中文最常见的编码 GB18030（完全兼容 GBK 和 GB2312）进行回退
        try {
            return Charset.forName("GB18030");
        } catch (Exception e) {
            return Charset.forName("GBK");
        }
    }

    /**
     * 利用严格模式的 CharsetDecoder 校验字节数组是否符合 UTF-8 编码规范
     */
    private static boolean isValidUtf8(byte[] bytes, int length) {
        if (length <= 0) {
            return true;
        }

        int validLength = trimIncompleteUtf8Trailing(bytes, length);
        if (validLength <= 0) {
            return false;
        }

        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder();
        decoder.onMalformedInput(CodingErrorAction.REPORT);
        decoder.onUnmappableCharacter(CodingErrorAction.REPORT);

        try {
            decoder.decode(ByteBuffer.wrap(bytes, 0, validLength));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    /**
     * 过滤样本末尾因定长截断而可能残留的不完整 UTF-8 多字节序列（1~3 字节）
     */
    private static int trimIncompleteUtf8Trailing(byte[] bytes, int length) {
        for (int i = 1; i <= 4 && i <= length; i++) {
            int ub = bytes[length - i] & 0xFF;
            if ((ub & 0x80) == 0) {
                // 单字节 ASCII (0xxxxxxx)，字符边界完整
                break;
            }
            if ((ub & 0xC0) == 0xC0) {
                // 多字节起始字节 (11xxxxxx)
                int expectedLen;
                if ((ub & 0xE0) == 0xC0) {
                    expectedLen = 2; // 110xxxxx
                } else if ((ub & 0xF0) == 0xE0) {
                    expectedLen = 3; // 1110xxxx
                } else if ((ub & 0xF8) == 0xF0) {
                    expectedLen = 4; // 11110xxx
                } else {
                    // 非法起始字节，交由解码器验证报错
                    break;
                }
                if (i < expectedLen) {
                    // 样本在多字节序列中间截断，排除该末尾不完整序列
                    return length - i;
                }
                // i == expectedLen，该多字节字符完整
                break;
            }
            // (ub & 0xC0) == 0x80：延续字节 (10xxxxxx)，继续往前追溯其起始字节
        }
        return length;
    }
}
