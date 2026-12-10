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
final class TimetableWidgetWideLayout {
    final boolean stackedHeader;
    final int statusWidth;
    final int todayRows;
    final int nextRows;
    final int rowHeight;
    final int rowGap;
    final int groupGap;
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
        verticalPadding = res.getDimensionPixelSize(
                compactBounds ? R.dimen.space_md : R.dimen.space_3xl);
        int chosenGap = res.getDimensionPixelSize(
                compactBounds ? R.dimen.space_hair : R.dimen.space_xs);
        int chosenBottom = verticalPadding;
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
        }
        dateTextSize = stackedHeader
                ? ((TextView) header.findViewById(R.id.widgetWideDate)).getTextSize()
                : dateView.getTextSize();
        ((TextView) header.findViewById(R.id.widgetWideDate)).setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_PX, dateTextSize);
        ((TextView) header.findViewById(R.id.widgetWideDate)).setText(date);
        ((TextView) header.findViewById(R.id.widgetWideWeek)).setText(meta);
        header.findViewById(R.id.widgetWideStatus).setMinimumWidth(statusWidth);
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

        View group = inflater.inflate(R.layout.widget_timetable_wide_group, null);
        ((TextView) group.findViewById(R.id.widgetWideGroupTitle)).setText(
                context.getString(R.string.widget_timetable_today_title));
        int groupHeight = measuredHeight(group, contentWidth);
        rowGap = res.getDimensionPixelSize(R.dimen.space_md);
        groupGap = res.getDimensionPixelSize(R.dimen.space_md);
        int baseHeight = Math.max(minRowHeight, res.getDimensionPixelSize(nameLines == 2
                ? R.dimen.widget_wide_row_compact_height : compactBounds
                ? R.dimen.widget_wide_short_row_height : R.dimen.widget_wide_row_height));
        int limit = TimetableWidgetWidePlan.maxRows(heightDp);
        int todayCount = Math.min(limit, plan.todayUpcoming().size());
        while (todayCount > 1 && required(todayCount, 0, baseHeight, groupHeight) > available) {
            todayCount--;
        }
        int nextCount = 0;
        if (plan.nextDay() != null) {
            int nextLimit = Math.min(limit, plan.nextDay().slots().size());
            while (nextCount < nextLimit
                    && required(todayCount, nextCount + 1, baseHeight, groupHeight) <= available) {
                nextCount++;
            }
            // 参考图的跨天卡片约 50dp；只在能增加未来课程预览时使用这一档。
            int previewHeight = Math.max(minRowHeight, Math.min(baseHeight,
                    res.getDimensionPixelSize(R.dimen.widget_wide_preview_row_height)));
            int previewGap = heightDp < 200 ? 0
                    : res.getDimensionPixelSize(R.dimen.space_hair);
            int previewBottom = heightDp < 184 ? Math.min(chosenBottom,
                    res.getDimensionPixelSize(R.dimen.space_xl)) : chosenBottom;
            int previewCount = nextCount;
            while (previewCount < nextLimit && required(todayCount, previewCount + 1,
                    previewHeight, groupHeight) <= available + chosenGap - previewGap
                    + chosenBottom - previewBottom) {
                previewCount++;
            }
            if (previewCount > nextCount) {
                baseHeight = previewHeight;
                nextCount = previewCount;
                chosenGap = previewGap;
                chosenBottom = previewBottom;
            }
            if (todayCount == 0 && nextCount == 0) nextCount = 1;
        }
        todayRows = todayCount;
        nextRows = nextCount;
        rowHeight = baseHeight;
        headerGap = chosenGap;
        bottomPadding = chosenBottom;
    }

    private int required(int today, int next, int rowHeight, int groupHeight) {
        int groups = (today > 0 ? 1 : 0) + (next > 0 ? 1 : 0);
        int rows = today + next;
        return (next > 0 ? groupHeight : 0) + Math.max(0, groups - 1) * groupGap
                + Math.max(0, rows - groups) * rowGap + rows * rowHeight;
    }

    private static int measuredHeight(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return view.getMeasuredHeight();
    }
}
