package com.ophoto.engine.scene

/**
 * 场景防抖：新场景需连续命中若干帧才确认切换。
 * 防止举着手机扫过房间时滤镜来回跳。
 */
class SceneStabilizer(private val stableFrames: Int = 3) {

    private var candidate: SmartScene = SmartScene.STANDARD
    private var hits = 0
    private var locked: SmartScene = SmartScene.STANDARD

    /** 当前已确认的场景。 */
    val current: SmartScene get() = locked

    /** 提交一帧判定，返回防抖后的场景。 */
    fun submit(scene: SmartScene): SmartScene {
        if (scene == locked) {
            candidate = scene
            hits = 0
            return locked
        }
        if (scene == candidate) {
            hits += 1
            if (hits >= stableFrames) {
                locked = scene
                hits = 0
            }
        } else {
            candidate = scene
            hits = 1
        }
        return locked
    }

    fun reset() {
        candidate = SmartScene.STANDARD
        hits = 0
        locked = SmartScene.STANDARD
    }
}
