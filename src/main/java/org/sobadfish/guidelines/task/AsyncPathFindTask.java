package org.sobadfish.guidelines.task;

import cn.nukkit.Server;
import cn.nukkit.scheduler.AsyncTask;
import org.sobadfish.guidelines.item.NodePoint;
import org.sobadfish.guidelines.path.ActionAStarPathFinder;
import org.sobadfish.guidelines.path.SearchProfile;
import org.sobadfish.guidelines.path.SearchPath;
import org.sobadfish.guidelines.path.TerrainSnapshot;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 异步寻路任务
 */
public class AsyncPathFindTask extends AsyncTask {


    private final AtomicReference<SearchPath> pathResult = new AtomicReference<>(null);

    private final TerrainSnapshot snapshot;
    private final NodePoint startPoint;
    private final NodePoint endPoint;
    private final SearchProfile searchProfile;
    // 回调接口
    private final PathFindCallback callback;

    /**
     * 构造异步寻路任务
     * @param snapshot 地形快照
     * @param startPoint 起点
     * @param endPoint 终点
     * @param searchProfile 寻路档位
     * @param callback 结果回调（主线程执行）
     */
    public AsyncPathFindTask(TerrainSnapshot snapshot,
                             NodePoint startPoint,
                             NodePoint endPoint,
                             SearchProfile searchProfile,
                             PathFindCallback callback) {
        this.snapshot = snapshot;
        this.startPoint = startPoint;
        this.endPoint = endPoint;
        this.searchProfile = searchProfile;
        this.callback = callback;
    }

    /**
     * 异步执行寻路计算（独立线程）
     */
    @Override
    public void onRun() {
        try {
            ActionAStarPathFinder pathFinder = new ActionAStarPathFinder(snapshot, startPoint, endPoint, searchProfile);
            SearchPath path = pathFinder.findPath();
            pathResult.set(path);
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
        void onPathFound(SearchPath path);
    }
}
