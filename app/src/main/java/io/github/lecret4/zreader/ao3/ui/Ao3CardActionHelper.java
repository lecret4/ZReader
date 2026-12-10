package io.github.lecret4.zreader.ao3.ui;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.MainActivity;
import io.github.lecret4.zreader.R;
import io.github.lecret4.zreader.ao3.data.Ao3WorkItem;
import io.github.lecret4.zreader.ao3.model.Ao3FilterParams;
import io.github.lecret4.zreader.ao3.model.Ao3Tag;
import io.github.lecret4.zreader.ao3.model.Ao3Warning;

import java.util.HashSet;
import java.util.Set;

/**
 * AO3 作品卡片快捷操作路由与筛选辅助类 (Ao3CardActionHelper)
 */
public final class Ao3CardActionHelper {

    public static final String TARGET_AUTHOR = "AUTHOR";
    public static final String TARGET_FANDOM = "FANDOM";
    public static final String TARGET_TAG_WARNING = "TAG_WARNING";
    public static final String TARGET_TAG_RELATIONSHIP = "TAG_RELATIONSHIP";
    public static final String TARGET_TAG_CHARACTER = "TAG_CHARACTER";
    public static final String TARGET_TAG_FREEFORM = "TAG_FREEFORM";

    private Ao3CardActionHelper() {
    }

    @NonNull
    public static String mapTagType(@NonNull Ao3Tag.Type type) {
        switch (type) {
            case WARNING:
                return TARGET_TAG_WARNING;
            case RELATIONSHIP:
                return TARGET_TAG_RELATIONSHIP;
            case CHARACTER:
                return TARGET_TAG_CHARACTER;
            case FREEFORM:
            default:
                return TARGET_TAG_FREEFORM;
        }
    }

    public static void applyFilterToParams(@NonNull Ao3FilterParams params,
                                           @NonNull String targetType,
                                           @NonNull String targetValue,
                                           boolean isOverride) {
        String value = targetValue.trim();
        if (value.isEmpty()) return;

        if (isOverride) {
            params.reset();
        }

        switch (targetType) {
            case TARGET_AUTHOR: {
                String current = params.getCreator();
                if (current.isEmpty()) {
                    params.setCreator(value);
                } else if (!containsCommaTokenIgnoreCase(current, value)) {
                    params.setCreator(current + ", " + value);
                }
                break;
            }
            case TARGET_FANDOM:
                params.addFandom(value);
                break;
            case TARGET_TAG_WARNING: {
                Ao3Warning warning = resolveWarningByOfficialName(value);
                if (warning != null) {
                    Set<Ao3Warning> next = new HashSet<>(params.getWarnings());
                    next.add(warning);
                    params.setWarnings(next);
                } else {
                    params.addAdditionalTag(value);
                }
                break;
            }
            case TARGET_TAG_RELATIONSHIP:
                params.addRelationship(value);
                break;
            case TARGET_TAG_CHARACTER:
                params.addCharacter(value);
                break;
            case TARGET_TAG_FREEFORM:
            default:
                params.addAdditionalTag(value);
                break;
        }
    }

    private static boolean containsCommaTokenIgnoreCase(@NonNull String existing, @NonNull String candidate) {
        for (String part : existing.split(",")) {
            if (part.trim().equalsIgnoreCase(candidate)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static Ao3Warning resolveWarningByOfficialName(@Nullable String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        for (Ao3Warning warning : Ao3Warning.values()) {
            if (warning.getOfficialName().equalsIgnoreCase(trimmed)) {
                return warning;
            }
        }
        return null;
    }

    public static void openAuthorWorks(@NonNull Context context, @NonNull Ao3WorkItem work) {
        String author = work.getAuthor() != null ? work.getAuthor().trim() : "";
        String anonymousLabel = context.getString(R.string.ao3_comment_anonymous_author);
        if (author.isEmpty()
                || "Anonymous".equalsIgnoreCase(author)
                || anonymousLabel.equalsIgnoreCase(author)) {
            Toast.makeText(context, R.string.ao3_author_invalid_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(context, Ao3AuthorActivity.class);
        intent.putExtra(Ao3AuthorActivity.EXTRA_AUTHOR_NAME, author);
        if (work.getAuthorPath() != null) {
            intent.putExtra(Ao3AuthorActivity.EXTRA_AUTHOR_PATH, work.getAuthorPath());
        }
        context.startActivity(intent);
    }

    public static void routeFilterFromSecondaryActivity(@NonNull Context context,
                                                        @NonNull String targetType,
                                                        @NonNull String targetValue,
                                                        boolean isOverride,
                                                        boolean searchImmediately) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setAction(MainActivity.ACTION_APPLY_AO3_FILTER);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra(MainActivity.EXTRA_AO3_FILTER_TARGET_TYPE, targetType);
        intent.putExtra(MainActivity.EXTRA_AO3_FILTER_TARGET_VALUE, targetValue);
        intent.putExtra(MainActivity.EXTRA_AO3_FILTER_OVERRIDE, isOverride);
        intent.putExtra(MainActivity.EXTRA_AO3_FILTER_SEARCH_IMMEDIATELY, searchImmediately);
        context.startActivity(intent);
    }
}
