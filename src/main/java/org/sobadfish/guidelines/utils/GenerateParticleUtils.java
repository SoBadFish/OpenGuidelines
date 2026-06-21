package org.sobadfish.guidelines.utils;

import cn.nukkit.Player;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.SpawnParticleEffectPacket;
import org.sobadfish.guidelines.path.ActionType;

import java.util.Locale;
import java.util.Optional;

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
        addGuidelinesParticle(level, vector3, displayPlayer, ActionType.WALK, 0, 0, 0);
    }

    /**
     * 添加带运动方向的寻路展示
     * @param level 地图
     * @param vector3 生成点位
     * @param displayPlayer 对玩家展示
     * @param motionX x方向速度参数
     * @param motionY y方向速度参数
     * @param motionZ z方向速度参数
     * */
    public static void addGuidelinesParticle(Level level,
                                             Vector3 vector3,
                                             Player displayPlayer,
                                             ActionType actionType,
                                             double motionX,
                                             double motionY,
                                             double motionZ){
        SpawnParticleEffectPacket pk = new SpawnParticleEffectPacket();
        pk.identifier = resolveParticleIdentifier(actionType);
        pk.dimensionId = level.getDimensionData().getDimensionId();
        pk.position = vector3.asVector3f();
        pk.molangVariablesJson = Optional.of(buildMotionVariablesJson(motionX, motionY, motionZ));
        displayPlayer.dataPacket(pk);
    }

    private static String resolveParticleIdentifier(ActionType actionType) {
        if (actionType == null) {
            return "open:Guidelines";
        }
        switch (actionType) {
            case CLIMB_UP:
            case CLIMB_DOWN:
                return "open:GuidelinesClimb";
            case JUMP_GAP_1:
            case RUN_JUMP_GAP_2:
                return "open:GuidelinesJump";
            default:
                return "open:Guidelines";
        }
    }

    private static String buildMotionVariablesJson(double motionX, double motionY, double motionZ) {
        return "[" +
                buildFloatVariable("variable.vx", motionX) + "," +
                buildFloatVariable("variable.vy", motionY) + "," +
                buildFloatVariable("variable.vz", motionZ) +
                "]";
    }

    private static String buildFloatVariable(String variableName, double value) {
        return String.format(
                Locale.US,
                "{\"name\":\"%s\",\"value\":{\"type\":\"float\",\"value\":%.4f}}",
                variableName,
                value
        );
    }

}
