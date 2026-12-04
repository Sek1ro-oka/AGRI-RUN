package org.localroute.app.update;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import org.localroute.app.BuildConfig;
import org.localroute.app.R;
import org.localroute.app.diagnostics.DiagnosticLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 更新包的下载与安装：交给系统 DownloadManager，完成后用 FileProvider 拉起安装器。
 *
 * <p>下载前会并发探测 GitHub 直连与加速镜像，选当前最快的一条交给系统；
 * 安装前再由 {@link UpdateVerifier} 核对包名、签名与 Release 记录的 SHA-256。
 *
 * <p>只接受 GitHub Release 里主程序的 APK 附件；下载进度由系统通知展示，
 * 应用只保存下载 id、目标路径与摘要，重启后仍能找回已完成但未安装的包。
 */
public final class UpdateManager {

    private static final String PREFS = "app_update";
    private static final String KEY_DOWNLOAD_ID = "download_id";
    private static final String KEY_DOWNLOAD_VERSION = "download_version";
    private static final String KEY_DOWNLOAD_PATH = "download_path";
    private static final String KEY_DOWNLOAD_SHA256 = "download_sha256";
    /** 原始附件地址：失败后用同一份 Release 重新探测线路，不必再请求一次元数据。 */
    private static final String KEY_DOWNLOAD_APK_URL = "download_apk_url";
    /** 启动时自动弹过的版本；同一版本只弹一次。 */
    private static final String KEY_PROMPTED_VERSION = "prompted_version";

    /** 线路探测：每个源最多读约 96 KB，用实际吞吐挑最快的一条。 */
    private static final int PROBE_CONNECT_TIMEOUT_MS = 6_000;
    private static final int PROBE_READ_TIMEOUT_MS = 6_000;
    private static final int PROBE_SAMPLE_BYTES = 96 * 1024;
    private static final int PROBE_MIN_BYTES = 4 * 1024;
    private static final int PROBE_BUDGET_MS = 9_000;

    private UpdateManager() {
    }

