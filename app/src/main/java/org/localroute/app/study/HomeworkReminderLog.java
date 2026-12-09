package org.localroute.app.study;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 「这个提醒点已经响过」的记录：键是提醒点 id（作业 + 提前量），值是实际触发时刻。
 *
 * <p>每条作业的 6 小时 / 3 小时 / 1 小时提醒点各自只响一次，靠这份记录保证；
 * 记录只保留最近 {@link #KEEP_MILLIS} 内的条目，避免长期累积。
 */
public final class HomeworkReminderLog {

    private static final String PREFS = "homework_reminder_log";
    private static final String KEY_FIRED = "fired";

    /** 超过这么久没被更新的记录直接丢弃：那时的提醒点早已过去，不会再触发。 */
    private static final long KEEP_MILLIS = 60L * 24 * 60 * 60 * 1000;

    private HomeworkReminderLog() {
    }

    /** 已触发过的提醒点：id → 触发时刻（毫秒）。顺手清掉过期记录。 */
    @NonNull
    public static Map<String, Long> fired(Context context) {
        SharedPreferences preferences = prefs(context);
        String raw = preferences.getString(KEY_FIRED, "");
        Map<String, Long> result = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        long floor = System.currentTimeMillis() - KEEP_MILLIS;
        JSONObject root;
        try {
            root = new JSONObject(raw);
        } catch (JSONException error) {
            return result;
        }
        boolean pruned = false;
        Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            long firedAt = root.optLong(id, 0L);
            if (firedAt <= 0L || firedAt < floor) {
                pruned = true;
                continue;
            }
            result.put(id, firedAt);
        }
        if (pruned) {
            save(preferences, result);
        }
        return result;
    }

    public static void markFired(Context context, @NonNull String id, long firedAtMillis) {
        Map<String, Long> fired = new HashMap<>(fired(context));
        fired.put(id, firedAtMillis);
        save(prefs(context), fired);
    }

    /** 作业被删除或截止时间被改时，丢掉这条作业的全部已提醒记录。 */
    public static void forgetTask(Context context, @NonNull String taskKey) {
        Map<String, Long> fired = new HashMap<>(fired(context));
        String prefix = taskKey + '@';
        boolean changed = false;
        Iterator<String> ids = fired.keySet().iterator();
        while (ids.hasNext()) {
            if (ids.next().startsWith(prefix)) {
                ids.remove();
                changed = true;
            }
        }
        if (changed) {
            save(prefs(context), fired);
        }
    }

    public static void clear(Context context) {
        prefs(context).edit().remove(KEY_FIRED).apply();
    }

    private static void save(@NonNull SharedPreferences preferences,
                             @NonNull Map<String, Long> fired) {
        JSONObject root = new JSONObject();
        try {
            for (Map.Entry<String, Long> entry : fired.entrySet()) {
                root.put(entry.getKey(), entry.getValue());
            }
        } catch (JSONException ignored) {
            return;
        }
        preferences.edit().putString(KEY_FIRED, root.toString()).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
