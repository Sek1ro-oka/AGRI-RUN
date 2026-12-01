package org.localroute.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.localroute.app.R;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableColors;
import org.localroute.app.study.TimetableCourse;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 周课表网格：左侧节次/时间，右侧周一至周日；课程按节次纵向跨行绘制。
 *
 * <p>完全自绘，避免 8×12 个 View 带来的层级与测量开销。列宽按可用宽度自适应，
 * 手机上七列同屏显示，不需要横向滚动；纵向随页面滚动。
 */
public class TimetableGridView extends View {

    private static final int DAYS = 7;
    private static final String[] DAY_LABELS = {
            "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };
    /** 表头日期只显示月日，例如 11.09。 */
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MM.dd", Locale.CHINA);
    private static final float DEFAULT_DAY_COLUMN_DP = 48f;
    private static final float MIN_DAY_COLUMN_DP = 30f;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint detailPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final float density;
    private final int timeColumnWidth;
    private final int minDayColumnWidth;
    private int dayColumnWidth;
    private final int headerHeight;
    private final int rowHeight;

    private final int[] blockFills;
    private final int[] blockTexts;
    private final int colorInk;
    private final int colorMuted;
    private final int colorMintDark;
    private final int colorWeekend;
    private final int colorToday;

    private final RectF todayRect = new RectF();
    private final List<Block> blocks = new ArrayList<>();
    private final List<TimetableCourse> courses = new ArrayList<>();
    private final int touchSlop;

    private StudySchedule schedule = StudySchedule.winterDefault();
    @Nullable
    private LocalDate weekStart;
    private int todayWeekday;
    private int displayPeriods = 10;
    private OnEmptySlotClickListener emptySlotListener;
    private OnCourseClickListener courseListener;
    private float downX;
    private float downY;
    private boolean trackingTap;

    /** 点击没有课程的格子时回调，用于在空白处自定义课程或事件。 */
    public interface OnEmptySlotClickListener {
        void onEmptySlot(int weekday, int period);
    }

    /** 点击课程块时回调，用于直接修改或删除这门课。 */
    public interface OnCourseClickListener {
        void onCourse(@NonNull TimetableCourse course);
    }

    public TimetableGridView(Context context) {
        this(context, null);
    }

    public TimetableGridView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        timeColumnWidth = Math.round(40 * density);
        dayColumnWidth = Math.round(DEFAULT_DAY_COLUMN_DP * density);
        minDayColumnWidth = Math.round(MIN_DAY_COLUMN_DP * density);
        headerHeight = Math.round(38 * density);
        rowHeight = Math.round(60 * density);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Math.max(1f, density));
        gridPaint.setColor(ContextCompat.getColor(context, R.color.campus_card_stroke));

        labelPaint.setTextAlign(Paint.Align.CENTER);

        titlePaint.setFakeBoldText(true);
        titlePaint.setTextSize(sp(11f));
        detailPaint.setTextSize(sp(9f));

