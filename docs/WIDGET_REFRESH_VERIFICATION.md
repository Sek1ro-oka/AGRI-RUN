# 课表小组件刷新验证

用于验证 2×2 / 4×2 课表小组件的刷新链路：WorkManager 15 分钟兜底、课程节点闹钟、
课表变更、前台刷新、开机与系统时间变化。命令以 debug 包
`org.localroute.app.debug` 为例；release 包把包名换成 `org.localroute.app`。

## 前置

```bash
APP=org.localroute.app.debug
ADB=adb
```

组件是否存在：

```bash
$ADB shell dumpsys appwidget | grep -A 8 "$APP"
```

WorkManager 任务（JobScheduler 里显示的是 Worker 的 trace tag，不含 unique work name）：

```bash
$ADB shell dumpsys jobscheduler | grep -i -B 8 -A 12 TimetableWidgetRefreshWorker
# 也可按包名定位：
$ADB shell dumpsys jobscheduler | grep -i -B 8 -A 12 org.localroute.app.debug
```

节点闹钟（`dumpsys alarm` 显示的是 PendingIntent 的 action tag，不含接收器类名）：

```bash
$ADB shell dumpsys alarm | grep -i -B 4 -A 8 org.localroute.app.widget.REFRESH
# 也可按包名定位：
$ADB shell dumpsys alarm | grep -i -B 4 -A 8 org.localroute.app.debug
```

组件实例：

```bash
$ADB shell dumpsys appwidget | grep -A 6 "TimetableWidgetProvider"
$ADB shell dumpsys appwidget | grep -A 6 "TimetableWidgetWideProvider"
```

## 1. 无组件冷启动

1. 删除桌面上的所有课表小组件。
2. `adb shell am force-stop $APP`，再打开 App。
3. 检查 jobscheduler 与 alarm。

预期：没有 `timetable-widget-refresh` 周期任务，也没有小组件节点闹钟。
WorkManager 可能已初始化，但不应存在 15 分钟周期任务。

## 2. 添加组件

1. 从 App 设置页添加 2×2 和 4×2/4×3 各一个（或从桌面长按添加）。
2. 检查 appwidget、jobscheduler、alarm。

预期：

- appwidget 能查到两个 provider 的实例。
- jobscheduler 出现 trace tag 为 `TimetableWidgetRefreshWorker` 的周期任务。
- alarm 出现一条 tag 为 `org.localroute.app.widget.REFRESH` 的 RTC_WAKEUP；时间等于
  今天下一节课开始/结束或次日零点中最近的一个。

## 3. 课表变更

修改课程、作息、开学日期或清空课表，回到桌面。

预期：组件立即重画；再查 alarm，触发时间随新课表重排，不应保留旧节点。

## 4. 节点刷新

在有精确闹钟权限时，把系统时间调到下一节点前 1 分钟并等待；没有权限时直接等待
`dumpsys alarm` 显示的时间。

预期：到点后组件高亮从「下一节」切到「正在上课」，再过一节点切到下一节；
今天全部结束后 2×2 切到下一个有课日，4×2 左栏隐藏、右栏占满整行。

## 5. 重启与时间变化

```bash
$ADB reboot
```

开机解锁后检查组件、jobscheduler 和 alarm。再在系统设置里改一次时区（或改系统
时间），重新检查。

预期：开机和改时间/时区后 alarm 会重排，组件日期、周次、状态和节点时间都随新的
本地时间更新。

## 6. 精确闹钟允许/拒绝

```bash
$ADB shell cmd appops get $APP SCHEDULE_EXACT_ALARM
$ADB shell cmd appops set $APP SCHEDULE_EXACT_ALARM deny
# 触发一次刷新或重开 App
$ADB shell cmd appops set $APP SCHEDULE_EXACT_ALARM allow
```

预期：允许时 alarm 为精确调度；拒绝时退回非精确
`setAndAllowWhileIdle`，组件仍会刷新，只是节点可能被系统延后。两种状态都不应崩溃，
也不应要求用户关闭电池优化。

## 7. WorkManager 兜底

从 jobscheduler 找到 trace tag 为 `TimetableWidgetRefreshWorker` 的 job id，然后强制运行：

```bash
$ADB shell cmd jobscheduler run -f $APP <jobId>
```

预期：组件按当前本地课表重画；若此时没有组件实例，Worker 会取消周期任务而不是重画。

## 8. 删除最后一个组件

1. 删除桌面上的全部课表小组件。
2. 再查 jobscheduler 与 alarm。

预期：周期任务和节点闹钟都被取消；之后修改课表不再触发组件重画。

## 已验证范围

- 2026-12-02：模拟器冷启动 App、无组件时按 Worker trace tag
  `TimetableWidgetRefreshWorker` 与闹钟 action `org.localroute.app.widget.REFRESH`
  检查，确认没有周期任务、没有节点闹钟；2×2/4×2 的 RemoteViews 渲染测试覆盖
  无课、放假、正在上课、下一节、全部结束、全部结束且近期无课、学期结束、超量与深浅色。
- 真实 Launcher/HyperOS 的尺寸映射、精确闹钟授权弹窗和长期耗电仍需真机验证。
