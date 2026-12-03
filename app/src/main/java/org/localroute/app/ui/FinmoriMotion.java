package org.localroute.app.ui;

import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

/** Interruptible touch feedback for discrete controls. */
public final class FinmoriMotion {
    /** 统一的 UI 进入/反馈曲线：cubic-bezier(0.23, 1, 0.32, 1)。 */
    public static final PathInterpolator EASE_OUT = new PathInterpolator(.23f, 1f, .32f, 1f);
    private FinmoriMotion() { }

    /** 系统「移除动画」（animator 时长为 0）时，位移动效直接跳过。 */
    public static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    static void press(View target) {
        target.setOnTouchListener((view, event) -> {
            if (!enabled()) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(.98f).scaleY(.98f).setDuration(120).setInterpolator(EASE_OUT).start();
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(EASE_OUT).start();
            }
            return false;
        });
    }

    static void reveal(View target) {
        if (!enabled()) return;
        target.animate().cancel();
        target.setAlpha(.85f);
        target.animate().alpha(1f).setDuration(160).setInterpolator(EASE_OUT).start();
    }

    /**
     * 淡出后把行从父容器移除，再执行 {@code after}（更新汇总、空态）；「移除动画」时直接执行。
     * 淡出期间行可能已被别处移除（弹层关闭、整表重建），那时只执行 {@code after}。
     */
    public static void fadeAndRemove(View row, Runnable after) {
        Runnable onGone = () -> {
            if (row.getParent() instanceof ViewGroup) {
                ((ViewGroup) row.getParent()).removeView(row);
            }
            after.run();
        };
        if (!enabled()) {
            onGone.run();
            return;
        }
        row.animate().cancel();
        row.animate().alpha(0f).setDuration(140).setInterpolator(EASE_OUT)
                .withEndAction(onGone).start();
    }
}
