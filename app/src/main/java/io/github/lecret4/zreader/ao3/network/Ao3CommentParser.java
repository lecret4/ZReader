package io.github.lecret4.zreader.ao3.network;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.model.Ao3Comment;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.util.AppServices;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AO3 评论 HTML 结构化解析器 (Ao3CommentParser)
 * 职责：
 * 1. 递归解析 AO3 网页中嵌套的评论树 (Threaded Comments) 与计算嵌套深度 depth；
 * 2. 提取评论者身份、是否为作品作者 (Creator)、发表时间、所属章节、排版 HTML 及头像；
 * 3. 提取作品级评论状态 (是否关闭评论、是否禁止游客评论、是否开启审核)；
 * 4. 提取评论分页与表单 CSRF Token。
 */
public class Ao3CommentParser {

    private static final String BASE_URL = "https://archiveofourown.org";
    private static final Pattern TRAILING_ROLE_TOKEN_PATTERN =
            Pattern.compile("(?i)\\s*\\((?:Guest|Creator|Official|Unreviewed)\\)\\s*$");

    @NonNull
    public static Ao3CommentPageResult parseCommentPage(@NonNull String html, int requestedPage) {
        return parseCommentPage(Jsoup.parse(html, BASE_URL), requestedPage, false);
    }

    @NonNull
    public static Ao3CommentPageResult parseCommentPage(@NonNull String html, int requestedPage, boolean isChapterScoped) {
        return parseCommentPage(Jsoup.parse(html, BASE_URL), requestedPage, isChapterScoped);
    }

    @NonNull
    public static Ao3CommentPageResult parseCommentPage(@NonNull Document doc, int requestedPage) {
        return parseCommentPage(doc, requestedPage, false);
    }

