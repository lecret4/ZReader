package io.github.lecret4.zreader.ao3.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import io.github.lecret4.zreader.R;

/**
 * AO3 官方 6 大警告体系 (Ao3Warning)
 */
public enum Ao3Warning {
    CHOSE_NOT_TO_WARN("14", R.string.ao3_warning_chose_not_to_warn_short, "Creator Chose Not To Use Archive Warnings"),
    NO_WARNINGS_APPLY("16", R.string.ao3_warning_no_warnings_apply_short, "No Archive Warnings Apply"),
    VIOLENCE("17", R.string.ao3_warning_violence_short, "Graphic Depictions Of Violence"),
    MAJOR_DEATH("18", R.string.ao3_warning_major_death_short, "Major Character Death"),
    RAPE_NON_CON("19", R.string.ao3_warning_rape_non_con_short, "Rape/Non-Con"),
    UNDERAGE("20", R.string.ao3_warning_underage_short, "Underage Sex");

    private final String id;
    @StringRes
    private final int shortLabelRes;
    private final String officialName;

    Ao3Warning(String id, @StringRes int shortLabelRes, String officialName) {
        this.id = id;
        this.shortLabelRes = shortLabelRes;
        this.officialName = officialName;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @StringRes
    public int getShortLabelRes() {
        return shortLabelRes;
    }

    @NonNull
    public String getShortLabel(@NonNull Context context) {
        return context.getString(shortLabelRes);
    }

    @NonNull
    public String getOfficialName() {
        return officialName;
    }
}
