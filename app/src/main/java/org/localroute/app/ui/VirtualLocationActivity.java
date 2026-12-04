package org.localroute.app.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.localroute.app.BuildConfig;
import org.localroute.app.R;
import org.localroute.app.campus.CampusFormat;
import org.localroute.app.campus.CampusGeo;
import org.localroute.app.databinding.ActivityVirtualLocationBinding;
import org.localroute.app.databinding.DialogMapPointsBinding;
import org.localroute.app.diagnostics.DiagnosticLog;
import org.localroute.app.diagnostics.SystemLocationReader;
import org.localroute.app.map.AmapRouteMapView;
import org.localroute.app.map.MapBackendPolicy;
import org.localroute.app.map.MapPoint;
import org.localroute.app.map.MapPointCodec;
import org.localroute.app.map.MapPointStore;
import org.localroute.app.map.RouteMapController;
import org.localroute.app.map.RouteMapHost;
import org.localroute.app.overlay.OverlayHost;
import org.localroute.app.run.RunRequest;
import org.localroute.app.run.RunSnapshot;
import org.localroute.app.run.SimulationStateRepo;
import org.localroute.app.search.CoordinateInput;
import org.localroute.app.search.PhotonSearch;
import org.localroute.app.service.SimulationService;
import org.localroute.app.settings.SettingsInspector;
import org.localroute.core.GeoMath;
import org.localroute.core.GeoPoint;
import org.localroute.core.RunState;
import org.maplibre.android.MapLibre;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 独立虚拟定位页：只负责地图选点、地点搜索、单点保持与结束，不包含路线、圈数和配速。
 *
 * <p>与校园快跑共用服务里的单点会话；校园跑进行中时本页只展示状态，
 * 不提供开始/结束按钮，避免在另一处悄悄结束跑圈。
 */
public final class VirtualLocationActivity extends AppCompatActivity {

    /** 首页/提醒卡「定位到教室」带过来的目标点；不带这两个值时页面照旧从当前位置或空状态开始。 */
    public static final String EXTRA_TARGET_LAT = "org.localroute.app.extra.VIRTUAL_TARGET_LAT";
    public static final String EXTRA_TARGET_LON = "org.localroute.app.extra.VIRTUAL_TARGET_LON";
    /** 目标点的说明（如「教6 · 第3节 高等数学」）；只用于页面提示，不参与定位。 */
    public static final String EXTRA_TARGET_LABEL = "org.localroute.app.extra.VIRTUAL_TARGET_LABEL";
    /** true 表示打开页面后直接开始单点保持，不必再按一次「开始定位」。 */
    public static final String EXTRA_AUTO_START = "org.localroute.app.extra.VIRTUAL_AUTO_START";

    private static final long SEARCH_DEBOUNCE_MS = 350L;
    private static final long LOCATE_TIMEOUT_MS = 8_000L;

    /**
     * 带目标点打开本页的 intent。
     *
     * @param autoStart true 时页面就绪后直接开始保持；目标说明只在页面上展示
     */
    @NonNull
    public static Intent intentFor(@NonNull Context context, @NonNull GeoPoint target,
                                   @Nullable String label, boolean autoStart) {
        Intent intent = new Intent(context, VirtualLocationActivity.class);
        intent.putExtra(EXTRA_TARGET_LAT, target.latitude());
        intent.putExtra(EXTRA_TARGET_LON, target.longitude());
        if (label != null && !label.isEmpty()) {
            intent.putExtra(EXTRA_TARGET_LABEL, label);
        }
        intent.putExtra(EXTRA_AUTO_START, autoStart);
        return intent;
    }

    private ActivityVirtualLocationBinding binding;
    @Nullable
    private RouteMapHost mapHost;

    private RunSnapshot snapshot;
    @Nullable
    private GeoPoint target;
    /**
     * 单点保持中新选的点：先记在这儿，确认后才发给服务。
     *
     * <p>正在被其他应用读取的位置不该被一次误触挪走，所以「选点」与「生效」分开。
     */
    @Nullable
    private GeoPoint pendingTarget;
    private boolean initialFocusDone;
    private boolean pendingStart;
    private boolean pendingLocate;
    private boolean startRequested;
    /** 搜索模式：地图与选点信息让位，结果列表占满剩余空间，键盘弹出时仍可见。 */
    private boolean searchMode;
    /** 首页/提醒卡带过来的目标说明，如「教6 · 第3节 高等数学」；只在页面上展示。 */
    @Nullable
    private String incomingLabel;
    /** 页面就绪后是否自动开始保持（「一键定位到教室」，不必再按一次按钮）。 */
    private boolean autoStartPending;
    private ActivityResultLauncher<String[]> permissionLauncher;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private final Runnable searchRunnable =
            () -> executeSearch(binding.inputPlaceSearch.getText().toString().trim());
    private int searchGeneration;
    private List<PhotonSearch.Place> lastSearchResults = Collections.emptyList();
    /** 当前结果列表是「粘贴识别」出来的，用来换掉底图来源那行说明。 */
    private boolean coordinateHit;