    @NonNull
    public static Ao3CommentPageResult parseCommentPage(@NonNull Document doc, int requestedPage, boolean isChapterScoped) {
        // 1. 提取 CSRF Token
        String csrfToken = "";
        Element metaCsrf = doc.selectFirst("meta[name=csrf-token]");
        if (metaCsrf != null) {
            csrfToken = metaCsrf.attr("content").trim();
        }
        if (csrfToken.isEmpty()) {
            Element inputCsrf = doc.selectFirst("form#add_comment input[name=authenticity_token], form.new_comment input[name=authenticity_token], form input[name=authenticity_token]");
            if (inputCsrf != null) {
                csrfToken = inputCsrf.attr("value").trim();
            }
        }

        // 2. 检查作品评论权限与状态
        String fullText = doc.text();
        boolean isCommentsDisabled = fullText.contains("Comments on this work are turned off")
                || fullText.contains("Comments on this work have been turned off")
                || doc.selectFirst(".comments-disabled, #comments_placeholder p.notice:contains(turned off)") != null;

        boolean isGuestCommentAllowed = !fullText.contains("Only registered users can comment on this work")
                && !fullText.contains("Only registered users can leave comments")
                && doc.selectFirst("#comments_placeholder p.notice:contains(registered users)") == null;

        boolean isModerated = fullText.contains("Comments on this work are moderated")
                || doc.selectFirst("#comments_placeholder p.notice:contains(moderated)") != null;

        // 3. 优先提取当前评论作用域（章节或单章作品）的精确评论数
        //    注意：多章作品页顶部的 dl.stats dd.comments 是全书所有章节的汇总总数，
        //    绝对不能优先于 #feedback / #show_comments_link 中的当前章节评论数。
        int totalCommentsCount = 0;
        boolean foundScopedCount = false;

        // A. 优先从 #show_comments_link（章节页官方实时计数）再到 #comments / #feedback 标题或非正文区链接提取当前作用域评论数
        Elements primaryCandidates = doc.select("#show_comments_link a");
        Elements secondaryCandidates = doc.select(
                "#comments_placeholder > h3, #comments_placeholder > h4, #comments > h3, #comments > h4, " +
                "#feedback h3, #feedback h4, .comments-heading, #feedback ul.actions a, #feedback a"
        );
        Pattern scopedCountPattern = Pattern.compile(
                "(?:Hide\\s+|Show\\s+)?Comments?\\s*\\(([0-9,]+)\\)|([0-9,]+)\\s+Comments?",
                Pattern.CASE_INSENSITIVE
        );
        List<Elements> candidateGroups = java.util.Arrays.asList(primaryCandidates, secondaryCandidates);
        outerCountLoop:
        for (Elements group : candidateGroups) {
            for (Element elem : group) {
                boolean insideIgnoredSection = isInsideNonCommentSection(elem);
                if (!insideIgnoredSection) {
                    for (Element p : elem.parents()) {
                        if (isCommentElement(p) || "blockquote".equalsIgnoreCase(p.tagName())) {
                            insideIgnoredSection = true;
                            break;
                        }
                    }
                }
                if (insideIgnoredSection) continue;
                String text = elem.text();
                Matcher m = scopedCountPattern.matcher(text);
                if (m.find()) {
                    try {
                        String numStr = m.group(1) != null ? m.group(1) : m.group(2);
                        if (numStr != null) {
                            totalCommentsCount = Integer.parseInt(numStr.replace(",", "").trim());
                            foundScopedCount = true;
                            break outerCountLoop;
                        }
                    } catch (Exception ignored) {}
                } else if (text.toLowerCase(Locale.ROOT).contains("no comments")) {
                    totalCommentsCount = 0;
                    foundScopedCount = true;
                    break outerCountLoop;
                }
            }
        }

        // 4. 解析分页
        int currentPage = requestedPage;
        int totalPages = 1;
        Element paginationOl = doc.selectFirst("#feedback ol.pagination, #comments_placeholder ol.pagination, div#comments ol.pagination");
        if (paginationOl != null) {
            Element currentSpan = paginationOl.selectFirst("li span.current");
            if (currentSpan != null) {
                try {
                    currentPage = Integer.parseInt(currentSpan.text().trim());
                } catch (Exception ignored) {}
            }
            for (Element a : paginationOl.select("li a")) {
                String href = a.attr("href");
                Matcher m = Pattern.compile("[?&]page=(\\d+)").matcher(href);
                if (m.find()) {
                    try {
                        int p = Integer.parseInt(m.group(1));
                        if (p > totalPages) totalPages = p;
                    } catch (Exception ignored) {}
                }
            }
            if (currentPage > totalPages) {
                totalPages = currentPage;
            }
        }

        // 提取作品原作者名字（用于准确标记评论中的原作者身份）
        String workAuthor = null;
        Element workAuthorLink = doc.selectFirst("h3.byline.heading a[rel='author'], .byline.heading a[rel='author'], h3.byline a[rel='author'], a[rel='author']");
        if (workAuthorLink != null) {
            workAuthor = workAuthorLink.text().trim();
        }

        // 5. 递归解析评论树 (根评论列表)
        List<Ao3Comment> rootComments = new ArrayList<>();

        // 策略 A: 优先查找具有明确标识的评论顶层容器 (ol/ul with class thread / comments / comment_list)
        Elements containerCandidates = doc.select(
                "ol.thread, ul.thread, ol.comments, ul.comments, ul.comment_list, ol.comment_list, div#comments ol, div#comments ul"
        );
        for (Element container : containerCandidates) {
            if (container.hasClass("pagination") || container.hasClass("actions")) continue;
            if (isInsideNonCommentSection(container)) continue;
            // 确保该容器不是某个 comment 内部的子容器 (必须是顶层容器)
            boolean hasCommentAncestor = false;
            for (Element p : container.parents()) {
                if (isCommentElement(p)) {
                    hasCommentAncestor = true;
                    break;
                }
            }
            if (hasCommentAncestor) continue;

            rootComments = parseThreadContainer(container, null, 0, workAuthor);
            if (!rootComments.isEmpty()) {
                break;
            }
        }

        // 策略 B: 通用保底解析
        // 若存在 #comments_placeholder，仅在其内部查找，避免误匹配顶部写评表单 (#add_comment_placeholder) 或正文区 (#workskin)
        // 直接从评论节点中选取没有祖先评论节点的顶级节点
        if (rootComments.isEmpty()) {
            Element commentsPlaceholder = doc.selectFirst("#comments_placeholder");
            Element searchScope = (commentsPlaceholder != null) ? commentsPlaceholder : doc;
            Elements candidates = searchScope.select("li.comment, li[id^='comment_'], article.comment, div.comment, [id^='comment_']");
            for (Element elem : candidates) {
                if (!isCommentElement(elem)) continue;
                boolean hasParentComment = false;
                for (Element parent : elem.parents()) {
                    if (parent != elem && isCommentElement(parent)) {
                        hasParentComment = true;
                        break;
                    }
                }
                if (!hasParentComment) {
                    Ao3Comment comment = parseSingleComment(elem, null, 0, workAuthor);
                    if (comment != null) {
                        rootComments.add(comment);
                    }
                }
            }
        }

        int parsedCount = countAllComments(rootComments);
        boolean pageLooksChapterScoped = isChapterScoped
                || doc.selectFirst("select#selected_id, li.chapter.previous, li.chapter.next") != null;

        // 若未从 #feedback / #show_comments_link 拿到作用域评论数：
        // 仅在非章节页且缺失分页信息时才参考整部作品的 dl.stats dd.comments，否则以当前解析树计数值为准
        if (!foundScopedCount) {
            if (!pageLooksChapterScoped) {
                Element ddComments = doc.selectFirst("dd.comments, dl.stats dd.comments");
                if (ddComments != null) {
                    try {
                        totalCommentsCount = Integer.parseInt(ddComments.text().replace(",", "").trim());
                    } catch (Exception ignored) {}
                }
            }
            if (totalCommentsCount == 0 && parsedCount > 0) {
                totalCommentsCount = parsedCount;
            }
        }

        return new Ao3CommentPageResult(
                rootComments,
                totalCommentsCount,
                currentPage,
                totalPages,
                isGuestCommentAllowed,
                isCommentsDisabled,
                isModerated,
                csrfToken
        );
    }

