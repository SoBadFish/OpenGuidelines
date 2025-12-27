package org.sobadfish.guidelines.utils;

import cn.nukkit.Player;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.SpawnParticleEffectPacket;

/**
 * 粒子生成算法
 * @author Sobadfish
 * @date 2024/12/6
 */
public class GenerateParticleUtils {



    /**
     * 添加寻路展示
     * @param level 地图
     * @param vector3 生成点位
     * @param displayPlayer 对玩家展示
     * */
    public static void addGuidelinesParticle(Level level,
                                             Vector3 vector3,
                                             Player displayPlayer){
        SpawnParticleEffectPacket pk = new SpawnParticleEffectPacket();
        pk.identifier = "open:Guidelines";
        pk.dimensionId = level.getDimensionData().getDimensionId();
        pk.position = vector3.asVector3f();
        displayPlayer.dataPacket(pk);
    }


}
