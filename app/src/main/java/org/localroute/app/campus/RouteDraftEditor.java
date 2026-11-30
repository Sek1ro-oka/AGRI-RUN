package org.localroute.app.campus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * 路线草稿编辑器：在航点列表上提供「选中 / 移动 / 删除 / 插入 / 撤销」单点操作。
 *
 * <p>撤销用快照栈记录每次改动前的完整航点列表，而不是只记录「新增的点」，因此移动、
 * 删除、插入之后点「撤销」仍能回到编辑前的状态；{@link #MAX_UNDO} 与溢出裁剪逻辑在此统一处理。
 *
 * <p>纯 Java、不依赖 Android，便于用普通 JUnit 覆盖单点编辑与撤销路径。
 */
public final class RouteDraftEditor {

    /** 撤销栈上限；超出后丢弃最旧的快照。 */
    public static final int MAX_UNDO = 200;

    private final List<CampusPoint> points = new ArrayList<>();
    private final Deque<List<CampusPoint>> undoStack = new ArrayDeque<>();
    private int selectedIndex = -1;

    /** 航点只读视图；调用方需要修改时自行复制。 */
    public List<CampusPoint> points() {
        return Collections.unmodifiableList(points);
    }

    public int size() {
        return points.size();
    }

    /** 当前选中的节点下标；-1 表示无选中。 */
    public int selectedIndex() {
        return selectedIndex;
    }

    /** 选中某个节点；下标非法时清空选中并返回 false。 */
    public boolean select(int index) {
        if (index < 0 || index >= points.size()) {
            selectedIndex = -1;
            return false;
        }
        selectedIndex = index;
        return true;
    }

    public void clearSelection() {
        selectedIndex = -1;
    }

    /** 追加节点；超过 {@code max} 时不改动并返回 false。 */
    public boolean addPoint(CampusPoint point, int max) {
        if (points.size() >= max) {
            return false;
        }
        snapshot();
        points.add(point);
        selectedIndex = -1;
        return true;
    }

    /** 移动选中节点到新位置；无选中时返回 false。 */
    public boolean moveSelected(CampusPoint point) {
        if (!hasSelection()) {
            return false;
        }
        snapshot();
        points.set(selectedIndex, point);
        selectedIndex = -1;
        return true;
    }

    /** 删除选中节点；无选中时返回 false。 */
    public boolean removeSelected() {
        if (!hasSelection()) {
            return false;
        }
        snapshot();
        points.remove(selectedIndex);
        selectedIndex = -1;
        return true;
    }

    /** 在选中节点之后插入；无选中或超过 {@code max} 时返回 false。 */
    public boolean insertAfterSelected(CampusPoint point, int max) {
        if (!hasSelection()) {
            return false;
        }
        if (points.size() >= max) {
            return false;
        }
        snapshot();
        points.add(selectedIndex + 1, point);
        selectedIndex = -1;
        return true;
    }

    /** 撤销最近一次改动；无可撤销时返回 false。 */
    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        List<CampusPoint> previous = undoStack.pop();
        points.clear();
        points.addAll(previous);
        selectedIndex = -1;
        return true;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /** 清空航点、撤销栈与选中态。 */
    public void clear() {
        points.clear();
        undoStack.clear();
        selectedIndex = -1;
    }

    /** 载入一组航点作为草稿基线（重新绘制已有路线）；清空撤销栈与选中态。 */
    public void load(List<CampusPoint> seed) {
        points.clear();
        if (seed != null) {
            points.addAll(seed);
        }
        undoStack.clear();
        selectedIndex = -1;
    }

    private boolean hasSelection() {
        return selectedIndex >= 0 && selectedIndex < points.size();
    }

    private void snapshot() {
        undoStack.push(new ArrayList<>(points));
        while (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
    }
}