    @NonNull
    private static List<Ao3Comment> parseThreadContainer(
            @NonNull Element container,
            @Nullable String parentId,
            int depth,
            @Nullable String workAuthor
    ) {
        List<Ao3Comment> comments = new ArrayList<>();
        Elements children = container.children();

        for (int i = 0; i < children.size(); i++) {
            Element child = children.get(i);

            if (isCommentElement(child)) {
                Ao3Comment comment = parseSingleComment(child, parentId, depth, workAuthor);
                if (comment != null) {
                    // 1. 检查紧邻的下一个兄弟节点是否为承载子回复的包装容器 (AO3 官方 Rails 模板模式)
                    // 真实结构：
                    // <li id="comment_1">...</li>
                    // <li> <ol class="thread"> <li id="comment_2">...</li> </ol> </li>
                    if (i + 1 < children.size()) {
                        Element next = children.get(i + 1);
                        if (!isCommentElement(next)) {
                            Element siblingThread = next.selectFirst("ol.thread, ul.thread");
                            if (siblingThread != null) {
                                List<Ao3Comment> siblingReplies = parseThreadContainer(
                                        siblingThread,
                                        comment.getCommentId(),
                                        depth + 1,
                                        workAuthor
                                );
                                comment.addReplies(siblingReplies);
                                i++; // 跳过已被处理的 siblingThread 容器
                            }
                        }
                    }

                    // 2. 检查当前 comment 节点内部是否直接嵌套了子评论容器 (兼容其他皮肤与格式)
                    Element directInnerThread = child.selectFirst("> ol.thread, > ul.thread, .comment-body-wrapper ol.thread");
                    if (directInnerThread != null) {
                        List<Ao3Comment> innerReplies = parseThreadContainer(
                                directInnerThread,
                                comment.getCommentId(),
                                depth + 1,
                                workAuthor
                        );
                        comment.addReplies(innerReplies);
                    }

                    comments.add(comment);
                }
            }
        }
        return comments;
    }

