package org.localroute.app.widget;

import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import org.localroute.app.R;

import java.util.ArrayList;
import java.util.List;

/** 只负责显示容量：复用 WidePlan 的课程顺序和每组上限，按字体与高度排版。 */
@android.annotation.SuppressLint("InflateParams")
// 这里的 inflate 只为测量：不 attach 到父容器，尺码由具体宽高决定。
final class TimetableWidgetWideLayout {
    final boolean stackedHeader;
    final int statusWidth;
    final int todayRows;
    /** 下一个有课日的第 1 节是否用整行卡片；false 时从第 1 节起全部是摘要条（降级）。 */
    final boolean nextFull;
    /** 下一个有课日显示几条摘要条。 */
    final int nextSlim;
    final int rowHeight;
    final int rowGap;
    final int groupGap;
    final int slimHeight;
    final int slimFirstGap;
    final int slimGap;
    final int timeWidth;
    final int nameLines;
    final int horizontalPadding;
    final int verticalPadding;
    final int bottomPadding;
    final int headerGap;
    final float dateTextSize;
    final float timeTextSize;

    TimetableWidgetWideLayout(Context context, TimetableWidgetWidePlan plan,
                              int widthDp, int heightDp, String date, String meta) {
        Resources res = context.getResources();
        float density = res.getDisplayMetrics().density;
        boolean compactBounds = widthDp < 300 || heightDp < 170;
        horizontalPadding = res.getDimensionPixelSize(
                compactBounds ? R.dimen.space_xl : R.dimen.space_3xl);
        verticalPadding = res.getDimensionPixelSize(compactBounds ? R.dimen.space_md
                : heightDp < 200 ? R.dimen.space_xl : R.dimen.space_3xl);
        int chosenGap = res.getDimensionPixelSize(
                compactBounds ? R.dimen.space_hair : R.dimen.space_xs);
        LayoutInflater inflater = LayoutInflater.from(context);
        View header = inflater.inflate(R.layout.widget_timetable_wide_header, null);
        TextView dateView = header.findViewById(R.id.widgetWideDate);
        TextView metaView = header.findViewById(R.id.widgetWideWeek);
        TextView statusView = header.findViewById(R.id.widgetWideStatus);
        dateView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, res.getDimension(
                compactBounds ? R.dimen.widget_wide_compact_date_text
                        : R.dimen.widget_wide_date_text));
        statusWidth = (int) Math.ceil(Math.max(
                statusView.getPaint().measureText(context.getString(
                        R.string.widget_timetable_wide_remaining,
                        Math.max(99, plan.todayUpcoming().size()))),
                Math.max(statusView.getPaint().measureText(context.getString(
                                R.string.widget_timetable_today_done)),
                        statusView.getPaint().measureText(context.getString(
                                R.string.widget_timetable_wide_not_imported)))));
        int contentWidth = Math.round(widthDp * density)
                - 2 * horizontalPadding;
        stackedHeader = dateView.getPaint().measureText(date) + metaView.getPaint().measureText(meta)
                + res.getDimensionPixelSize(R.dimen.space_sm)
                + res.getDimensionPixelSize(R.dimen.space_md) + statusWidth > contentWidth;
        if (stackedHeader) {
            header = inflater.inflate(R.layout.widget_timetable_wide_header_compact, null);
            dateView = header.findViewById(R.id.widgetWideDate);
            metaView = header.findViewById(R.id.widgetWideWeek);
            statusView = header.findViewById(R.id.widgetWideStatus);
        }
        dateTextSize = dateView.getTextSize();
        dateView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dateTextSize);
        dateView.setText(date);
        metaView.setText(meta);
        statusView.setMinimumWidth(statusWidth);
        int available = Math.round(heightDp * density)
                - 2 * verticalPadding
                - measuredHeight(header, contentWidth)
                - chosenGap;

        // 直接测量同一套 XML，包含中文回退字体的真实行高与系统字体缩放。
        View row = inflater.inflate(R.layout.widget_timetable_wide_row, null);
        TextView start = row.findViewById(R.id.widgetWideRowTime);
        timeTextSize = res.getDimension(compactBounds ? R.dimen.widget_wide_compact_time_text
                : R.dimen.widget_wide_time_text);
        start.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, timeTextSize);
        timeWidth = Math.max(res.getDimensionPixelSize(compactBounds
                        ? R.dimen.space_8xl : R.dimen.widget_wide_time_width),
                (int) Math.ceil(start.getPaint().measureText("00:00")));
        row.findViewById(R.id.widgetWideRowTimes).setMinimumWidth(timeWidth);
        TextView name = row.findViewById(R.id.widgetWideRowName);
        // 窄网格在纵向空间充足时为大字体课程名提供第二行。
        nameLines = widthDp < 300 && heightDp >= 180
                && res.getConfiguration().fontScale > 1.15f ? 2 : 1;
        name.setMaxLines(nameLines);
        TextView place = row.findViewById(R.id.widgetWideRowPlace);
        row.findViewById(R.id.widgetWideRowBadge).setVisibility(View.VISIBLE);
        List<TimetableWidgetWidePlan.Slot> slots = new ArrayList<>(plan.todayUpcoming());
        if (plan.nextDay() != null) slots.addAll(plan.nextDay().slots());
        int minRowHeight = 0;
        for (TimetableWidgetWidePlan.Slot slot : slots) {
            start.setText(slot.startLabel());
            ((TextView) row.findViewById(R.id.widgetWideRowEnd)).setText(slot.endLabel());
            name.setText(slot.course().name().isEmpty()
                    ? context.getString(R.string.widget_timetable_unnamed_course)
                    : slot.course().name());
            place.setText(slot.course().location());
            minRowHeight = Math.max(minRowHeight, measuredHeight(row, contentWidth));
        }

        View slim = inflater.inflate(R.layout.widget_timetable_wide_slim, null);
        TextView slimStart = slim.findViewById(R.id.widgetWideSlimStart);
        TextView slimName = slim.findViewById(R.id.widgetWideSlimName);
        TextView slimPlace = slim.findViewById(R.id.widgetWideSlimPlace);
        int minSlimHeight = 0;
        if (plan.nextDay() != null) {
            for (TimetableWidgetWidePlan.Slot slot : plan.nextDay().slots()) {
                slimStart.setText(slot.startLabel());
                slimName.setText(slot.course().name().isEmpty()
                        ? context.getString(R.string.widget_timetable_unnamed_course)
                        : slot.course().name());
                slimPlace.setText(slot.course().location());
                minSlimHeight = Math.max(minSlimHeight, measuredHeight(slim, contentWidth));
            }
        }
        slimHeight = Math.max(minSlimHeight,
                res.getDimensionPixelSize(R.dimen.widget_wide_slim_height));

        View group = inflater.inflate(R.layout.widget_timetable_wide_group, null);
        ((TextView) group.findViewById(R.id.widgetWideGroupTitle)).setText(
                context.getString(R.string.widget_timetable_today_title));
        int groupHeight = measuredHeight(group, contentWidth);
        rowGap = res.getDimensionPixelSize(R.dimen.space_md);
        groupGap = res.getDimensionPixelSize(R.dimen.space_md);
        slimFirstGap = res.getDimensionPixelSize(R.dimen.space_sm);
        slimGap = res.getDimensionPixelSize(R.dimen.space_xs);
        int baseHeight = Math.max(minRowHeight, res.getDimensionPixelSize(nameLines == 2
                ? R.dimen.widget_wide_row_compact_height : compactBounds
                ? R.dimen.widget_wide_short_row_height : R.dimen.widget_wide_row_height));
        int limit = TimetableWidgetWidePlan.maxRows(heightDp);
        int todayCount = Math.min(limit, plan.todayUpcoming().size());
        while (todayCount > 1 && todayCost(todayCount, baseHeight) > available) {
            todayCount--;
        }
        int fullCount = 0;
        int slimCount = 0;
        if (plan.nextDay() != null) {
            int total = plan.nextDay().slots().size();
            if (todayCount == 0 && groupHeight + baseHeight <= available) {
                // 今天已结束/无课：明日第 1 节用整行卡片，后面的用摘要条。
                fullCount = 1;
                int used = groupHeight + baseHeight;
                while (fullCount + slimCount < total) {
                    int gap = slimCount == 0 ? slimFirstGap : slimGap;
                    if (used + gap + slimHeight > available) {
                        break;
                    }
                    used += gap + slimHeight;
                    slimCount++;
                }
            } else {
                // 今天还有课，或整行放不下：明日只排摘要条（第 1 节起降级），接在今日组之后。
                int used = (todayCount > 0 ? todayCost(todayCount, baseHeight) + groupGap : 0)
                        + groupHeight;
                while (fullCount + slimCount < total) {
                    int gap = slimCount == 0 ? slimFirstGap : slimGap;
                    if (used + gap + slimHeight > available) {
                        break;
                    }
                    used += gap + slimHeight;
                    slimCount++;
                }
            }
        }
        todayRows = todayCount;
        nextFull = fullCount == 1;
        nextSlim = slimCount;
        rowHeight = baseHeight;
        headerGap = chosenGap;
        bottomPadding = verticalPadding;
    }

    private int todayCost(int rows, int height) {
        return rows * height + (rows - 1) * rowGap;
    }

    private static int measuredHeight(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return view.getMeasuredHeight();
    }
}
