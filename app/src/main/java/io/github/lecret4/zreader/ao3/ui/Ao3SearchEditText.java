package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

import io.github.lecret4.zreader.ao3.model.Ao3Suggestion;
import io.github.lecret4.zreader.theme.ThemePalette;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * AO3 专属语义化智能搜索输入框 (Ao3SearchEditText)
 * 职责：
 * 1. 支持一键填入结构化整体值 (TokenSpan)，享有微圆角胶囊特殊显示效果；
 * 2. 键入整体值后自动添加视觉隔开普通空格；
 * 3. 拦截软键盘与物理键盘退格删除行为，删除键一次性将整个整体值完整删完；
 * 4. 支持将整体值自动解耦分流至“出场角色”与“关系配对/CP”，而剩余纯手打文字归于“全字段/关键词”。
 */
public class Ao3SearchEditText extends AppCompatEditText {

    public static class TokenizedQuery {
        public String character = "";
        public String relationship = "";
        public String fandom = "";
        public String keyword = "";
    }

    private ThemePalette currentPalette;

    public Ao3SearchEditText(@NonNull Context context) {
        super(context);
    }

    public Ao3SearchEditText(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public Ao3SearchEditText(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void applyTheme(@NonNull ThemePalette palette) {
        this.currentPalette = palette;
        Editable editable = getText();
        if (editable != null) {
            Ao3TokenSpan[] spans = editable.getSpans(0, editable.length(), Ao3TokenSpan.class);
            for (Ao3TokenSpan span : spans) {
                span.setPalette(palette);
            }
        }
        invalidate();
    }

    @FunctionalInterface
    public interface TokenSpanChecker {
        boolean isInsideToken(int index);
    }

    /**
     * 统一计算手打词的起始位置 (用于实时联想提取及一键填入时的替换起点)。
     * 临时方案：仅允许忽视前面最多一个普通空格（例如输入 "john doe" 能提取出完整的 "john doe" 并一并替换）。
     * 遇到整体值 (Token) 边界、或第二个空格时立即终止，绝不越入或破坏已存在的整体值。
     */
    public static int findInputTermStart(@Nullable CharSequence text, int cursor, @Nullable TokenSpanChecker tokenChecker) {
        if (text == null || cursor <= 0 || cursor > text.length()) {
            return Math.max(0, cursor);
        }

        // 如果光标紧跟在整体值内部，或者光标紧跟在整体值后的视觉空格后，不可作为手打词起点
        if (tokenChecker != null && cursor > 0 && tokenChecker.isInsideToken(cursor - 1)) {
            return cursor;
        }
        if (cursor >= 2 && text.charAt(cursor - 1) == ' ' && tokenChecker != null && tokenChecker.isInsideToken(cursor - 2)) {
            return cursor;
        }

        // 如果光标前存在非 Token 视觉空格的普通空格（如用户在手打词后多敲了一个空格），
        // 往前收缩光标至最后一个非空格字符，避免尾随空格占用唯一的跨词空格配额
        int effectiveCursor = cursor;
        while (effectiveCursor > 0 && text.charAt(effectiveCursor - 1) == ' ') {
            if (effectiveCursor >= 2 && tokenChecker != null && tokenChecker.isInsideToken(effectiveCursor - 2)) {
                break;
            }
            effectiveCursor--;
        }

        if (effectiveCursor <= 0) {
            return 0;
        }

        int start = effectiveCursor;
        int spacesSkipped = 0;

        while (start > 0) {
            int prevIdx = start - 1;
            char c = text.charAt(prevIdx);

            if (tokenChecker != null && tokenChecker.isInsideToken(prevIdx)) {
                // 遇到整体值内部或边界，绝对不可越过
                break;
            }

            if (c == ' ') {
                // 临时方案：仅允许忽视前面最多一个普通空格。
                // 必须满足：未曾跨越过空格、前方不是字符串开头、前方字符不是空格，且前方字符不在整体值内部
                if (spacesSkipped == 0
                        && prevIdx > 0
                        && text.charAt(prevIdx - 1) != ' '
                        && (tokenChecker == null || !tokenChecker.isInsideToken(prevIdx - 1))) {
                    spacesSkipped++;
                    start--;
                    continue;
                } else {
                    break;
                }
            }

            start--;
        }

        return start;
    }

    public int findInputTermStart(int cursor) {
        return findInputTermStart(getText(), cursor, this::isInsideToken);
    }

    public boolean isInsideToken(int index) {
        return isInsideToken(getText(), index);
    }

    /**
     * 获取输入框内当前已存在的所有整体值文本集合 (转换为小写，便于不区分大小写去重)
     */
    @NonNull
    public Set<String> getExistingTokenTexts() {
        Set<String> set = new HashSet<>();
        Editable editable = getText();
        if (editable == null || editable.length() == 0) {
            return set;
        }
        Ao3TokenSpan[] spans = editable.getSpans(0, editable.length(), Ao3TokenSpan.class);
        if (spans != null) {
            for (Ao3TokenSpan span : spans) {
                if (span != null && !TextUtils.isEmpty(span.getText())) {
                    set.add(span.getText().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return set;
    }

    public boolean hasToken(@Nullable String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        return getExistingTokenTexts().contains(normalized);
    }

    /**
     * 一键填入整体值 (Token)：
     * 1. 替换光标前正在键入的未完成普通词汇（通过 findInputTermStart 完整包含最多一个空格的前置词）；
     * 2. 作为整体值插入，赋予特殊外观；
     * 3. 尾部自动添加一个普通的视觉空格；
     * 4. 光标移动至空格之后。
     * 5. 幂等校验：不允许反复选取/添加相同的整体值。
     */
    public void insertToken(@NonNull Ao3Suggestion suggestion) {
        Editable editable = getText();
        if (editable == null) return;

        // 核心规则：不允许反复选取重复的“整体值”
        String tokenText = suggestion.getText();
        if (hasToken(tokenText)) {
            return;
        }

        int selStart = Math.max(0, getSelectionStart());
        int selEnd = Math.max(0, getSelectionEnd());

        // 统一使用 findInputTermStart 确定替换起点，支持跨越 1 个内部空格（例如替换前缀为一体式标签）
        int replaceStart = findInputTermStart(editable, selStart, this::isInsideToken);

        Ao3TokenSpan span = new Ao3TokenSpan(getContext(), suggestion, currentPalette);

        // 构建要插入的内容：tokenText + 普通视觉空格
        String insertStr = tokenText + " ";
        int insertLen = tokenText.length();

        editable.replace(replaceStart, selEnd, insertStr);
        editable.setSpan(span, replaceStart, replaceStart + insertLen, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        // 光标定位在空格之后
        setSelection(Math.min(editable.length(), replaceStart + insertStr.length()));
    }

    /**
     * 解析当前输入框内容，提取分类维度与纯关键词：
     * 1. 整体值归属于对应类型 (角色 / 配对CP / 圈子)；
     * 2. 纯手打文字归属于 keyword。
     */
    @NonNull
    public TokenizedQuery parseQuery() {
        TokenizedQuery query = new TokenizedQuery();
        Editable editable = getText();
        if (editable == null || editable.length() == 0) {
            return query;
        }

        Ao3TokenSpan[] spans = editable.getSpans(0, editable.length(), Ao3TokenSpan.class);
        List<String> charList = new ArrayList<>();
        List<String> relList = new ArrayList<>();
        List<String> fandomList = new ArrayList<>();

        boolean[] isTokenChar = new boolean[editable.length()];

        for (Ao3TokenSpan span : spans) {
            int start = editable.getSpanStart(span);
            int end = editable.getSpanEnd(span);
            if (start >= 0 && end <= editable.length()) {
                for (int i = start; i < end; i++) {
                    isTokenChar[i] = true;
                }
                // 如果紧邻后方有一个空格，该空格属于视觉间隔，不计入关键词
                if (end < editable.length() && editable.charAt(end) == ' ') {
                    isTokenChar[end] = true;
                }

                if ("character".equalsIgnoreCase(span.getType())) {
                    charList.add(span.getText());
                } else if ("relationship".equalsIgnoreCase(span.getType())) {
                    relList.add(span.getText());
                } else if ("fandom".equalsIgnoreCase(span.getType())) {
                    fandomList.add(span.getText());
                }
            }
        }

        // 提取未被 Token 覆盖的纯普通字符作为关键词
        StringBuilder sbKeyword = new StringBuilder();
        for (int i = 0; i < editable.length(); i++) {
            if (!isTokenChar[i]) {
                sbKeyword.append(editable.charAt(i));
            }
        }

        query.character = TextUtils.join(", ", charList);
        query.relationship = TextUtils.join(", ", relList);
        query.fandom = TextUtils.join(", ", fandomList);
        query.keyword = sbKeyword.toString().trim();

        return query;
    }

    /**
     * 获取当前光标位置正在键入的未变成整体值的普通词汇（用于触发联想推荐）
     * 统一使用 findInputTermStart，支持内部跨越至多 1 个空格提取词组（如 "john doe"）
     */
    @NonNull
    public String getCurrentInputTerm() {
        Editable editable = getText();
        if (editable == null || editable.length() == 0) return "";

        int sel = getSelectionStart();
        if (sel <= 0) return "";

        // 如果光标恰好在一个整体值或紧跟空格后且没有新打字符
        if (isInsideToken(editable, sel - 1)) return "";
        if (editable.charAt(sel - 1) == ' ') return "";

        int start = findInputTermStart(editable, sel, this::isInsideToken);
        return editable.subSequence(start, sel).toString().trim();
    }

    private boolean isInsideToken(Editable editable, int index) {
        if (index < 0 || index >= editable.length()) return false;
        Ao3TokenSpan[] spans = editable.getSpans(index, index + 1, Ao3TokenSpan.class);
        return spans != null && spans.length > 0;
    }

    /**
     * 核心删除逻辑：
     * 保证删除键命中整体值时，一次性将该整体值完整删完
     */
    private boolean handleTokenDeletion() {
        Editable text = getText();
        if (text == null || text.length() == 0) return false;

        int selStart = getSelectionStart();
        int selEnd = getSelectionEnd();

        // 1. 如果存在选中区域，若选中区域包含某个 TokenSpan，扩展并整体删除
        if (selStart != selEnd) {
            int min = Math.min(selStart, selEnd);
            int max = Math.max(selStart, selEnd);
            Ao3TokenSpan[] spans = text.getSpans(min, max, Ao3TokenSpan.class);
            if (spans.length > 0) {
                int delStart = min;
                int delEnd = max;
                for (Ao3TokenSpan s : spans) {
                    delStart = Math.min(delStart, text.getSpanStart(s));
                    delEnd = Math.max(delEnd, text.getSpanEnd(s));
                    // 顺带清理尾随空格
                    if (delEnd < text.length() && text.charAt(delEnd) == ' ') {
                        delEnd++;
                    }
                }
                text.delete(delStart, delEnd);
                return true;
            }
            return false;
        }

        if (selStart <= 0) return false;

        // 2. 光标紧邻在整体值末尾：一次性整块删除该整体值
        Ao3TokenSpan[] spans = text.getSpans(selStart - 1, selStart, Ao3TokenSpan.class);
        for (Ao3TokenSpan s : spans) {
            int start = text.getSpanStart(s);
            int end = text.getSpanEnd(s);
            if (end == selStart) {
                // 如果后面还有一个普通空格，一起清理
                int delEnd = (end < text.length() && text.charAt(end) == ' ') ? end + 1 : end;
                text.delete(start, delEnd);
                return true;
            }
        }

        // 3. 光标在整体值后面的视觉空格后 ("[Token] |")：按删除键一次性删除空格与前方的整体值
        if (text.charAt(selStart - 1) == ' ' && selStart >= 2) {
            Ao3TokenSpan[] prevSpans = text.getSpans(selStart - 2, selStart - 1, Ao3TokenSpan.class);
            for (Ao3TokenSpan s : prevSpans) {
                int start = text.getSpanStart(s);
                int end = text.getSpanEnd(s);
                if (end == selStart - 1) {
                    // 一键同时删除空格与前置整体值，彻底实现“删除键一次就将它删完”
                    text.delete(start, selStart);
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DEL && event.getAction() == KeyEvent.ACTION_DOWN) {
            if (handleTokenDeletion()) {
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection target = super.onCreateInputConnection(outAttrs);
        if (target == null) return null;

        return new InputConnectionWrapper(target, true) {
            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                if (beforeLength == 1 && afterLength == 0) {
                    if (handleTokenDeletion()) {
                        return true;
                    }
                }
                return super.deleteSurroundingText(beforeLength, afterLength);
            }

            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                    if (handleTokenDeletion()) {
                        return true;
                    }
                }
                return super.sendKeyEvent(event);
            }
        };
    }
}