    private static boolean isInsideNonCommentSection(@NonNull Element elem) {
        for (Element cur = elem; cur != null; cur = cur.parent()) {
            String tag = cur.tagName().toLowerCase(Locale.ROOT);
            if ("form".equals(tag) || "fieldset".equals(tag)) {
                return true;
            }
            String id = cur.id();
            if ("add_comment".equals(id)
                    || "add_comment_placeholder".equals(id)
                    || "bookmark_form_placement".equals(id)
                    || "collection_item_form_placement".equals(id)
                    || "workskin".equals(id)
                    || "kudos".equals(id)
                    || id.startsWith("comment_form_")
                    || id.startsWith("comment_for_")
                    || id.startsWith("add_comment_reply_placeholder")
                    || id.startsWith("delete_comment_placeholder")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCommentElement(@NonNull Element elem) {
        String tagName = elem.tagName().toLowerCase(Locale.ROOT);
        // 1. 容器、表单、分页、操作菜单、正文段落及排版标签绝非独立评论节点
        if ("ol".equals(tagName) || "ul".equals(tagName) || "form".equals(tagName)
                || "fieldset".equals(tagName) || "dl".equals(tagName) || "dt".equals(tagName)
                || "dd".equals(tagName) || "label".equals(tagName) || "select".equals(tagName)
                || "option".equals(tagName)
                || "blockquote".equals(tagName) || "p".equals(tagName) || "span".equals(tagName)
                || "a".equals(tagName) || "h1".equals(tagName) || "h2".equals(tagName)
                || "h3".equals(tagName) || "h4".equals(tagName) || "h5".equals(tagName)
                || "h6".equals(tagName) || "img".equals(tagName) || "button".equals(tagName)
                || "input".equals(tagName) || "textarea".equals(tagName)) {
            return false;
        }

        // 2. 明确排除操作栏、分页导航、写评表单与非评论区块（及其内部子项）
        if (elem.hasClass("pagination") || elem.hasClass("actions") || elem.hasClass("landmark")) {
            return false;
        }
        if (isInsideNonCommentSection(elem)) {
            return false;
        }
        for (Element p : elem.parents()) {
            if (p.hasClass("actions") || p.hasClass("pagination")) {
                return false;
            }
        }

        String id = elem.id();
        boolean hasCommentId = id.matches("^comment[-_]\\d+$");

        // 3. 拥有 comment_数字 专属 ID 的 li 或 article 必定是真实评论节点（即使 AO3 为其附加了 class="thread" 嵌套标记）
        if (hasCommentId && ("li".equals(tagName) || "article".equals(tagName))) {
            return true;
        }

        // 4. li 或 article 标签带有 comment 类名
        if (("li".equals(tagName) || "article".equals(tagName)) && elem.hasClass("comment")) {
            return true;
        }

        // 5. 散落/无 ol 容器的独立 div 评论 (保底支持)
        if ("div".equals(tagName) && (hasCommentId || elem.hasClass("comment"))) {
            // 如果处于已是 comment 的 li/article 内部，该 div 仅为内部包装容器
            for (Element p : elem.parents()) {
                if (("li".equalsIgnoreCase(p.tagName()) || "article".equalsIgnoreCase(p.tagName()))
                        && (p.hasClass("comment") || p.id().matches("^comment[-_]\\d+$"))) {
                    return false;
                }
            }
            if (hasCommentId) return true;
            if (elem.hasClass("post")) return false;
            return elem.selectFirst(".heading, .byline, h4, h5") != null
                    && elem.selectFirst("blockquote.userstuff, .userstuff.comment, .userstuff, blockquote, div.content") != null;
        }

        return false;
    }

    @Nullable
    private static Ao3Comment parseSingleComment(
            @NonNull Element commentLi,
            @Nullable String parentId,
            int depth,
            @Nullable String workAuthor
    ) {
        String rawId = commentLi.id().replace("comment_", "").trim();
        if (rawId.isEmpty()) {
            Matcher m = Pattern.compile("comment-(\\d+)").matcher(commentLi.className());
            if (m.find()) rawId = m.group(1);
        }
        final String commentId = rawId.isEmpty() ? "comment_" + System.currentTimeMillis() : rawId;

        // 优先从 actions 中的 Parent 链接获取精准的 parentId (AO3 标准: <li><a href="/comments/123">Parent</a></li>)
        String resolvedParentId = parentId;
        Element parentLink = commentLi.selectFirst("ul.actions li a:matches((?i)^Parent$)");
        if (parentLink != null) {
            String href = parentLink.attr("href");
            Matcher pm = Pattern.compile("/comments/(\\d+)").matcher(href);
            if (pm.find()) {
                resolvedParentId = pm.group(1);
            }
        }

        // 作者与身份标识
        Element heading = commentLi.selectFirst("h4.heading.byline, .heading.byline, h4.byline, h4.heading, .byline, h4, h5");
        Context appCtx = null;
        try {
            appCtx = AppServices.getLocalizedAppContext();
        } catch (Throwable ignored) {}
        String author = (appCtx != null)
                ? appCtx.getString(R.string.ao3_comment_anonymous_author)
                : "Anonymous";
        String authorUrl = null;
        boolean isGuest = true;
        boolean isAuthorOfWork = false;
        boolean hasGuestIndicator = commentLi.hasClass("guest");

        if (heading != null) {
            // 检查 Creator 徽章 (原作者标识) 与 Guest 角色标识
            String headingAll = heading.text().toLowerCase(Locale.ROOT);
            if (headingAll.contains("(guest)") || heading.selectFirst("span.role:contains(Guest), .role:contains(Guest)") != null) {
                hasGuestIndicator = true;
            }
            if (headingAll.contains("(creator)") || headingAll.contains("work creator") || heading.selectFirst(".creator, .icon[title*=Creator]") != null) {
                isAuthorOfWork = true;
            }

            Element authorLink = findAuthorLink(heading);
            if (authorLink != null) {
                author = authorLink.text().trim();
                authorUrl = authorLink.absUrl("href");
                isGuest = false;
            } else {
                String extracted = extractNonLinkHeadingAuthor(heading);
                if (!extracted.isEmpty()) {
                    author = extracted;
                }
                if (!hasGuestIndicator && "Anonymous Creator".equalsIgnoreCase(author)) {
                    isGuest = false;
                    isAuthorOfWork = true;
                }
            }
        } else {
            Element authorLink = findAuthorLink(commentLi);
            if (authorLink != null) {
                author = authorLink.text().trim();
                authorUrl = authorLink.absUrl("href");
                isGuest = false;
            }
        }

        if (!isGuest && !isAuthorOfWork && workAuthor != null && !workAuthor.isEmpty() && author.equalsIgnoreCase(workAuthor)) {
            isAuthorOfWork = true;
        }

        // 头像
        String avatarUrl = null;
        Element avatarImg = commentLi.selectFirst(".icon img, img.icon, .user.avatar img, .avatar img");
        if (avatarImg != null) {
            avatarUrl = avatarImg.absUrl("src");
        }

        // 发表时间
        String postedDate = "";
        Element dateElem = commentLi.selectFirst("span.posted.datetime, abbr.datetime, .datetime, span.posted_at, p.datetime");
        if (dateElem != null) {
            postedDate = dateElem.text().trim();
        }

        // 所属章节 (on Chapter X)
        String chapterInfo = null;
        Element chapterElem = commentLi.selectFirst("span.parent, .posted_on_chapter, a.parent");
        if (chapterElem != null) {
            String chText = chapterElem.text().trim();
            if (!chText.isEmpty()) {
                chapterInfo = chText;
            }
        }

        // 评论正文
        Element contentElem = commentLi.selectFirst("blockquote.userstuff, .userstuff.comment, .userstuff, blockquote, div.content");
        String contentHtml = contentElem != null ? contentElem.html() : "";
        String contentText = contentElem != null ? contentElem.text() : "";

        // 初始 replies 列表（由外部 parseThreadContainer 递归填充）
        List<Ao3Comment> replies = new ArrayList<>();

        return new Ao3Comment(
                commentId,
                author,
                authorUrl,
                avatarUrl,
                isAuthorOfWork,
                isGuest,
                postedDate,
                chapterInfo,
                contentHtml,
                contentText,
                resolvedParentId,
                depth,
                replies
        );
    }

    @Nullable
    private static Element findAuthorLink(@NonNull Element scope) {
        for (Element link : scope.select("a[href*='/users/'], a.author, a[rel='author']")) {
            boolean insideNonAuthorArea = false;
            for (Element p : link.parents()) {
                if (p == scope) {
                    break;
                }
                if (isCommentElement(p)
                        || p.hasClass("parent")
                        || p.hasClass("posted_on_chapter")
                        || p.hasClass("posted")
                        || p.hasClass("datetime")
                        || p.hasClass("actions")
                        || p.hasClass("userstuff")
                        || "blockquote".equalsIgnoreCase(p.tagName())) {
                    insideNonAuthorArea = true;
                    break;
                }
            }
            if (!insideNonAuthorArea) {
                return link;
            }
        }
        return null;
    }

    @NonNull
    private static String extractNonLinkHeadingAuthor(@NonNull Element heading) {
        Element clone = heading.clone();
        boolean hadRoleElement = !clone.select("span.role, .role").isEmpty();
        clone.select(
                "span.role, .role, " +
                "span.parent, .posted_on_chapter, a.parent, " +
                "span.unreviewed, span.status, .status, " +
                "span.posted, abbr.datetime, .datetime, span.posted_at, p.datetime, " +
                ".creator, .icon"
        ).remove();
        String text = clone.text().replaceAll("\\s+", " ").trim();
        if (!hadRoleElement && !text.isEmpty()) {
            text = stripTrailingRoleTokens(text);
        }
        return text;
    }

    @NonNull
    private static String stripTrailingRoleTokens(@NonNull String text) {
        String current = text.trim();
        while (true) {
            Matcher m = TRAILING_ROLE_TOKEN_PATTERN.matcher(current);
            if (!m.find()) {
                break;
            }
            current = current.substring(0, m.start()).trim();
        }
        return current;
    }

    private static int countAllComments(@NonNull List<Ao3Comment> comments) {
        int count = 0;
        for (Ao3Comment c : comments) {
            count++;
            if (c.getReplies() != null && !c.getReplies().isEmpty()) {
                count += countAllComments(c.getReplies());
            }
        }
        return count;
    }
}
