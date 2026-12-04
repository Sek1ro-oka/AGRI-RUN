package org.localroute.app.study;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.app.campus.PresetUnlock;
import org.localroute.core.GeoPoint;

/**
 * 教室坐标的本地解锁开关：与 A操/B操/衣锦 预设路线共用同一个 {@code ZNLU} 激活码。
 *
 * <p>沿用同一份 {@code campus_run} 偏好文件与同一个「已解锁」标记，用户之前为预设路线激活过，
 * 就不必再输一次码；激活 UI 仍在应用设置页，本类不加第二个入口。
 *
 * <p>这只是本地开关，不是加密：坐标常量本来就编进 APK，激活码的作用是「默认不主动暴露」，
 * 与预设路线的处理一致。未激活时 {@link #locate} 返回 {@code null}，调用方
 * （首页大卡、课前提醒通知）据此不出现任何入口。
 */
public final class ClassroomUnlock {

    private ClassroomUnlock() {
    }

    /** 是否已用激活码解锁（与预设路线同一个开关）。 */
    public static boolean isUnlocked(@NonNull Context context) {
        return context.getSharedPreferences(PresetUnlock.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(PresetUnlock.KEY_UNLOCKED, false);
    }

    /** 未激活时不返回坐标；激活后走 {@link ClassroomDirectory#locate(String)}。 */
    @Nullable
    public static GeoPoint locate(@NonNull Context context, @Nullable String classroom) {
        return isUnlocked(context) ? ClassroomDirectory.locate(classroom) : null;
    }
}
