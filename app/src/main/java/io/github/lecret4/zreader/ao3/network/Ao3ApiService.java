package io.github.lecret4.zreader.ao3.network;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.ao3.model.Ao3AuthorProfile;
import io.github.lecret4.zreader.ao3.model.Ao3AuthorResult;
import io.github.lecret4.zreader.ao3.model.Ao3ChapterEntry;
import io.github.lecret4.zreader.ao3.model.Ao3CommentDraft;
import io.github.lecret4.zreader.ao3.model.Ao3CommentPageResult;
import io.github.lecret4.zreader.ao3.model.Ao3CommentResult;
import io.github.lecret4.zreader.ao3.model.Ao3FilterCondition;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3KudosResult;
import io.github.lecret4.zreader.ao3.model.Ao3SearchResult;
import io.github.lecret4.zreader.ao3.model.Ao3SeriesResult;
import io.github.lecret4.zreader.ao3.model.Ao3WorkRemoteSnapshot;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.common.progress.ProgressVisualMission;

import java.io.File;
import java.util.List;

/**
 * AO3 数据服务接口定义 (Ao3ApiService)
 * 职责：
 * 规范与远程 AO3 检索、下载、点赞与评论交互契约。
 */
public interface Ao3ApiService {

    interface Callback<T> {
        void onSuccess(T result);
        void onError(Throwable error);
    }

    /**
     * 根据多维筛选条件和页码检索 AO3 作品列表
     */
    void searchWorks(@NonNull Ao3FilterParams params, int page, int pageSize, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3SearchResult> callback);

    /**
     * 智能联想补全：根据前缀词和类别返回推荐条件列表
     */
    void getSuggestions(@NonNull String query, @NonNull String category, @NonNull Callback<List<Ao3FilterCondition>> callback);

    /**
     * 离线下载作品文件并返回本地 File（不自动加入书架，专供“立即阅读”或缓存流转）
     */
    void downloadWork(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Callback<File> callback);

    /**
     * 强制从 AO3 拉取最新版本作品 HTML（跳过本地已有文件短路缓存，支持指定目标文件原子覆盖或另存至 works/，
     * 并优先使用作品页解析得到的官方带 updated_at 戳记的 HTML 下载链接以避免命中陈旧 CDN 缓存）
     */
    void downloadWorkUpdate(@NonNull Ao3WorkItem work,
                            @Nullable File targetFile,
                            @Nullable String preferredDownloadUrl,
                            @Nullable ProgressVisualMission mission,
                            @NonNull Callback<File> callback);

    /**
     * 检查作品在 AO3 官网的最新状态（通过 /works/{workId}?view_adult=true 获取完整元数据与章节索引）
     */
    void checkWorkUpdate(@NonNull String workId, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3WorkRemoteSnapshot> callback);

    /**
     * 离线下载作品并收录至指定本地书架（未指定目标书架时使用默认书架）
     */
    default void downloadWorkToShelf(@NonNull Ao3WorkItem work,
                                     @Nullable String targetShelfId,
                                     @Nullable ProgressVisualMission mission,
                                     @NonNull Callback<Boolean> callback) {
        downloadWorkToShelf(work, mission, callback);
    }

    /**
     * 离线下载作品并收录至本地书架
     */
    void downloadWorkToShelf(@NonNull Ao3WorkItem work, @Nullable ProgressVisualMission mission, @NonNull Callback<Boolean> callback);

    /**
     * 为指定作品点赞 (游客或登录身份)
     * @param workId 作品 ID
     * @param csrfToken 可选 CSRF Token，若为空则由后台自动获取
     */
    void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3KudosResult> callback);

    default void postKudos(@NonNull String workId, @Nullable String csrfToken, @Nullable ProgressVisualMission mission, boolean allowInteractiveSolver, @NonNull Callback<Ao3KudosResult> callback) {
        postKudos(workId, csrfToken, mission, callback);
    }

    default void postKudos(@NonNull String workId, @Nullable String csrfToken, @NonNull Callback<Ao3KudosResult> callback) {
        postKudos(workId, csrfToken, null, callback);
    }

    default void postKudos(@NonNull String workId, @NonNull Callback<Ao3KudosResult> callback) {
        postKudos(workId, null, null, callback);
    }

    /**
     * 获取指定作品的章节目录索引 (通过轻量级 /works/{workId}/navigate)
     * @param workId AO3 作品数字 ID
     */
    void getChapterList(@NonNull String workId, @Nullable ProgressVisualMission mission, @NonNull Callback<List<Ao3ChapterEntry>> callback);

    /**
     * 分页获取指定作品指定章节的评论列表 (绝不使用 view_full_work，避免对 AO3 服务器造成高负荷)
     * @param workId 作品 ID
     * @param chapterId 章节唯一 ID (若为单章作品或拉取作品根评论可传 null)
     * @param page 页码 (从 1 开始)
     */
    void getComments(@NonNull String workId, @Nullable String chapterId, int page, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3CommentPageResult> callback);

    /**
     * 发送评论或回复评论 (游客或登录身份)
     * @param draft 评论草稿 (包含作品ID、内容、回复父ID及游客身份信息)
     */
    void postComment(@NonNull Ao3CommentDraft draft, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3CommentResult> callback);

    /**
     * 获取指定系列的作品列表及元数据
     * @param seriesId 系列唯一 ID
     * @param page 页码 (从 1 开始)
     */
    void getSeries(@NonNull String seriesId, int page, @Nullable ProgressVisualMission mission, @NonNull Callback<Ao3SeriesResult> callback);

    /**
     * 获取指定作者的作品列表及元数据
     * @param authorName 作者展示名
     * @param authorPath 可选作者 AO3 路径（如 /users/name/pseuds/pseud）
     * @param fandomId 可选同人圈 ID 筛选
     * @param fandomName 可选同人圈名称筛选（当 fandomId 为空时使用）
     * @param page 页码 (从 1 开始)
     */
    default void getAuthorWorks(@NonNull String authorName,
                                @Nullable String authorPath,
                                @Nullable String fandomId,
                                @Nullable String fandomName,
                                int page,
                                @Nullable ProgressVisualMission mission,
                                @NonNull Callback<Ao3AuthorResult> callback) {
        callback.onError(new UnsupportedOperationException("getAuthorWorks not implemented"));
    }

    /**
     * 获取指定作者的系列列表
     * @param authorName 作者展示名
     * @param authorPath 可选作者 AO3 路径（如 /users/name/pseuds/pseud）
     * @param page 页码 (从 1 开始)
     */
    default void getAuthorSeries(@NonNull String authorName,
                                 @Nullable String authorPath,
                                 int page,
                                 @Nullable ProgressVisualMission mission,
                                 @NonNull Callback<Ao3AuthorResult> callback) {
        callback.onError(new UnsupportedOperationException("getAuthorSeries not implemented"));
    }

    /**
     * 获取指定作者的个人档案信息 (/users/{user}/profile)
     */
    default void getAuthorProfile(@NonNull String authorName,
                                  @Nullable String authorPath,
                                  @NonNull Callback<Ao3AuthorProfile> callback) {
        callback.onError(new UnsupportedOperationException("getAuthorProfile not implemented"));
    }

    /**
     * 静默访问作品主页以触发 1 次 Hit 统计（不弹窗、不干扰阅读，并顺带预取 CSRF Token 与同步会话状态）
     * @param workId AO3 作品数字 ID
     */
    void recordWorkHit(@NonNull String workId, @NonNull Callback<Boolean> callback);
}
