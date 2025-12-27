package org.sobadfish.guidelines.task;

import cn.nukkit.Server;
import cn.nukkit.level.Level;
import cn.nukkit.scheduler.AsyncTask;
import org.sobadfish.guidelines.item.NodePoint;
import org.sobadfish.guidelines.utils.JpsPathFinder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 异步寻路任务
 */
public class AsyncPathFindTask extends AsyncTask {


    private final AtomicReference<List<NodePoint>> pathResult = new AtomicReference<>(null);

    private final Level world;
    private final NodePoint startPoint;
    private final NodePoint endPoint;
    // 回调接口
    private final PathFindCallback callback;

    /**
     * 构造异步寻路任务
     * @param world 世界
     * @param startPoint 起点
     * @param endPoint 终点
     * @param callback 结果回调（主线程执行）
     */
    public AsyncPathFindTask(Level world, NodePoint startPoint, NodePoint endPoint, PathFindCallback callback) {
        this.world = world;
        this.startPoint = startPoint;
        this.endPoint = endPoint;
        this.callback = callback;
    }

    /**
     * 异步执行寻路计算（独立线程）
     */
    @Override
    public void onRun() {
        try {
            // 执行JPS寻路
            JpsPathFinder pathFinder = new JpsPathFinder(world, startPoint, endPoint);
            List<NodePoint> path = pathFinder.findPath();
            pathResult.set(path);
            // 清理寻路器缓存，释放资源
            pathFinder.clearCache();
        } catch (Exception e) {
            // 异常捕获，避免线程崩溃
            e.printStackTrace();
            pathResult.set(null);
        }
    }

    /**
     * 寻路完成后回调（主线程执行，用于更新UI/粒子）
     */
    @Override
    public void onCompletion(Server server) {
        if (callback != null) {
            // 将寻路结果通过回调返回给主线程
            callback.onPathFound(pathResult.get());
        }
    }

    /**
     * 寻路结果回调接口（主线程实现）
     */
    public interface PathFindCallback {
        void onPathFound(List<NodePoint> path);
    }
}