    /** 下载到应用私有的外部下载目录，不需要存储权限。 */
    public static void startDownload(@NonNull Context context,
                                     @NonNull UpdateChecker.Release release) throws IOException {
        List<String> candidates = UpdateChecker.apkSources(release);
        if (candidates.isEmpty()) {
            throw new IOException("release has no apk");
        }
        String apkUrl = chooseFastestSource(candidates);
        DiagnosticLog.info("更新下载线路：" + UpdateChecker.sourceLabel(apkUrl));
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) {
            throw new IOException("external files dir unavailable");
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("cannot create download dir");
        }
        File target = new File(directory, "legion-" + safeVersion(release.versionName())
                + ".apk");
        if (target.exists() && !target.delete()) {
            throw new IOException("cannot replace old apk");
        }
        // 换版本下载时顺手清掉上一份安装包，避免应用私有目录里越攒越多。
        String previousPath = prefs(context).getString(KEY_DOWNLOAD_PATH, null);
        if (previousPath != null && !previousPath.equals(target.getAbsolutePath())) {
            File previous = new File(previousPath);
            if (previous.isFile() && !previous.delete()) {
                DiagnosticLog.warn("旧更新包删除失败：" + previous.getName());
            }
        }

        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle(context.getString(R.string.home_update_notification_title))
                .setDescription(context.getString(
                        R.string.home_update_notification_description,
                        release.versionName()))
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context,
                        Environment.DIRECTORY_DOWNLOADS, target.getName())
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false);
        DownloadManager manager =
                (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IOException("download manager unavailable");
        }
        long id = manager.enqueue(request);
        prefs(context).edit()
                .putLong(KEY_DOWNLOAD_ID, id)
                .putString(KEY_DOWNLOAD_VERSION, release.versionName())
                .putString(KEY_DOWNLOAD_PATH, target.getAbsolutePath())
                .putString(KEY_DOWNLOAD_SHA256, release.apkSha256() == null
                        ? "" : release.apkSha256())
                .putString(KEY_DOWNLOAD_APK_URL, release.apkUrl() == null
                        ? "" : release.apkUrl())
                .apply();
    }

    /** 校验下载完成的 APK；摘要缺失时仍会核对包名与签名。 */
    @NonNull
    public static UpdateVerifier.Issue verifyDownload(@NonNull Context context,
                                                      @NonNull File apk) {
        String expected = prefs(context).getString(KEY_DOWNLOAD_SHA256, "");
        return UpdateVerifier.verify(context, apk, expected);
    }

    /** 校验失败或用户放弃时删除安装包与记录，避免反复提示同一个坏文件。 */
    public static void discardDownload(@NonNull Context context) {
        clearPending(context);
    }

    public static long pendingDownloadId(@NonNull Context context) {
        return prefs(context).getLong(KEY_DOWNLOAD_ID, -1);
    }

    @NonNull
    public static String pendingVersion(@NonNull Context context) {
        return prefs(context).getString(KEY_DOWNLOAD_VERSION, "");
    }

    /** 启动时自动弹过的版本；空串表示还没自动提醒过。 */
    @NonNull
    public static String promptedVersion(@NonNull Context context) {
        return prefs(context).getString(KEY_PROMPTED_VERSION, "");
    }

    /** 展示过「发现新版本」就记下来，同一版本不再自动弹。 */
    public static void markPrompted(@NonNull Context context, @NonNull String version) {
        prefs(context).edit().putString(KEY_PROMPTED_VERSION, version).apply();
    }

    /** 系统下载器里这次更新的状态与进度；没有记录或读不到时为 null。 */
    @Nullable
    public static DownloadState downloadState(@NonNull Context context) {
        long id = pendingDownloadId(context);
        if (id < 0) {
            return null;
        }
        DownloadManager manager =
                (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            return null;
        }
        try (Cursor cursor = manager.query(
                new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }
            return new DownloadState(
                    intColumn(cursor, DownloadManager.COLUMN_STATUS, -1),
                    longColumn(cursor, DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR, 0),
                    longColumn(cursor, DownloadManager.COLUMN_TOTAL_SIZE_BYTES, 0));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** 下载器的一次状态快照：更新页按它画进度条与按钮。 */
    public static final class DownloadState {
        public final int status;
        public final long bytes;
        public final long total;

        DownloadState(int status, long bytes, long total) {
            this.status = status;
            this.bytes = bytes;
            this.total = total;
        }

        /** 排队、下载中、被系统暂停都算「还没结束」。 */
        public boolean active() {
            return status == DownloadManager.STATUS_PENDING
                    || status == DownloadManager.STATUS_RUNNING
                    || status == DownloadManager.STATUS_PAUSED;
        }

        public boolean failed() {
            return status == DownloadManager.STATUS_FAILED;
        }

        public boolean successful() {
            return status == DownloadManager.STATUS_SUCCESSFUL;
        }

        /** 0–100；总量未知时为 -1。 */
        public int percent() {
            if (total <= 0) {
                return -1;
            }
            long value = bytes * 100 / total;
            return (int) Math.max(0, Math.min(100, value));
        }
    }

    public static boolean isDownloadActive(@NonNull Context context) {
        DownloadState state = downloadState(context);
        return state != null && state.active();
    }

    /** 已完成且文件仍在时返回 APK；下载中或失败返回 null。 */
    @Nullable
    public static File downloadedFile(@NonNull Context context) {
        return downloadedFile(context, downloadState(context));
    }

    /** 已经拿到状态快照时复用，避免进度轮询每次多查一遍 DownloadManager。 */
    @Nullable
    public static File downloadedFile(@NonNull Context context,
                                      @Nullable DownloadState state) {
        if (state == null || !state.successful()) {
            return null;
        }
        String path = prefs(context).getString(KEY_DOWNLOAD_PATH, null);
        if (path == null || path.isEmpty()) {
            return null;
        }
        File file = new File(path);
        return file.isFile() && file.length() > 0 ? file : null;
    }

    /**
     * 最近一次下载在系统侧的状态摘要，供失败提示与诊断日志使用。
     * 下载记录已被系统清理时返回 null，由调用方退回通用文案。
     */
    @Nullable
    public static String describeDownload(@NonNull Context context) {
        long id = pendingDownloadId(context);
        if (id < 0) {
            return null;
        }
        DownloadManager manager =
                (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            return null;
        }
        try (Cursor cursor = manager.query(
                new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }
            int status = intColumn(cursor, DownloadManager.COLUMN_STATUS, -1);
            int reason = intColumn(cursor, DownloadManager.COLUMN_REASON, 0);
            long done = longColumn(cursor, DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR, 0);
            long total = longColumn(cursor, DownloadManager.COLUMN_TOTAL_SIZE_BYTES, 0);
            String url = stringColumn(cursor, DownloadManager.COLUMN_URI, null);
            return describe(status, reason, done, total,
                    url == null ? null : UpdateChecker.sourceLabel(url));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** 文件头两个字节是否为 ZIP 魔数：用来区分「线路给了网页」与「安装包真坏了」。 */
    public static boolean looksLikeApk(@NonNull File apk) {
        try (InputStream input = new FileInputStream(apk)) {
            byte[] magic = new byte[2];
            int read = input.read(magic);
            return read == 2 && magic[0] == 'P' && magic[1] == 'K';
        } catch (IOException error) {
            return false;
        }
    }

    /** 把系统下载器的状态码与原因码翻成人话，并保留原始编号便于回报排查。 */
    @NonNull
    static String describe(int status, int reason, long bytesSoFar, long totalBytes,
                           @Nullable String sourceLabel) {
        StringBuilder text = new StringBuilder(statusLabel(status));
        if (status == DownloadManager.STATUS_FAILED) {
            text.append("，原因 ").append(reasonLabel(reason));
        }
        if (totalBytes > 0) {
            text.append("，已下 ").append(sizeLabel(bytesSoFar))
                    .append('/').append(sizeLabel(totalBytes)).append(" MiB");
        } else if (bytesSoFar > 0) {
            text.append("，已下 ").append(sizeLabel(bytesSoFar)).append(" MiB");
        }
        if (sourceLabel != null && !sourceLabel.isEmpty()) {
            text.append("，线路 ").append(sourceLabel);
        }
        return text.toString();
    }

    private static String statusLabel(int status) {
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            return "系统下载已完成";
        }
        if (status == DownloadManager.STATUS_FAILED) {
            return "系统下载失败";
        }
        if (status == DownloadManager.STATUS_PAUSED) {
            return "系统下载已暂停";
        }
        if (status == DownloadManager.STATUS_RUNNING) {
            return "系统下载中";
        }
        if (status == DownloadManager.STATUS_PENDING) {
            return "系统下载排队中";
        }
        return "下载记录不可用";
    }

    private static String reasonLabel(int reason) {
        switch (reason) {
            case DownloadManager.ERROR_CANNOT_RESUME:
                return "无法续传（原因码 " + reason + "）";
            case DownloadManager.ERROR_DEVICE_NOT_FOUND:
                return "找不到外部存储（原因码 " + reason + "）";
            case DownloadManager.ERROR_FILE_ALREADY_EXISTS:
                return "同名文件已存在（原因码 " + reason + "）";
            case DownloadManager.ERROR_FILE_ERROR:
                return "写文件失败（原因码 " + reason + "）";
            case DownloadManager.ERROR_HTTP_DATA_ERROR:
                return "HTTP 数据传输错误（原因码 " + reason + "）";
            case DownloadManager.ERROR_INSUFFICIENT_SPACE:
                return "存储空间不足（原因码 " + reason + "）";
            case DownloadManager.ERROR_TOO_MANY_REDIRECTS:
                return "重定向次数过多（原因码 " + reason + "）";
            case DownloadManager.ERROR_UNHANDLED_HTTP_CODE:
                return "服务器返回未处理的 HTTP 状态（原因码 " + reason + "）";
            case DownloadManager.ERROR_UNKNOWN:
                return "系统下载器未知错误（原因码 " + reason + "）";
            default:
                // 失败原因是 HTTP 状态码时（例如 404）也走这里，保留原始数字便于回报。
                return "原因码 " + reason;
        }
    }

    /** 进度文案里的体积数字（MiB，保留一位小数）。 */
    @NonNull
    public static String sizeLabel(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
    }

    private static int intColumn(@NonNull Cursor cursor, @NonNull String column,
                                 int fallback) {
        int index = cursor.getColumnIndex(column);
        return index < 0 ? fallback : cursor.getInt(index);
    }

    private static long longColumn(@NonNull Cursor cursor, @NonNull String column,
                                   long fallback) {
        int index = cursor.getColumnIndex(column);
        return index < 0 ? fallback : cursor.getLong(index);
    }

    @Nullable
    private static String stringColumn(@NonNull Cursor cursor, @NonNull String column,
                                       @Nullable String fallback) {
        int index = cursor.getColumnIndex(column);
        return index < 0 ? fallback : cursor.getString(index);
    }

    /**
     * 清掉这次更新的下载记录，连同记录的安装包文件一起删除。
     *
     * <p>新版本装上后旧安装包已经没有用途；只清记录不删文件会让每次更新都留下
     * 一份几十 MB 的孤儿 APK（历史版本的实际泄漏点），所以删除必须和清记录绑定。
     */
    public static void clearPending(@NonNull Context context) {
        String path = prefs(context).getString(KEY_DOWNLOAD_PATH, null);
        if (path != null && !path.isEmpty()) {
            File file = new File(path);
            if (file.isFile() && !file.delete()) {
                DiagnosticLog.warn("更新包删除失败：" + file.getName());
            }
        }
        prefs(context).edit()
                .remove(KEY_DOWNLOAD_ID)
                .remove(KEY_DOWNLOAD_VERSION)
                .remove(KEY_DOWNLOAD_PATH)
                .remove(KEY_DOWNLOAD_SHA256)
                .remove(KEY_DOWNLOAD_APK_URL)
                .apply();
    }

    /**
     * 启动时扫掉下载目录里残留的安装包：以前版本装好后只清了记录、没删文件，
     * 每个版本都会留下≈包体积的 legion-*.apk。保留仍在待安装/下载中的那一份，
     * 其余删除；同样在这里处理「新版本已经装上、记录却还指着旧安装包」的情况，
     * 让更新后下一次冷启动就把旧包清掉，不必等用户打开更新页。
     * 出错只记诊断日志，不影响更新检查本身。
     */
    public static void cleanStaleInstallers(@NonNull Context context) {
        try {
            String recorded = pendingVersion(context);
            if (!recorded.isEmpty()
                    && !UpdateChecker.isNewer(recorded, BuildConfig.VERSION_NAME)) {
                // 当前运行的版本已经不比记录旧：安装包装上了，记录与文件一并清掉。
                clearPending(context);
            }
            if (isDownloadActive(context)) {
                // 刚入队的下载目标就在这个目录里，扫描窗口内删到它会让下载失败；
                // 留给下一次冷启动再清，孤儿包多活一次进程无碍。
                return;
            }
            File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (directory == null) {
                return;
            }
            String keepPath = prefs(context).getString(KEY_DOWNLOAD_PATH, null);
            for (File stale : staleInstallerFiles(directory.listFiles(), keepPath)) {
                if (stale.isFile() && !stale.delete()) {
                    DiagnosticLog.warn("残留更新包删除失败：" + stale.getName());
                }
            }
        } catch (RuntimeException error) {
            DiagnosticLog.warn("残留更新包清理失败：" + error);
        }
    }

    /** 从目录列表里挑出可清理的安装包：只认 legion-*.apk，排除记录的待安装文件。 */
    @NonNull
    static List<File> staleInstallerFiles(@Nullable File[] files, @Nullable String keepPath) {
        List<File> stale = new ArrayList<>();
        if (files == null) {
            return stale;
        }
        for (File file : files) {
            if (file == null) {
                continue;
            }
            String name = file.getName();
            if (!name.startsWith("legion-") || !name.endsWith(".apk")) {
                continue;
            }
            if (keepPath != null && keepPath.equals(file.getAbsolutePath())) {
                continue;
            }
            stale.add(file);
        }
        return stale;
    }

    /** 用户取消：同时清掉系统下载任务、目标文件与记录，系统通知也会消失。 */
    public static void cancelDownload(@NonNull Context context) {
        long id = pendingDownloadId(context);
        DownloadManager manager =
                (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager != null && id >= 0) {
            try {
                manager.remove(id);
            } catch (RuntimeException ignored) {
                // 记录已被系统清理时不影响下面的本地清理。
            }
        }
        discardDownload(context);
    }

    /** 失败记录里是否保留了足够的附件信息，能直接重新探测线路下载。 */
    public static boolean canRetry(@NonNull Context context) {
        return canRetry(context, downloadState(context));
    }

    /** 已经拿到状态快照时复用，避免进度轮询每次多查一遍 DownloadManager。 */
    public static boolean canRetry(@NonNull Context context, @Nullable DownloadState state) {
        String apkUrl = prefs(context).getString(KEY_DOWNLOAD_APK_URL, "");
        return state != null && state.failed() && apkUrl != null && !apkUrl.isEmpty();
    }

    /**
     * 用失败记录里的版本、附件地址与摘要重新选择线路下载。
     *
     * <p>升级前留下的记录没有附件地址，调用方据此退回「重新检查更新」。
     */
    public static void retryDownload(@NonNull Context context) throws IOException {
        String apkUrl = prefs(context).getString(KEY_DOWNLOAD_APK_URL, "");
        String version = pendingVersion(context);
        String sha256 = prefs(context).getString(KEY_DOWNLOAD_SHA256, "");
        if (apkUrl == null || apkUrl.isEmpty() || version.isEmpty()) {
            throw new IOException("没有可重试的下载记录");
        }
        // 旧失败任务先留着：探测线路失败时记录还在，重试按钮不会丢；
        // 新任务入队成功会覆盖 prefs 里的 id，旧任务只是系统下载列表里多一条失败记录。
        UpdateChecker.Release release = new UpdateChecker.Release(
                version, "", "", "", apkUrl, null,
                sha256 == null || sha256.isEmpty() ? null : sha256, 0, "");
        startDownload(context, release);
    }

    public static boolean canInstall(@NonNull Context context) {
        return context.getPackageManager().canRequestPackageInstalls();
    }

    public static void openInstallSettings(@NonNull Activity activity) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()));
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException error) {
            activity.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
        }
    }

    /** 拉起系统安装器；成功后调用方应清除待安装记录。 */
    public static boolean launchInstaller(@NonNull Context context, @NonNull File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | IllegalArgumentException error) {
            return false;
        }
    }

    /**
     * 并发读取每条线路的前 96 KB，谁的实际吞吐最高就用谁。这样国内网络下
     * 会绕开被墙的直连和过慢的镜像，不需要用户手动选择或挂代理。
     */
    @NonNull
    static String chooseFastestSource(@NonNull List<String> candidates)
            throws IOException {
        ExecutorService pool = Executors.newFixedThreadPool(candidates.size(), runnable -> {
            Thread thread = new Thread(runnable, "update-probe");
            thread.setDaemon(true);
            return thread;
        });
        CompletionService<Probe> completion = new ExecutorCompletionService<>(pool);
        for (String candidate : candidates) {
            completion.submit(() -> probe(candidate));
        }
        List<Probe> probes = new ArrayList<>(candidates.size());
        long deadline = System.currentTimeMillis() + PROBE_BUDGET_MS;
        try {
            for (int i = 0; i < candidates.size(); i++) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    break;
                }
                Future<Probe> future;
                try {
                    future = completion.poll(remaining, TimeUnit.MILLISECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (future == null) {
                    break;
                }
                try {
                    Probe probe = future.get();
                    if (probe != null) {
                        probes.add(probe);
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (ExecutionException ignored) {
                    // 单个线路失败不影响其他线路。
                }
            }
        } finally {
            pool.shutdownNow();
        }
        Probe best = null;
        for (Probe probe : probes) {
            if (probe.bytes < PROBE_MIN_BYTES) {
                continue;
            }
            if (best == null || probe.speed() > best.speed()) {
                best = probe;
            }
        }
        if (best == null) {
            throw new IOException("更新线路都连不上，请检查网络后重试");
        }
        return best.url;
    }

    /** 读取文件开头并确认是 APK（ZIP 以 PK 开头），防止把镜像的 HTML 页面当成安装包。 */
    @Nullable
    private static Probe probe(@NonNull String url) {
        HttpURLConnection connection = null;
        long start = System.currentTimeMillis();
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(PROBE_CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(PROBE_READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Range", "bytes=0-" + (PROBE_SAMPLE_BYTES - 1));
            connection.setRequestProperty("User-Agent", "UNLOOP-Android-Updater");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK && code != 206) {
                return null;
            }
            try (InputStream input = connection.getInputStream()) {
                byte[] magic = new byte[2];
                int got = 0;
                while (got < magic.length) {
                    int read = input.read(magic, got, magic.length - got);
                    if (read < 0) {
                        return null;
                    }
                    got += read;
                }
                if (magic[0] != 'P' || magic[1] != 'K') {
                    return null;
                }
                int total = magic.length;
                byte[] buffer = new byte[16 * 1024];
                while (total < PROBE_SAMPLE_BYTES) {
                    int read = input.read(buffer, 0,
                            Math.min(buffer.length, PROBE_SAMPLE_BYTES - total));
                    if (read < 0) {
                        break;
                    }
                    total += read;
                    if (System.currentTimeMillis() - start > PROBE_BUDGET_MS) {
                        break;
                    }
                }
                if (total < PROBE_MIN_BYTES) {
                    return null;
                }
                return new Probe(url, total,
                        Math.max(1, System.currentTimeMillis() - start));
            }
        } catch (IOException | RuntimeException error) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** 一次线路探测的结果：读取字节数与耗时，用于比较吞吐。 */
    private static final class Probe {
        final String url;
        final long bytes;
        final long elapsedMs;

        Probe(@NonNull String url, long bytes, long elapsedMs) {
            this.url = url;
            this.bytes = bytes;
            this.elapsedMs = elapsedMs;
        }

        double speed() {
            return bytes / (double) elapsedMs;
        }
    }

    @NonNull
    private static String safeVersion(@NonNull String version) {
        String safe = version.replaceAll("[^0-9A-Za-z._-]", "_");
        return safe.isEmpty() ? "latest" : safe;
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
