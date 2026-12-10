package io.github.lecret4.zreader.util;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.reader.data.Document;
import io.github.lecret4.zreader.shelf.model.IBookItem;
import io.github.lecret4.zreader.reader.data.SafRandomAccessSource;
import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.definition.SettingKey;
import io.github.lecret4.zreader.reader.data.Chapter;
import io.github.lecret4.zreader.reader.data.FileRandomAccessSource;
import io.github.lecret4.zreader.reader.data.RandomAccessSource;
import io.github.lecret4.zreader.reader.parser.DocumentParser;
import io.github.lecret4.zreader.settings.definition.SettingDefinitions;
import io.github.lecret4.zreader.reader.parser.DocumentParserFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * 文件操作工具类
 * 负责 SAF (Storage Access Framework) Uri 解析、文件名美化提取、编码探测、空文件兜底及多格式分流解析
 */
public class FileUtils {

    /**
     * 构建系统文件选择器 (ACTION_OPEN_DOCUMENT) 意图，用于获取可持久化的文档读取权限
     */
    @NonNull
    public static Intent createOpenDocumentIntent() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/plain",
                "text/markdown",
                "text/html",
                "application/octet-stream",
                "text/*"
        });
        return intent;
    }

    /**
     * 根据 Uri 获取文件的实际显示名称
     */
    public static String getFileName(Context context, Uri uri) {
        String result = null;
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (result == null) {
            result = uri.getLastPathSegment();
        }
        return result != null ? result : resolveUnknownDocumentTitle(context);
    }

    /**
     * 从字符串路径或 URI 中提取纯文件名 (不含目录路径)
     */
    public static String extractFileName(String pathOrUri) {
        if (pathOrUri == null || pathOrUri.trim().isEmpty()) {
            return "";
        }
        String s = pathOrUri.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0 && slash < s.length() - 1) {
            s = s.substring(slash + 1);
        }
        return s;
    }

    /**
     * 根据文件名提取文件格式大写简写（如 TXT, MD, HTML）
     */
    public static String getFileFormat(String fileName) {
        if (fileName == null) return "TXT";
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot >= 0 && lastDot < fileName.length() - 1) {
            String ext = fileName.substring(lastDot + 1).toUpperCase();
            if ("MARKDOWN".equals(ext)) return "MD";
            if ("HTM".equals(ext)) return "HTML";
            return ext;
        }
        return "TXT";
    }

    /**
     * 去除文件名后缀，使阅读界面标题展示更雅致纯净
     */
    public static String cleanDisplayTitle(String rawName) {
        if (rawName == null) return resolveUnknownDocumentTitle(null);
        return rawName.replaceFirst("(?i)\\.(txt|md|markdown|html|htm|text|log)$", "").trim();
    }

    private static String resolveUnknownDocumentTitle(Context context) {
        Context ctx = (context != null) ? context : AppServices.getLocalizedAppContext();
        return (ctx != null) ? ctx.getString(io.github.lecret4.zreader.R.string.common_unknown_document) : "Unknown Document";
    }

    /**
     * 根据文件格式与字符编码自适应解析文档构建 Document 实体，集成章节缓存与自动解析
     *
     * @param context 上下文
     * @param uri 文件 Uri
     * @param defaultTitle 默认标题（通常为文件名）
     * @return 解析完成的结构化文档对象
     * @throws IOException 读取或解析失败
     */
    public static Document parseDocument(Context context, IBookItem bookItem) throws IOException {
        if (bookItem == null || bookItem.getUri() == null) {
            throw new IOException("BookItem or URI is null");
        }
        String title = bookItem.getDisplayName();
        if (title == null || title.isEmpty()) {
            title = bookItem.getTitle();
        }
        Document doc = parseDocument(context, Uri.parse(bookItem.getUri()), title);
        if ((doc.getFileType() == null || doc.getFileType().isEmpty())
                && bookItem.getFormat() != null && !bookItem.getFormat().trim().isEmpty()) {
            doc.setFileType("." + bookItem.getFormat().trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (bookItem instanceof Ao3WorkItem) {
            doc.setLanguage(((Ao3WorkItem) bookItem).getLanguage());
        }
        return doc;
    }

    public static Document parseDocument(Context context, Uri uri, String defaultTitle) throws IOException {
        String fileName = getFileName(context, uri);
        String prettyTitle = cleanDisplayTitle(defaultTitle != null && !defaultTitle.isEmpty() ? defaultTitle : fileName);

        RandomAccessSource source;
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            source = new SafRandomAccessSource(context, uri);
        } else {
            String path = uri.getPath();
            if (path == null) {
                Context ctx = (context != null) ? context : AppServices.getLocalizedAppContext();
                String err = (ctx != null)
                        ? ctx.getString(io.github.lecret4.zreader.R.string.reader_err_uri_resolve_failed, String.valueOf(uri))
                        : ("Cannot resolve file path: " + uri);
                throw new IOException(err);
            }
            source = new FileRandomAccessSource(new File(path));
        }

        long fileLength = source.length();
        SettingManager sm = SettingManager.getInstance(context);
        String bookIdentifier = uri.toString();
        String regex = sm != null ? sm.get(SettingKey.CHAPTER_REGEX, String.class, null, bookIdentifier) : null;
        if (regex == null || regex.trim().isEmpty()) {
            regex = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }
        try {
            java.util.regex.Pattern.compile(regex);
        } catch (Exception e) {
            regex = SettingDefinitions.getByKey(SettingKey.CHAPTER_REGEX, String.class).getDefaultValue();
        }

        String lookupName = (fileName != null && !fileName.isEmpty()) ? fileName : defaultTitle;
        DocumentParser parser = DocumentParserFactory.getParser(lookupName, source);

        // 1. 检查本地是否有已缓存的章节信息
        List<Chapter> cachedChapters = io.github.lecret4.zreader.storage.StorageManager.getInstance(context)
                .getCachedChapters(bookIdentifier, fileLength, regex);

        Document doc;
        if (cachedChapters != null && !cachedChapters.isEmpty()) {
            doc = new Document(source, prettyTitle, null, parser, cachedChapters);
        } else {
            doc = new Document(source, prettyTitle, null, parser, null);
        }

        String nameForExt = (fileName != null && !fileName.isEmpty()) ? fileName : defaultTitle;
        if (nameForExt != null) {
            int dot = nameForExt.lastIndexOf('.');
            if (dot >= 0) {
                doc.setFileType(nameForExt.substring(dot).toLowerCase());
            }
        }

        return doc;
    }



    /**
     * 获取离线下载作品专属保存目录 (统一委托给 StorageManager)
     */
    public static File getWorksDirectory(Context context) {
        return io.github.lecret4.zreader.storage.StorageManager.getInstance(context).getWorksDirectory();
    }
}
