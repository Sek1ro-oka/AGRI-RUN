package org.localroute.app.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 小组件节点闹钟：刷新两个组件后立刻重排下一个节点。 */
public final class TimetableWidgetRefreshReceiver extends BroadcastReceiver {

    public static final String ACTION_REFRESH = "org.localroute.app.widget.REFRESH";

    @Override
    public void onReceive(Context context, Intent intent) {
        TimetableWidgets.refreshAll(context);
    }
}
