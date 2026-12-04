package com.ophoto.engine.pose

import com.ophoto.engine.scene.SmartScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseGuideTest {

    @Test fun everyPoseIdHasATemplate() {
        assertEquals(PoseId.entries.size, PoseId.entries.count { runCatching { PoseGuide.template(it) }.isSuccess })
        PoseId.entries.forEach { id ->
            assertEquals(id, PoseGuide.template(id).id)
            assertTrue("pose $id should have strokes", PoseGuide.template(id).strokes.isNotEmpty())
        }
    }

    @Test fun allCoordinatesStayInsideDesignBox() {
        PoseId.entries.forEach { id ->
            val t = PoseGuide.template(id)
            t.strokes.forEach { stroke ->
                assertTrue("stroke in $id needs at least 2 points", stroke.points.size >= 2)
                stroke.points.forEach { p ->
                    assertTrue("$id x out of range: ${p.x}", p.x in 0f..1f)
                    assertTrue("$id y out of range: ${p.y}", p.y in 0f..1f)
                }
            }
            assertTrue("$id head radius", t.headRadius > 0f && t.headRadius < 0.2f)
            assertTrue("$id head x", t.headCenter.x in 0f..1f)
            assertTrue("$id head y", t.headCenter.y in 0f..1f)
        }
    }

    @Test fun everyPoseHasHints() {
        PoseId.entries.forEach { id ->
            val t = PoseGuide.template(id)
            assertTrue("$id framing hint", t.framingHint.isNotBlank())
            assertTrue("$id model hint", t.modelHint.isNotBlank())
            assertFalse("$id label", id.label.isBlank())
        }
    }

    @Test fun mirrorFlipsEveryPointAndKeepsItInsideBox() {
        PoseId.entries.forEach { id ->
            val base = PoseGuide.template(id)
            val mirrored = PoseGuide.template(id, mirror = true)
            assertEquals(base.id, mirrored.id)
            assertEquals(base.strokes.size, mirrored.strokes.size)
            base.strokes.zip(mirrored.strokes).forEach { (a, b) ->
                assertEquals(a.points.size, b.points.size)
                a.points.zip(b.points).forEach { (pa, pb) ->
                    assertEquals(1f - pa.x, pb.x, 1e-6f)
                    assertEquals(pa.y, pb.y, 1e-6f)
                }
            }
            assertEquals(1f - base.headCenter.x, mirrored.headCenter.x, 1e-6f)
            assertEquals(base.headRadius, mirrored.headRadius, 1e-6f)
            assertEquals(-base.bodyTiltDegrees, mirrored.bodyTiltDegrees, 1e-6f)
        }
    }

    @Test fun mirroringTwiceRestoresOriginal() {
        val base = PoseGuide.template(PoseId.LEAN_WALL)
        val twice = PoseGuide.template(PoseId.LEAN_WALL, mirror = true)
            .let { mirrored ->
                // 再翻一次：对镜像模板的坐标做同样的翻转
                mirrored.copy(
                    strokes = mirrored.strokes.map { s ->
                        PoseStroke(s.points.map { PosePoint(1f - it.x, it.y) })
                    },
                    headCenter = PosePoint(1f - mirrored.headCenter.x, mirrored.headCenter.y),
                )
            }
        // 浮点：1f - (1f - x) 有微小误差，必须逐点带容差比较
        assertEquals(base.headCenter.x, twice.headCenter.x, 1e-6f)
        assertEquals(base.headCenter.y, twice.headCenter.y, 1e-6f)
        assertEquals(base.strokes.size, twice.strokes.size)
        base.strokes.zip(twice.strokes).forEach { (a, b) ->
            assertEquals(a.points.size, b.points.size)
            a.points.zip(b.points).forEach { (pa, pb) ->
                assertEquals(pa.x, pb.x, 1e-6f)
                assertEquals(pa.y, pb.y, 1e-6f)
            }
        }
    }

    @Test fun nextAndPreviousCycleThroughAllPoses() {
        assertEquals(PoseId.STAND_SIDE, PoseGuide.next(PoseId.STAND_FRONT))
        assertEquals(PoseId.STAND_FRONT, PoseGuide.next(PoseId.BACK_VIEW))
        assertEquals(PoseId.BACK_VIEW, PoseGuide.previous(PoseId.STAND_FRONT))
        assertEquals(PoseId.SILHOUETTE, PoseGuide.previous(PoseId.BACK_VIEW))
        // 从任意姿势出发走满一圈一定回到起点
        PoseId.entries.forEach { start ->
            var cur = start
            repeat(PoseId.entries.size) { cur = PoseGuide.next(cur) }
            assertEquals(start, cur)
        }
    }

    @Test fun sceneSuggestionsAreOrderedAndValid() {
        assertEquals(PoseId.SILHOUETTE, PoseGuide.suggestForScene(SmartScene.NIGHT).first())
        assertEquals(PoseId.BACK_VIEW, PoseGuide.suggestForScene(SmartScene.SUNSET)[1])
        assertEquals(PoseId.LEAN_WALL, PoseGuide.suggestForScene(SmartScene.BLUE_SKY).first())
        assertEquals(PoseId.STAND_FRONT, PoseGuide.suggestForScene(SmartScene.PORTRAIT).first())
        // 每个推荐列表内部不重复
        SmartScene.entries.forEach { scene ->
            val list = PoseGuide.suggestForScene(scene)
            assertEquals("$scene has duplicates", list.size, list.toSet().size)
        }
    }

    @Test fun foodSceneIsNotPoseFriendly() {
        assertTrue(PoseGuide.suggestForScene(SmartScene.FOOD).isEmpty())
        assertFalse(PoseGuide.isPoseFriendly(SmartScene.FOOD))
        assertTrue(PoseGuide.isPoseFriendly(SmartScene.PORTRAIT))
        assertTrue(PoseGuide.isPoseFriendly(SmartScene.NIGHT))
    }

    @Test fun templatesAreDistinctFigures() {
        // 比较整张模板（头部 + 全部轮廓线），避免复制粘贴出重复模板。
        // 浮点镜像会带来微小误差，所以把坐标量化到 1/1000 后再比较。
        fun PoseTemplate.shapeKey(): List<String> = buildList {
            add("head:${(headCenter.x * 1000).toInt()},${(headCenter.y * 1000).toInt()},${(headRadius * 1000).toInt()}")
            strokes.forEach { s ->
                add(s.points.joinToString(";") { "${(it.x * 1000).toInt()},${(it.y * 1000).toInt()}" })
            }
        }
        val shapes = PoseId.entries.map { id -> PoseGuide.template(id).shapeKey() }
        assertEquals("duplicate pose templates found", shapes.size, shapes.toSet().size)
    }

    @Test fun mirrorKeepsBodyInsideDesignBox() {
        PoseId.entries.forEach { id ->
            PoseGuide.template(id, mirror = true).strokes.forEach { stroke ->
                stroke.points.forEach { p ->
                    assertTrue("$id mirrored x out of range: ${p.x}", p.x in 0f..1f)
                    assertTrue("$id mirrored y out of range: ${p.y}", p.y in 0f..1f)
                }
            }
        }
    }
}