        blockFills = new int[]{
                ContextCompat.getColor(context, R.color.study_block_mint_fill),
                ContextCompat.getColor(context, R.color.study_block_blue_fill),
                ContextCompat.getColor(context, R.color.study_block_orange_fill),
                ContextCompat.getColor(context, R.color.study_block_violet_fill),
                ContextCompat.getColor(context, R.color.study_block_rose_fill)
        };
        blockTexts = new int[]{
                ContextCompat.getColor(context, R.color.study_block_mint_text),
                ContextCompat.getColor(context, R.color.study_block_blue_text),
                ContextCompat.getColor(context, R.color.study_block_orange_text),
                ContextCompat.getColor(context, R.color.study_block_violet_text),
                ContextCompat.getColor(context, R.color.study_block_rose_text)
        };
        colorInk = ContextCompat.getColor(context, R.color.campus_ink);
        colorMuted = ContextCompat.getColor(context, R.color.campus_muted);
        colorMintDark = ContextCompat.getColor(context, R.color.campus_mint_dark);
        colorWeekend = ContextCompat.getColor(context, R.color.study_weekend_bg);
        colorToday = ContextCompat.getColor(context, R.color.study_today_bg);
        todayPaint.setStyle(Paint.Style.STROKE);
        todayPaint.setStrokeWidth(2f * density);
        todayPaint.setColor(colorMintDark);
    }

    public void setOnEmptySlotClickListener(@Nullable OnEmptySlotClickListener listener) {
        emptySlotListener = listener;
        setClickable(listener != null || courseListener != null);
    }

    public void setOnCourseClickListener(@Nullable OnCourseClickListener listener) {
        courseListener = listener;
        setClickable(emptySlotListener != null || listener != null);
    }

    public void setData(@NonNull List<TimetableCourse> courses, @NonNull StudySchedule schedule) {
        setData(courses, schedule, null, 0);
    }

    /**
     * @param weekStart    当前查看周的周一；为空时不显示日期
     * @param todayWeekday 今天在这一周的星期序号（周一为 1）；0 表示不强调今天
     */
    public void setData(@NonNull List<TimetableCourse> courses, @NonNull StudySchedule schedule,
                        @Nullable LocalDate weekStart, int todayWeekday) {
        this.schedule = schedule;
        this.weekStart = weekStart;
        this.todayWeekday = todayWeekday;
        this.courses.clear();
        this.courses.addAll(courses);
        int maxEnd = 0;
        for (TimetableCourse course : courses) {
            maxEnd = Math.max(maxEnd, course.endPeriod());
        }
        displayPeriods = Math.min(TimetableCourse.MAX_PERIOD,
                Math.max(8, Math.max(schedule.totalPeriods(), maxEnd)));
        rebuildBlocks(courses);
        setContentDescription(buildContentDescription(courses.size(), weekStart, todayWeekday));
        requestLayout();
        invalidate();
    }

    /**
     * 读屏描述：没有开学日期时也会高亮今天的星期，所以 todayWeekday 有效就报“今天”，
     * 不依赖 weekStart 是否有日期。
     */
    @NonNull
    static String buildContentDescription(int courseCount, @Nullable LocalDate weekStart,
                                          int todayWeekday) {
        StringBuilder description = new StringBuilder("周课表");
        if (weekStart != null) {
            description.append('，').append(DATE_FORMAT.format(weekStart)).append(" 起");
        }
        description.append(String.format(Locale.CHINA, "，共 %d 门课", courseCount));
        if (todayWeekday >= 1 && todayWeekday <= DAYS) {
            description.append("，今天").append(DAY_LABELS[todayWeekday - 1]);
        }
        return description.toString();
    }

    private void rebuildBlocks(@NonNull List<TimetableCourse> courses) {
        blocks.clear();
        int textWidth = Math.max(1, dayColumnWidth - Math.round(9 * density));
        for (TimetableCourse course : courses) {
            int index = TimetableColors.indexFor(course, blockFills.length);
            int span = Math.max(1, course.endPeriod() - course.startPeriod() + 1);
            TextPaint titlePaint = new TextPaint(this.titlePaint);
            titlePaint.setColor(blockTexts[index]);
            TextPaint detailPaint = new TextPaint(this.detailPaint);
            detailPaint.setColor(blockTexts[index]);
            detailPaint.setAlpha(220);
            String name = course.name();
            StaticLayout title = layout(name, titlePaint, textWidth,
                    span >= 2 ? 3 : 1);
            StringBuilder detail = new StringBuilder();
            if (!course.location().isEmpty()) {
                detail.append(course.location());
            } else if (!course.teacher().isEmpty()) {
                detail.append(course.teacher());
            }
            if (detail.length() > 0) {
                detail.append('\n');
            }
            detail.append(org.localroute.app.study.TimetableText
                    .weeksLabel(course.weeks()));
            StaticLayout sub = layout(detail.toString(), detailPaint, textWidth,
                    span >= 2 ? 2 : 1);
            blocks.add(new Block(course, title, sub, blockFills[index]));
        }
    }

    private StaticLayout layout(String text, TextPaint paint, int width, int maxLines) {
        String value = text == null || text.isEmpty() ? " " : text;
        return StaticLayout.Builder.obtain(value, 0, value.length(), paint, Math.max(1, width))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(0f, 1f)
                .setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int available = widthSize - getPaddingLeft() - getPaddingRight();
        int nextDayWidth;
        if (widthMode != MeasureSpec.UNSPECIFIED && available > timeColumnWidth) {
            nextDayWidth = Math.max(minDayColumnWidth,
                    (available - timeColumnWidth) / DAYS);
        } else {
            nextDayWidth = Math.round(DEFAULT_DAY_COLUMN_DP * density);
        }
        if (nextDayWidth != dayColumnWidth) {
            dayColumnWidth = nextDayWidth;
            if (!courses.isEmpty()) {
                // 列宽变了，课程名的换行宽度也要跟着重排。
                rebuildBlocks(courses);
            }
        }
        int width = getPaddingLeft() + timeColumnWidth + DAYS * dayColumnWidth
                + getPaddingRight();
        int height = getPaddingTop() + headerHeight + displayPeriods * rowHeight
                + getPaddingBottom();
        int measuredWidth = widthMode == MeasureSpec.EXACTLY
                ? widthSize : resolveSize(width, widthMeasureSpec);
        setMeasuredDimension(measuredWidth, resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        canvas.save();
        canvas.translate(getPaddingLeft(), getPaddingTop());

        int gridWidth = timeColumnWidth + DAYS * dayColumnWidth;
        int gridHeight = headerHeight + displayPeriods * rowHeight;
        int today = todayWeekday;

        // 周末与今天列的浅色底
        fillPaint.setStyle(Paint.Style.FILL);
        for (int day = 1; day <= DAYS; day++) {
            int left = timeColumnWidth + (day - 1) * dayColumnWidth;
            if (day >= 6) {
                fillPaint.setColor(colorWeekend);
                canvas.drawRect(left, headerHeight, left + dayColumnWidth, gridHeight,
                        fillPaint);
            }
            if (day == today) {
                fillPaint.setColor(colorToday);
                canvas.drawRect(left, headerHeight, left + dayColumnWidth, gridHeight,
                        fillPaint);
            }
        }

        // 表头：星期；设置开学日期后在其下方显示当天日期。
        for (int day = 1; day <= DAYS; day++) {
            boolean isToday = day == today;
            labelPaint.setColor(isToday ? colorMintDark : colorMuted);
            labelPaint.setFakeBoldText(isToday);
            labelPaint.setTextSize(sp(10));
            float x = timeColumnWidth + (day - 1) * dayColumnWidth + dayColumnWidth / 2f;
            float labelBaseline = weekStart == null
                    ? headerHeight / 2f + labelPaint.getTextSize() / 3f
                    : headerHeight * 0.36f + labelPaint.getTextSize() / 3f;
            canvas.drawText(DAY_LABELS[day - 1], x, labelBaseline, labelPaint);
            if (weekStart != null) {
                labelPaint.setTextSize(sp(8));
                canvas.drawText(DATE_FORMAT.format(weekStart.plusDays(day - 1L)), x,
                        headerHeight * 0.76f + labelPaint.getTextSize() / 3f, labelPaint);
            }
        }

        // 左侧节次与时间
        for (int period = 1; period <= displayPeriods; period++) {
            int top = headerHeight + (period - 1) * rowHeight;
            labelPaint.setFakeBoldText(true);
            labelPaint.setColor(colorInk);
            labelPaint.setTextSize(sp(10));
            canvas.drawText(String.valueOf(period), timeColumnWidth / 2f,
                    top + rowHeight * 0.38f, labelPaint);

            labelPaint.setFakeBoldText(false);
            labelPaint.setColor(colorMuted);
            labelPaint.setTextSize(sp(8));
            canvas.drawText(schedule.startLabel(period),
                    timeColumnWidth / 2f, top + rowHeight * 0.7f, labelPaint);
        }

        // 网格线
        canvas.drawLine(0, headerHeight, gridWidth, headerHeight, gridPaint);
        for (int period = 1; period <= displayPeriods; period++) {
            float y = headerHeight + period * rowHeight;
            canvas.drawLine(0, y, gridWidth, y, gridPaint);
        }
        for (int day = 0; day <= DAYS; day++) {
            float x = timeColumnWidth + day * dayColumnWidth;
            canvas.drawLine(x, 0, x, gridHeight, gridPaint);
        }
        canvas.drawLine(0, 0, 0, gridHeight, gridPaint);

        // 课程块
        RectF rect = new RectF();
        for (Block block : blocks) {
            TimetableCourse course = block.course;
            float left = timeColumnWidth + (course.weekday() - 1) * dayColumnWidth
                    + 1.5f * density;
            float top = headerHeight + (course.startPeriod() - 1) * rowHeight
                    + 1.5f * density;
            float right = timeColumnWidth + course.weekday() * dayColumnWidth
                    - 1.5f * density;
            float bottom = headerHeight + course.endPeriod() * rowHeight
                    - 1.5f * density;
            rect.set(left, top, right, bottom);

            fillPaint.setColor(block.fillColor);
            canvas.drawRoundRect(rect, 10 * density, 10 * density, fillPaint);

            canvas.save();
            canvas.clipRect(rect);
            float textLeft = left + 3 * density;
            float textTop = top + 4 * density;
            canvas.translate(textLeft, textTop);
            block.title.draw(canvas);
            canvas.translate(0, block.title.getHeight() + 1 * density);
            block.sub.draw(canvas);
            canvas.restore();
        }

        // 今日列描边画在课程卡之后：卡片是不透明的，底下的浅色会被完全盖住；
        // 放到最后画，才能保证不管今天有没有课、课程是什么颜色，都能看出是哪一列。
        if (today >= 1 && today <= DAYS) {
            float left = timeColumnWidth + (today - 1) * dayColumnWidth + 1.5f * density;
            float right = timeColumnWidth + today * dayColumnWidth - 1.5f * density;
            float top = headerHeight + 1.5f * density;
            float bottom = gridHeight - 1.5f * density;
            todayRect.set(left, top, right, bottom);
            canvas.drawRoundRect(todayRect, 8 * density, 8 * density, todayPaint);
        }

        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (emptySlotListener == null && courseListener == null) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                trackingTap = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (trackingTap && (Math.abs(event.getX() - downX) > touchSlop
                        || Math.abs(event.getY() - downY) > touchSlop)) {
                    trackingTap = false;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (trackingTap) {
                    performClick();
                    handleTap(event.getX(), event.getY());
                }
                trackingTap = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                trackingTap = false;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void handleTap(float touchX, float touchY) {
        float x = touchX - getPaddingLeft();
        float y = touchY - getPaddingTop();
        if (x < timeColumnWidth || y < headerHeight) {
            return;
        }
        int weekday = (int) ((x - timeColumnWidth) / dayColumnWidth) + 1;
        int period = (int) ((y - headerHeight) / rowHeight) + 1;
        if (weekday < 1 || weekday > DAYS || period < 1 || period > displayPeriods) {
            return;
        }
        for (Block block : blocks) {
            TimetableCourse course = block.course;
            if (course.weekday() == weekday
                    && period >= course.startPeriod() && period <= course.endPeriod()) {
                if (courseListener != null) {
                    courseListener.onCourse(course);
                }
                return;
            }
        }
        if (emptySlotListener != null) {
            emptySlotListener.onEmptySlot(weekday, period);
        }
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }

    private static final class Block {
        final TimetableCourse course;
        final StaticLayout title;
        final StaticLayout sub;
        final int fillColor;

        Block(TimetableCourse course, StaticLayout title, StaticLayout sub, int fillColor) {
            this.course = course;
            this.title = title;
            this.sub = sub;
            this.fillColor = fillColor;
        }
    }
}