    @Nullable
    private GeoPoint cachedDeviceLocation;
    private int locateGeneration;
    @Nullable
    private LocationManager liveLocationManager;
    @Nullable
    private LocationListener liveLocationListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // MapLibre 要求在使用 MapView 之前完成初始化。
        MapLibre.getInstance(this);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        binding = ActivityVirtualLocationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissionResult);
        binding.buttonVirtualBack.setOnClickListener(v -> {
            if (searchMode) {
                dismissSearchMode();
            } else {
                finish();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (searchMode) {
                    dismissSearchMode();
                    return;
                }
                if (pendingTarget != null) {
                    // 返回键先放弃待确认的点，而不是带着一个没生效的选择退出页面。
                    dropPendingTarget();
                    return;
                }
                finish();
            }
        });
        binding.textMapLayer.setOnClickListener(v -> showMapLayerDialog());
        binding.buttonVirtualMain.setOnClickListener(v -> onMainAction());
        binding.buttonLocateNow.setOnClickListener(v -> locateNow());
        binding.buttonMapPoints.setOnClickListener(v -> showMapPointsSheet());
        binding.buttonPendingConfirm.setOnClickListener(v -> confirmPendingTarget());
        binding.buttonPendingCancel.setOnClickListener(v -> dropPendingTarget());
        binding.inputPlaceSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                scheduleSearch();
            }
        });
        binding.inputPlaceSearch.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                mainHandler.removeCallbacks(searchRunnable);
                executeSearch(binding.inputPlaceSearch.getText().toString().trim());
                hideKeyboard();
                return true;
            }
            return false;
        });
        binding.inputPlaceSearch.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && !lastSearchResults.isEmpty()) {
                renderSearchResults(lastSearchResults);
            }
        });

        snapshot = SimulationStateRepo.get().current();
        if (snapshot.isActive() && snapshot.singlePoint() && snapshot.hasPosition()) {
            target = new GeoPoint(snapshot.latitude(), snapshot.longitude());
        }
        applyIncomingTarget();
        if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            GeoPoint cached = readCachedRealLocation();
            if (cached != null) {
                cachedDeviceLocation = cached;
            }
        }
        setupMap();
        render();
        SimulationStateRepo.get().snapshot().observe(this, this::onSnapshot);
    }

    // ---------------------------------------------------------------- 地图

    private void setupMap() {
        RouteMapController.OnMapClickListener listener = point -> {
            hideSearchResults();
            hideKeyboard();
            // 保持中会走「待确认」，界面靠确认条说话，这里不再提示已发送。
            applyPoint(point);
        };
        MapBackendPolicy.Decision backend = MapBackendPolicy.choose(
                BuildConfig.AMAP_KEY, Arrays.asList(Build.SUPPORTED_ABIS));
        DiagnosticLog.info("虚拟定位地图引擎：" + backend.reason());
        if (backend.usesAmapSdk()) {
            binding.mapView.setVisibility(View.GONE);
            try {
                mapHost = new AmapRouteMapView(this, binding.mapContainer, listener);
            } catch (Throwable error) {
                DiagnosticLog.warn("高德 SDK 初始化失败，改用栅格瓦片底图：" + error);
                binding.mapView.setVisibility(View.VISIBLE);
            }
        }
        if (mapHost == null) {
            mapHost = RouteMapController.attach(binding.mapView, listener);
        }
        renderMapLayerLabel(mapHost.baseLayer());
        mapHost.registerGestureListener();
        mapHost.setStatusListener(message -> {
            if (message == null || message.isEmpty()) {
                binding.textMapStatus.setVisibility(View.GONE);
                if (!initialFocusDone) {
                    initialFocusDone = true;
                    GeoPoint focus = target != null ? target
                            : new GeoPoint(CampusGeo.ANCHOR_LAT, CampusGeo.ANCHOR_LON);
                    mapHost.focusOn(focus);
                    maybeAutoStart();
                }
            } else {
                binding.textMapStatus.setText(message);
                binding.textMapStatus.setVisibility(View.VISIBLE);
            }
        });
    }

    private void showMapLayerDialog() {
        if (mapHost == null) {
            return;
        }
        CharSequence[] labels = new CharSequence[]{
                getString(R.string.campus_map_layer_standard),
                getString(R.string.campus_map_layer_satellite)};
        int checked = mapHost.baseLayer() == RouteMapHost.BaseLayer.SATELLITE ? 1 : 0;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.campus_map_layer_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    RouteMapHost.BaseLayer layer = which == 1
                            ? RouteMapHost.BaseLayer.SATELLITE
                            : RouteMapHost.BaseLayer.STANDARD;
                    mapHost.setBaseLayer(layer);
                    renderMapLayerLabel(layer);
                    dialog.dismiss();
                    toast(getString(R.string.campus_map_layer_switched, labels[which]));
                })
                .setNegativeButton(R.string.campus_cancel, null)
                .show();
    }

    private void renderMapLayerLabel(RouteMapHost.BaseLayer layer) {
        boolean satellite = layer != RouteMapHost.BaseLayer.STANDARD;
        int label = satellite
                ? R.string.campus_map_layer_satellite
                : R.string.campus_map_layer_standard;
        binding.textMapLayer.setText(label);
        binding.textMapLayer.setContentDescription(
                getString(R.string.campus_map_layer_action, getString(label)));
    }

    /** 选点统一入口：跑圈中拒绝，单点保持中先记成「待确认」，空闲时只预览。 */
    private boolean applyPoint(GeoPoint point) {
        return applyPoint(point, true);
    }

    /** 「定位到实际位置」这类明确命令不受待确认约束：本来就是用户主动要求挪的。 */
    private boolean applyPointNow(GeoPoint point) {
        return applyPoint(point, false);
    }

    private boolean applyPoint(GeoPoint point, boolean askBeforeMoving) {
        boolean hold = snapshot.isActive() && snapshot.singlePoint();
        if (snapshot.isActive() && !hold) {
            toast(getString(R.string.virtual_status_route_active));
            return false;
        }
        if (hold && askBeforeMoving) {
            // 保持中的位置正被别的应用读取，一次误触不该把它挪走。
            pendingTarget = point;
            if (mapHost != null) {
                mapHost.focusOn(point);
            }
            render();
            return true;
        }
        target = point;
        pendingTarget = null;
        if (mapHost != null) {
            mapHost.renderRunner(point);
            mapHost.focusOn(point);
        }
        if (hold) {
            SimulationService.teleportTo(this, point);
        }
        render();
        return true;
    }

    /**
     * 首页「即将上课」或课前提醒带过来的目标点。
     *
     * <p>只走 {@link #applyPoint(GeoPoint, boolean)}：空闲时只是预览，不会自己开始定位；
     * 已经有单点保持时记成「待确认」，与用户在地图上点一下完全一致——
     * 正在被其他应用读取的位置不该因为一次外部跳转就被挪走。
     */
    private void applyIncomingTarget() {
        Intent intent = getIntent();
        if (intent == null
                || !intent.hasExtra(EXTRA_TARGET_LAT)
                || !intent.hasExtra(EXTRA_TARGET_LON)) {
            return;
        }
        double latitude = intent.getDoubleExtra(EXTRA_TARGET_LAT, Double.NaN);
        double longitude = intent.getDoubleExtra(EXTRA_TARGET_LON, Double.NaN);
        if (Double.isNaN(latitude) || Double.isNaN(longitude)) {
            return;
        }
        GeoPoint point;
        try {
            point = new GeoPoint(latitude, longitude);
        } catch (IllegalArgumentException invalid) {
            DiagnosticLog.warn("虚拟定位收到非法目标点：" + latitude + "," + longitude);
            return;
        }
        String label = intent.getStringExtra(EXTRA_TARGET_LABEL);
        incomingLabel = label == null || label.isEmpty() ? null : label;
        autoStartPending = intent.getBooleanExtra(EXTRA_AUTO_START, false) && !snapshot.isActive();
        applyPoint(point, true);
    }

    /** 地图第一帧就绪后再自动开始，避免底图还没准备好就发定位命令。 */
    private void maybeAutoStart() {
        if (!autoStartPending) {
            return;
        }
        autoStartPending = false;
        if (snapshot.isActive() || target == null) {
            return;
        }
        startHold();
    }

    private void confirmPendingTarget() {
        if (pendingTarget == null) {
            return;
        }
        if (applyPointNow(pendingTarget)) {
            toast(getString(R.string.virtual_pending_applied));
        }
    }

    private void dropPendingTarget() {
        if (pendingTarget == null) {
            return;
        }
        pendingTarget = null;
        render();
    }

    // ---------------------------------------------------------------- 常用点位收藏

    /**
     * 收藏点位列表：点一行就把选点移到那里，「收藏当前地图中心」把镜头对准的位置记下来。
     *
     * <p>重命名与删除放在横向滑动出来的按钮里，和路线列表一致：轻触只做选中，
     * 销毁性动作不该出现在最容易误碰的位置。
     */
    private void showMapPointsSheet() {
        DialogMapPointsBinding sheet = DialogMapPointsBinding.inflate(getLayoutInflater());
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        for (MapPoint point : MapPointStore.load(this)) {
            addMapPointRow(sheet.pointList, point, dialog);
        }
        fitMapPointList(sheet.pointsScroll, sheet.textNoPoints);
        sheet.buttonSaveCenter.setOnClickListener(v -> {
            dialog.dismiss();
            saveMapCenterAsPoint();
        });
        sheet.buttonClosePoints.setOnClickListener(v -> dialog.dismiss());
        WindowInsetsCompat activityInsets = ViewCompat.getRootWindowInsets(binding.getRoot());
        final Insets activityBars = activityInsets == null ? Insets.NONE
                : activityInsets.getInsets(WindowInsetsCompat.Type.systemBars());
        sheet.getRoot().setPadding(dp(20) + activityBars.left, dp(18),
                dp(20) + activityBars.right, dp(12) + activityBars.bottom);
        ViewCompat.setOnApplyWindowInsetsListener(sheet.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(dp(20) + Math.max(bars.left, activityBars.left), dp(18),
                    dp(20) + Math.max(bars.right, activityBars.right),
                    dp(12) + Math.max(bars.bottom, activityBars.bottom));
            return insets;
        });
        dialog.setContentView(sheet.getRoot());
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
        ViewCompat.requestApplyInsets(sheet.getRoot());
    }

    /**
     * 列表高度跟当前条数走：收藏多了在列表内部滚动，底部两个按钮始终露在外面（算法与路线列表一致）；
     * 没有收藏时换成提示文案。
     */
    private void fitMapPointList(ViewGroup scroll, View emptyText) {
        int count = MapPointStore.load(this).size();
        boolean empty = count == 0;
        scroll.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            return;
        }
        int available = getResources().getDisplayMetrics().heightPixels;
        WindowInsetsCompat windowInsets = ViewCompat.getRootWindowInsets(binding.getRoot());
        if (windowInsets != null) {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            available -= bars.top + bars.bottom;
        }
        int maxListHeight = Math.max(dp(100), Math.min(dp(380), available - dp(240)));
        ViewGroup.LayoutParams scrollParams = scroll.getLayoutParams();
        scrollParams.height = Math.min(count * dp(66), maxListHeight);
        scroll.setLayoutParams(scrollParams);
    }

    private void addMapPointRow(LinearLayout list, MapPoint point, BottomSheetDialog dialog) {
        boolean selected = target != null
                && target.isNear(point.point(), MapPointStore.DUPLICATE_METERS);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(dp(6), dp(13), dp(6), dp(13));
        // 内容层必须不透明，收起时才会盖住下面的滑动按钮。
        android.graphics.drawable.GradientDrawable base =
                new android.graphics.drawable.GradientDrawable();
        base.setColor(ContextCompat.getColor(this, R.color.campus_row_bg));
        content.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x1F000000), base, null));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText(point.name());
        title.setTextColor(ContextCompat.getColor(this, R.color.campus_ink));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        texts.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText(point.point().format());
        subtitle.setTextColor(ContextCompat.getColor(this, R.color.campus_muted));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        texts.addView(subtitle);
        content.addView(texts);

        TextView check = new TextView(this);
        check.setText(selected ? "✓" : "");
        check.setContentDescription(
                selected ? getString(R.string.campus_row_check) : null);
        check.setTextColor(ContextCompat.getColor(this, R.color.campus_mint_dark));
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        check.setTypeface(null, android.graphics.Typeface.BOLD);
        check.setPadding(dp(10), 0, dp(4), 0);
        content.addView(check);

        content.setOnClickListener(v -> {
            applyPoint(point.point());
            dialog.dismiss();
        });

        SwipeActionRow swipe = new SwipeActionRow(this);
        swipe.setContent(content);
        // 先加「重命名」再加「删除」：删除落在最右侧，离轻触选中的距离最远。
        swipe.addAction(getString(R.string.virtual_points_rename),
                ContextCompat.getColor(this, R.color.campus_mint_dark),
                () -> renameMapPoint(point, dialog));
        swipe.addAction(getString(R.string.campus_route_delete),
                ContextCompat.getColor(this, R.color.campus_danger),
                () -> deleteMapPoint(point, dialog, swipe));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(2);
        list.addView(swipe, rowParams);
    }

    private void saveMapCenterAsPoint() {
        GeoPoint center = mapHost == null ? null : mapHost.cameraCenter();
        if (center == null) {
            toast(getString(R.string.virtual_points_no_center));
            return;
        }
        promptMapPointName(center, null);
    }

    private void renameMapPoint(MapPoint point, BottomSheetDialog dialog) {
        dialog.dismiss();
        promptMapPointName(point.point(), point);
    }

    /**
     * 收藏/重命名共用一个输入框。
     *
     * <p>{@code existing} 为 null 表示新增：坐标重复或已达上限时只提示，不写存储。
     */
    private void promptMapPointName(GeoPoint point, @Nullable MapPoint existing) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setHint(R.string.virtual_points_name_hint);
        input.setText(existing == null ? "" : existing.name());
        input.setSelection(input.getText().length());
        FrameLayout container = new FrameLayout(this);
        container.setPadding(dp(20), dp(8), dp(20), 0);
        container.addView(input);

        AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(existing == null
                        ? R.string.virtual_points_name_title : R.string.virtual_points_rename_title)
                .setMessage(point.format())
                .setView(container)
                .setPositiveButton(R.string.campus_save, null)
                .setNegativeButton(R.string.campus_cancel, null)
                .create();
        dialog.setOnShowListener(ignored ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String name = input.getText().toString().trim();
                    if (existing == null) {
                        MapPointStore.AddResult result =
                                MapPointStore.add(this, name, point, System.currentTimeMillis());
                        if (result == MapPointStore.AddResult.DUPLICATE) {
                            toast(getString(R.string.virtual_points_duplicate));
                            return;
                        }
                        if (result == MapPointStore.AddResult.LIMIT) {
                            toast(getString(R.string.virtual_points_limit, MapPointCodec.MAX_POINTS));
                            return;
                        }
                        dialog.dismiss();
                        toast(getString(R.string.virtual_points_saved, MapPoint.displayName(name)));
                        showMapPointsSheet();
                        return;
                    }
                    MapPointStore.rename(this, existing.id(), name);
                    dialog.dismiss();
                    toast(getString(R.string.virtual_points_renamed, MapPoint.displayName(name)));
                    showMapPointsSheet();
                }));
        dialog.show();
    }

    private void deleteMapPoint(MapPoint point, BottomSheetDialog dialog, SwipeActionRow row) {
        MapPointStore.remove(this, point.id());
        // 弹层留在原地，只淡出这一行；淡完再按新条数收窄列表或换成空态。
        // Toast 放在淡出之后：它占主线程，夹在中间会让行先变透明、过半秒才收起。
        FinmoriMotion.fadeAndRemove(row, () -> {
            fitMapPointList(dialog.findViewById(R.id.pointsScroll), dialog.findViewById(R.id.textNoPoints));
            toast(getString(R.string.virtual_points_deleted, point.name()));
        });
    }

    // ---------------------------------------------------------------- 地点搜索

    private void scheduleSearch() {
        mainHandler.removeCallbacks(searchRunnable);
        String query = binding.inputPlaceSearch.getText().toString().trim();
        if (query.length() < 2) {
            ++searchGeneration;
            lastSearchResults = Collections.emptyList();
            hideSearchResults();
            return;
        }
        CoordinateInput.Hit pasted = CoordinateInput.parse(query);
        if (pasted != null) {
            // 认得出坐标就不必联网：直接给一条结果，用户点它即完成选点。
            ++searchGeneration;
            coordinateHit = true;
            lastSearchResults = Collections.singletonList(CoordinateInput.toPlace(pasted,
                    getString(R.string.virtual_coord_name),
                    getString(pasted.converted()
                            ? R.string.virtual_coord_source_gcj
                            : R.string.virtual_coord_source_wgs)));
            renderSearchResults(lastSearchResults);
            return;
        }
        coordinateHit = false;
        mainHandler.postDelayed(searchRunnable, SEARCH_DEBOUNCE_MS);
    }

    private void executeSearch(String query) {
        if (query.length() < 2) {
            return;
        }
        final int generation = ++searchGeneration;
        showSearchStatus(getString(R.string.virtual_search_searching));
        searchExecutor.execute(() -> {
            List<PhotonSearch.Place> results;
            boolean failed = false;
            try {
                results = PhotonSearch.search(query);
            } catch (Exception error) {
                DiagnosticLog.warn("地点搜索失败：" + error);
                results = Collections.emptyList();
                failed = true;
            }
            List<PhotonSearch.Place> parsed = results;
            boolean error = failed;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || generation != searchGeneration) {
                    return;
                }
                if (error) {
                    showSearchStatus(getString(R.string.virtual_search_failed));
                    return;
                }
                lastSearchResults = parsed;
                if (parsed.isEmpty()) {
                    showSearchStatus(getString(R.string.virtual_search_empty));
                    return;
                }
                renderSearchResults(parsed);
            });
        });
    }

    private void renderSearchResults(List<PhotonSearch.Place> places) {
        enterSearchMode();
        binding.textSearchStatus.setVisibility(View.GONE);
        binding.textSearchAttribution.setVisibility(View.VISIBLE);
        binding.textSearchAttribution.setText(getString(coordinateHit
                ? R.string.virtual_search_attr_coordinate : R.string.virtual_search_attribution));
        LinearLayout container = binding.searchResultsContainer;
        container.removeAllViews();
        GeoPoint origin = cachedDeviceLocation != null ? cachedDeviceLocation
                : mapHost != null ? mapHost.cameraCenter() : null;
        for (int i = 0; i < places.size(); i++) {
            PhotonSearch.Place place = places.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            setSelectableBackground(row);

            TextView name = new TextView(this);
            name.setText(place.name());
            name.setTextColor(ContextCompat.getColor(this, R.color.campus_ink));
            name.setTextSize(14f);
            name.setTypeface(null, android.graphics.Typeface.BOLD);
            row.addView(name);

            String detail = place.address();
            if (origin != null) {
                double distance = GeoMath.distanceMeters(origin, place.point());
                String distanceText = getString(R.string.virtual_distance,
                        CampusFormat.lapMeters(distance));
                detail = detail.isEmpty() ? distanceText : detail + " · " + distanceText;
            }
            if (!detail.isEmpty()) {
                TextView address = new TextView(this);
                address.setText(detail);
                address.setTextColor(ContextCompat.getColor(this, R.color.campus_muted));
                address.setTextSize(11f);
                address.setPadding(0, dp(2), 0, 0);
                row.addView(address);
            }
            row.setOnClickListener(view -> selectSearchResult(place));
            container.addView(row);
            if (i < places.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(ContextCompat.getColor(this, R.color.fm_border));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                params.setMarginStart(dp(8));
                container.addView(divider, params);
            }
        }
    }

    private void selectSearchResult(PhotonSearch.Place place) {
        applyPoint(place.point());
        hideSearchResults();
        hideKeyboard();
        binding.inputPlaceSearch.clearFocus();
    }

    private void showSearchStatus(String message) {
        enterSearchMode();
        binding.textSearchStatus.setVisibility(View.VISIBLE);
        binding.textSearchStatus.setText(message);
        binding.textSearchAttribution.setVisibility(View.GONE);
        binding.searchResultsContainer.removeAllViews();
    }

    /** 进入搜索模式：收起地图与选点信息，把纵向空间留给结果列表。 */
    private void enterSearchMode() {
        if (searchMode) {
            return;
        }
        searchMode = true;
        binding.mapContainer.setVisibility(View.GONE);
        binding.textVirtualStatus.setVisibility(View.GONE);
        binding.textVirtualTarget.setVisibility(View.GONE);
        binding.textVirtualHintInfo.setVisibility(View.GONE);
        binding.buttonVirtualMain.setVisibility(View.GONE);
        binding.pendingBar.setVisibility(View.GONE);
        binding.cardSearchResults.setVisibility(View.VISIBLE);
    }

    private void exitSearchMode() {
        if (!searchMode) {
            return;
        }
        searchMode = false;
        binding.cardSearchResults.setVisibility(View.GONE);
        binding.mapContainer.setVisibility(View.VISIBLE);
        binding.textVirtualStatus.setVisibility(View.VISIBLE);
        binding.textVirtualTarget.setVisibility(View.VISIBLE);
        binding.textVirtualHintInfo.setVisibility(View.VISIBLE);
        binding.buttonVirtualMain.setVisibility(View.VISIBLE);
        render();
    }

    private void hideSearchResults() {
        // 让在途搜索的结果失效，避免用户离开搜索态后结果又被重新弹回。
        ++searchGeneration;
        exitSearchMode();
        binding.textSearchStatus.setVisibility(View.GONE);
        binding.textSearchAttribution.setVisibility(View.GONE);
        binding.searchResultsContainer.removeAllViews();
    }

    /** 返回键/左上角返回：先退出搜索态，再回到地图，不直接离开页面。 */
    private void dismissSearchMode() {
        hideSearchResults();
        hideKeyboard();
        binding.inputPlaceSearch.clearFocus();
    }

    // ---------------------------------------------------------------- 回到实际位置

    private void locateNow() {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            pendingLocate = true;
            toast(getString(R.string.campus_locate_permission));
            permissionLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION});
            return;
        }
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null || !manager.isLocationEnabled()) {
            GeoPoint cached = cachedDeviceLocation;
            if (cached != null && snapshot.isActive() && snapshot.singlePoint()
                    && applyPoint(cached)) {
                toast(getString(R.string.virtual_locate_cached));
            } else {
                toast(getString(R.string.campus_locate_off));
            }
            return;
        }
        GeoPoint cached = readCachedRealLocation();
        if (cached != null) {
            cachedDeviceLocation = cached;
            if (applyPointNow(cached)) {
                toast(getString(snapshot.isActive() && snapshot.singlePoint()
                        ? R.string.virtual_locate_moved : R.string.campus_locate_device));
            }
            return;
        }
        if (snapshot.isActive() && snapshot.singlePoint()) {
            if (cachedDeviceLocation != null && applyPoint(cachedDeviceLocation)) {
                toast(getString(R.string.virtual_locate_cached));
            } else {
                toast(getString(R.string.virtual_locate_unavailable));
            }
            return;
        }
        requestLiveLocation(manager);
    }

    private void requestLiveLocation(LocationManager manager) {
        final int generation = ++locateGeneration;
        toast(getString(R.string.campus_locate_searching));
        mainHandler.postDelayed(() -> onLocateTimeout(generation), LOCATE_TIMEOUT_MS);
        String provider = manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                manager.getCurrentLocation(provider, null, getMainExecutor(),
                        location -> onLiveLocation(generation, location));
            } catch (SecurityException | IllegalArgumentException error) {
                DiagnosticLog.warn("回到实际位置失败：" + error);
                onLocateTimeout(generation);
            }
            return;
        }
        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location location) {
                onLiveLocation(generation, location);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(@NonNull String provider) {
            }

            @Override
            public void onProviderDisabled(@NonNull String provider) {
                onLocateTimeout(generation);
            }
        };
        try {
            manager.requestSingleUpdate(provider, listener, getMainLooper());
            liveLocationManager = manager;
            liveLocationListener = listener;
        } catch (SecurityException | IllegalArgumentException error) {
            DiagnosticLog.warn("回到实际位置失败：" + error);
            onLocateTimeout(generation);
        }
    }

    private void onLiveLocation(int generation, @Nullable Location location) {
        if (generation != locateGeneration) {
            return;
        }
        locateGeneration++;
        clearLiveLocation();
        if (location == null || isMockLocation(location)) {
            onLocateFailed();
            return;
        }
        cachedDeviceLocation = new GeoPoint(location.getLatitude(), location.getLongitude());
        boolean hold = snapshot.isActive() && snapshot.singlePoint();
        if (applyPointNow(cachedDeviceLocation)) {
            toast(getString(hold ? R.string.virtual_locate_moved : R.string.campus_locate_device));
            hideSearchResults();
        }
    }

    private void onLocateTimeout(int generation) {
        if (generation != locateGeneration) {
            return;
        }
        locateGeneration++;
        clearLiveLocation();
        onLocateFailed();
    }

    private void onLocateFailed() {
        if (snapshot.isActive() && snapshot.singlePoint()) {
            if (cachedDeviceLocation != null && applyPoint(cachedDeviceLocation)) {
                toast(getString(R.string.virtual_locate_cached));
            } else {
                toast(getString(R.string.virtual_locate_unavailable));
            }
        } else {
            toast(getString(R.string.virtual_locate_failed));
        }
    }

    @Nullable
    private GeoPoint readCachedRealLocation() {
        SystemLocationReader.Probe best = null;
        for (SystemLocationReader.Probe probe : SystemLocationReader.readAll(this)) {
            if (!probe.hasFix() || probe.markedMock()) {
                continue;
            }
            if (best == null || probe.ageMillis() < best.ageMillis()) {
                best = probe;
            }
        }
        return best == null ? null : best.point();
    }

    private boolean isMockLocation(Location location) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return location.isMock();
        }
        return location.isFromMockProvider();
    }

    private void clearLiveLocation() {
        if (liveLocationManager != null && liveLocationListener != null) {
            try {
                liveLocationManager.removeUpdates(liveLocationListener);
            } catch (RuntimeException ignored) {
            }
        }
        liveLocationManager = null;
        liveLocationListener = null;
    }

    // ---------------------------------------------------------------- 状态与操作

    private void onSnapshot(RunSnapshot next) {
        snapshot = next;
        startRequested = false;
        if (pendingTarget != null && !(next.isActive() && next.singlePoint())) {
            // 保持已经停了，「别挪动正在生效的位置」这条约束就不成立了，
            // 待确认直接变成预览点，用户接着按「开始定位」用的就是它。
            target = pendingTarget;
            pendingTarget = null;
        }
        if (next.isActive() && next.hasPosition()) {
            GeoPoint point = new GeoPoint(next.latitude(), next.longitude());
            if (next.singlePoint()) {
                target = point;
            }
            if (mapHost != null) {
                mapHost.renderRunner(point);
            }
        }
        render();
    }

    private void render() {
        boolean active = snapshot.isActive();
        boolean routeActive = active && !snapshot.singlePoint();
        boolean holdActive = active && snapshot.singlePoint();
        boolean starting = startRequested || snapshot.state() == RunState.STARTING;
        boolean paused = holdActive && snapshot.state() == RunState.PAUSED;
        boolean error = snapshot.state() == RunState.ERROR;

        if (routeActive) {
            binding.textVirtualStatus.setText(R.string.virtual_status_route_active);
        } else if (starting) {
            binding.textVirtualStatus.setText(R.string.virtual_status_starting);
        } else if (error) {
            String message = snapshot.errorMessage();
            binding.textVirtualStatus.setText(getString(R.string.virtual_status_error,
                    message == null || message.isEmpty() ? getString(R.string.placeholder) : message));
        } else if (paused) {
            binding.textVirtualStatus.setText(R.string.virtual_status_paused);
        } else if (holdActive) {
            binding.textVirtualStatus.setText(R.string.virtual_status_holding);
        } else if (target != null) {
            binding.textVirtualStatus.setText(R.string.virtual_status_selected);
        } else {
            binding.textVirtualStatus.setText(R.string.virtual_status_idle);
        }

        binding.textVirtualHint.setText(pendingTarget != null ? R.string.virtual_hint_pending
                : holdActive ? R.string.virtual_hint_move : R.string.virtual_hint);
        binding.textVirtualHint.setVisibility(routeActive ? View.GONE : View.VISIBLE);
        // 从首页/提醒卡进来时说明这个点是按哪节课选的，用户不必再自己核对坐标。
        boolean showSpot = incomingLabel != null && !routeActive;
        binding.textSpotLabel.setText(incomingLabel == null ? ""
                : getString(R.string.virtual_spot_incoming, incomingLabel));
        binding.textSpotLabel.setVisibility(showSpot ? View.VISIBLE : View.GONE);
        if (pendingTarget != null && target != null) {
            binding.textVirtualTarget.setText(getString(R.string.virtual_target_pending,
                    CampusFormat.coordinates(target.latitude(), target.longitude()),
                    CampusFormat.coordinates(pendingTarget.latitude(), pendingTarget.longitude())));
        } else {
            binding.textVirtualTarget.setText(target == null
                    ? getString(R.string.virtual_target_none)
                    : getString(R.string.virtual_target, CampusFormat.coordinates(
                    target.latitude(), target.longitude())));
        }
        binding.textCoordinates.setText(target == null
                ? getString(R.string.placeholder)
                : CampusFormat.coordinates(target.latitude(), target.longitude()));
        binding.pendingBar.setVisibility(pendingTarget == null ? View.GONE : View.VISIBLE);
        if (mapHost != null) {
            // 待生效的点用「起点」样式画出来，正在生效的位置仍由跑者标记表示。
            mapHost.renderRoute(pendingTarget == null ? Collections.emptyList()
                    : Collections.singletonList(pendingTarget), false, true);
        }

        if (routeActive) {
            setMainButton(R.string.virtual_route_active_button, false);
        } else if (starting) {
            setMainButton(R.string.virtual_starting, false);
        } else if (holdActive) {
            setMainButton(paused ? R.string.virtual_resume : R.string.virtual_stop, true);
        } else {
            setMainButton(error ? R.string.virtual_retry : R.string.virtual_start, target != null);
        }
    }

    private void setMainButton(int textRes, boolean enabled) {
        binding.buttonVirtualMain.setText(textRes);
        binding.buttonVirtualMain.setEnabled(enabled);
    }

    private void onMainAction() {
        if (snapshot.isActive() && !snapshot.singlePoint()) {
            return;
        }
        if (snapshot.isActive() && snapshot.singlePoint()) {
            if (snapshot.state() == RunState.PAUSED) {
                SimulationService.resume(this);
            } else {
                SimulationService.stop(this);
                toast(getString(R.string.campus_stopping));
            }
            return;
        }
        if (target == null) {
            toast(getString(R.string.virtual_need_target));
            return;
        }
        startHold();
    }

    private void startHold() {
        List<String> needed = neededPermissions();
        if (!needed.isEmpty()) {
            pendingStart = true;
            toast(getString(R.string.campus_permission_needed));
            permissionLauncher.launch(needed.toArray(new String[0]));
            return;
        }
        ensureMockReady(this::beginHold);
    }

    private void beginHold() {
        if (snapshot.isActive()) {
            toast(getString(R.string.campus_toast_existing));
            return;
        }
        GeoPoint point = target;
        if (point == null) {
            toast(getString(R.string.virtual_need_target));
            return;
        }
        if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            GeoPoint cached = readCachedRealLocation();
            if (cached != null) {
                cachedDeviceLocation = cached;
            }
        }
        startRequested = true;
        render();
        SimulationService.start(this, RunRequest.createSinglePoint(point));
        toast(getString(R.string.campus_toast_starting));
    }

    private void onPermissionResult(java.util.Map<String, Boolean> result) {
        boolean fineGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION);
        boolean wantedStart = pendingStart;
        boolean wantedLocate = pendingLocate;
        pendingStart = false;
        pendingLocate = false;
        if (!fineGranted) {
            if (wantedStart) {
                toast(getString(R.string.campus_permission_missing));
            }
            if (wantedLocate) {
                toast(getString(R.string.campus_locate_permission));
            }
            return;
        }
        if (wantedStart) {
            ensureMockReady(this::beginHold);
        }
        if (wantedLocate) {
            locateNow();
        }
    }

    private List<String> neededPermissions() {
        List<String> needed = new ArrayList<>();
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return needed;
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureMockReady(Runnable onReady) {
        SettingsInspector.MockProbeResult probe = SettingsInspector.probeMockProvider(this);
        if (probe == SettingsInspector.MockProbeResult.ALLOWED
                || probe == SettingsInspector.MockProbeResult.ALLOWED_AFTER_CLEANUP) {
            onReady.run();
            return;
        }
        String message;
        if (probe == SettingsInspector.MockProbeResult.DENIED) {
            message = getString(R.string.virtual_mock_denied);
        } else if (probe == SettingsInspector.MockProbeResult.PROVIDER_UNSUPPORTED) {
            message = getString(R.string.virtual_mock_unsupported);
        } else {
            message = getString(R.string.virtual_mock_unavailable);
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.virtual_cannot_start)
                .setMessage(message)
                .setPositiveButton(R.string.virtual_settings_check, (dialog, which) ->
                        startActivity(new Intent(this, SettingsCheckActivity.class)))
                .setNegativeButton(R.string.campus_cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- 小工具与生命周期

    private void setSelectableBackground(View view) {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true)) {
            view.setBackgroundResource(value.resourceId);
        }
    }

    private void hideKeyboard() {
        InputMethodManager manager = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) {
            manager.hideSoftInputFromWindow(binding.inputPlaceSearch.getWindowToken(), 0);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mapHost != null) {
            mapHost.onStart();
        }
        // 本页也是定位地图：可见时收起悬浮窗，避免挡住选点。
        OverlayHost.get(this).setRunMapVisible(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapHost != null) {
            mapHost.onResume();
        }
        render();
    }

    @Override
    protected void onPause() {
        if (mapHost != null) {
            mapHost.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (mapHost != null) {
            mapHost.onStop();
        }
        OverlayHost.get(this).setRunMapVisible(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        ++locateGeneration;
        ++searchGeneration;
        mainHandler.removeCallbacksAndMessages(null);
        clearLiveLocation();
        searchExecutor.shutdownNow();
        if (mapHost != null) {
            mapHost.onDestroy();
            mapHost = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mapHost != null) {
            mapHost.onSaveInstanceState(outState);
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapHost != null) {
            mapHost.onLowMemory();
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
