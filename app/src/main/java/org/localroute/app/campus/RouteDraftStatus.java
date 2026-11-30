package org.localroute.app.campus;

/**
 * 绘制过程中的草稿结论：把「节点数 + 实时圈长」翻译成界面能直接用的状态。
 *
 * <p>校验原本只在点「完成」时做一次，用户要点够一圈、再点完成才知道太短或太长。
 * 这里把同一套阈值（最少节点数、最短/最长圈长）搬到绘制过程中，让横幅边点边提示，
 * 判定顺序与 {@code finishDrawMode} 保持一致：先看节点，再看长度，最后才允许保存。
 */
public enum RouteDraftStatus {

    /** 一个节点都还没点。 */
    EMPTY,
    /** 节点不够，闭合环还画不出来。 */
    NEED_MORE_NODES,
    /** 环能画出来，但圈长不足下限。 */
    TOO_SHORT,
    /** 圈长超过上限。 */
    TOO_LONG,
    /** 满足全部条件，可以保存。 */
    READY;

    /**
     * 按阈值给出当前状态。
     *
     * @param ringNodes   参与成环的节点数（自动修正之后，界面上显示的仍是用户点下的总数）
     * @param lapMeters   当前预览跑线的圈长（米），无符号数/负数按太短处理
     * @param minNodes    成环所需的最少节点数
     * @param minMeters   圈长下限（米）
     * @param maxMeters   圈长上限（米）
     */
    public static RouteDraftStatus evaluate(int ringNodes, double lapMeters,
                                           int minNodes, double minMeters, double maxMeters) {
        if (ringNodes <= 0) {
            return EMPTY;
        }
        if (ringNodes < minNodes) {
            return NEED_MORE_NODES;
        }
        if (!Double.isFinite(lapMeters) || lapMeters < minMeters) {
            return TOO_SHORT;
        }
        if (lapMeters > maxMeters) {
            return TOO_LONG;
        }
        return READY;
    }

    /** 是否已经满足保存条件（横幅与「完成」按钮共用同一个判断）。 */
    public boolean isSavable() {
        return this == READY;
    }

    /** 距离圈长下限还差多少米；已达下限或长度不可用时返回 0。 */
    public static double metersShortOf(double lapMeters, double minMeters) {
        if (!Double.isFinite(lapMeters) || lapMeters >= minMeters) {
            return 0d;
        }
        return minMeters - lapMeters;
    }

    /** 超出圈长上限多少米；未超或长度不可用时返回 0。 */
    public static double metersOverOf(double lapMeters, double maxMeters) {
        if (!Double.isFinite(lapMeters) || lapMeters <= maxMeters) {
            return 0d;
        }
        return lapMeters - maxMeters;
    }
}
