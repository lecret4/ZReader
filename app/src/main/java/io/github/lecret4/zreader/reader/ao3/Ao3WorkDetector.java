package io.github.lecret4.zreader.reader.ao3;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.shelf.ShelfManager;
import io.github.lecret4.zreader.shelf.model.FootprintBook;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.shelf.model.ShelfBook;
import io.github.lecret4.zreader.util.Ao3Utils;

import java.io.File;

/**
 * AO3 作品检测器 (Ao3WorkDetector)
 * 采用严谨的三级漏斗判定体系，将非 AO3 作品误判率降至近零：
 * 1. 扩展名校验：Document.fileType 是否为 .html 或 .htm
 * 2. 特征快速匹配：采样首部 32KB，匹配 archiveofourown.org / Archive of Our Own 域名品牌与模板标记
 * 3. 试着建立 AO3 作品模型 (Ao3WorkModel.tryBuild)：解析失败无感平滑回退
 */
public class Ao3WorkDetector {

    public static boolean isAo3Work(Document document) {
        if (document == null) return false;

        // 1. 扩展名校验
        String fileType = document.getFileType();
        if (fileType == null || (!fileType.equalsIgnoreCase(".html") && !fileType.equalsIgnoreCase(".htm"))) {
            return false;
        }

        // 2. 特征快速匹配 (首部 32KB 采样)
        try {
            long totalLen = document.getSourceLength();
            if (totalLen <= 0) return false;
            long sampleLen = Math.min(32768, totalLen);
            CharSequence sample = document.getText(0, sampleLen);
            if (sample == null || sample.length() == 0) return false;
            String header = sample.toString();

            if (!Ao3Utils.isAo3Work(header)) {
                return false;
            }

            // 3. 试着建立 AO3 作品模型；出错异常则无感平滑回退为纯文本 (返回 false)
            Ao3WorkModel model = Ao3WorkModel.tryBuild(document);
            return model != null && model.getChapterCount() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 解析当前正在阅读的作品对应的合法 AO3 workId。
     * 若不是合法 AO3 作品或无法解析出 workId，返回 null。
     */
    @Nullable
    public static String resolveWorkId(@Nullable IBookItem bookItem, @Nullable Document document, @Nullable Uri uri, @Nullable Context context) {
        // 1. 优先从 ShelfBook 或 FootprintBook 绑定的 AO3 信息中获取
        if (bookItem instanceof ShelfBook) {
            ShelfBook sb = (ShelfBook) bookItem;
            if (sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
                String wId = sb.getAo3BindInfo().getWorkId();
                if (wId != null && !wId.trim().isEmpty()) {
                    return wId.trim();
                }
            }
        } else if (bookItem instanceof FootprintBook) {
            FootprintBook fb = (FootprintBook) bookItem;
            String wId = fb.getAo3WorkId();
            if (wId != null && !wId.trim().isEmpty()) {
                return wId.trim();
            }
        }

        // 2. 若存在 Uri，尝试从书架匹配已收录的 ShelfBook
        if (context != null && uri != null) {
            try {
                ShelfBook sb = ShelfManager.getInstance(context).findBook(uri.toString());
                if (sb != null && sb.hasAo3Bind() && sb.getAo3BindInfo() != null) {
                    String wId = sb.getAo3BindInfo().getWorkId();
                    if (wId != null && !wId.trim().isEmpty()) {
                        return wId.trim();
                    }
                }
            } catch (Exception ignored) {}
        }

        // 3. 直接从 Document 采样首部提取 (最直接可靠，不依赖模型构建成功与否)
        if (document != null) {
            try {
                long totalLen = document.getSourceLength();
                if (totalLen > 0) {
                    long sampleLen = Math.min(65536, totalLen);
                    CharSequence sample = document.getText(0, sampleLen);
                    if (sample != null && sample.length() > 0) {
                        String wId = Ao3Utils.extractWorkId(sample.toString());
                        if (wId != null && !wId.trim().isEmpty()) {
                            return wId.trim();
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        // 4. 从文档模型解析
        if (document != null && isAo3Work(document)) {
            Ao3WorkModel model = Ao3WorkModel.tryBuild(document);
            if (model != null && model.getAo3WorkId() != null && !model.getAo3WorkId().trim().isEmpty()) {
                return model.getAo3WorkId().trim();
            }
        }

        // 5. 若为本地文件 Uri，快速扫描头部
        if (uri != null && "file".equalsIgnoreCase(uri.getScheme())) {
            String path = uri.getPath();
            if (path != null) {
                File f = new File(path);
                if (f.exists() && f.isFile()) {
                    String wId = Ao3Utils.extractWorkId(f);
                    if (wId != null && !wId.trim().isEmpty()) {
                        return wId.trim();
                    }
                }
            }
        }

        // 6. 从 Uri 字符串或路径中提取 (例如 /works/123456 或 ao3_123456)
        if (uri != null) {
            String uriStr = uri.toString();
            String wId = Ao3Utils.extractWorkId(uriStr);
            if (wId != null && !wId.trim().isEmpty()) {
                return wId.trim();
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("ao3_(\\d+)").matcher(uriStr);
            if (m.find()) {
                return m.group(1);
            }
        }

        return null;
    }
}
