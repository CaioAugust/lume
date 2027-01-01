package br.com.lume

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class ActingScoresTest {
    private val scenes = Act.entries.map { it.name to it.scene } + Mood.entries.mapNotNull { mood -> mood.scene?.let { mood.name to it } }

    @Test fun everyScoreIsWellFormed() {
        for ((name, score) in scenes.flatMap { (name, scene) -> scene.scores.map { name to it } } + Gesture.entries.map { it.name to it.score }) for (track in score.tracks) {
            val times = track.keys.filterIndexed { i, _ -> i % 2 == 0 }
            assertEquals("$name ${track.part}", times.sorted(), times)
            assertEquals("$name ${track.part}", times.distinct(), times)
            // A loop that ends where it began has no jump, and a gesture leaves nothing behind.
            if (track.keys.size > 2) assertEquals("$name ${track.part}", track.keys[1], track.keys.last(), 1e-4f)
            if (!score.loop) assertEquals("$name ${track.part}", track.part.rest, track.keys.last(), 1e-4f)
        }
    }
    @Test fun theBodyStaysInsideTheFace() {
        for ((name, scene) in scenes) for (t in 0L..12000L step 20) {
            val pose = FloatArray(Part.entries.size) { Part.entries[it].rest }
            scene.scores.forEach { it.play(pose, t) }
            assertTrue("$name $t", abs(pose[Part.X.ordinal]) < 10 && pose[Part.Y.ordinal] in -14f..8f && abs(pose[Part.ROLL.ordinal]) < 14)
            assertTrue("$name $t", pose[Part.SX.ordinal] in .85f..1.15f && pose[Part.SY.ordinal] in .82f..1.15f)
            assertTrue("$name $t", abs(pose[Part.YAW.ordinal]) <= 1 && abs(pose[Part.PITCH.ordinal]) <= 1)
        }
    }
    @Test fun thePagesCanReadTheScenes() {
        for ((name, scene) in scenes) {
            val json = JSONObject(scene.json(name))
            assertEquals(name, json.getString("id"))
            assertEquals(scene.left.name, json.getString("left"))
            assertEquals(scene.scores.count { it.json() != null }, json.getJSONArray("scores").length())
        }
    }
    @Test fun aChangeOfSceneIsSmooth() {
        val acting = Acting()
        acting.start(1000, Act.REST.scene)
        var before = acting.sample(5000).copyOf()
        acting.play(Act.MUSIC.scene, 5000)
        for (t in 5016L..6000L step 16) {
            val pose = acting.sample(t)
            for (part in Part.entries) if (part != Part.LIDS) {
                val limit = if (part == Part.X || part == Part.Y || part == Part.ROLL) 1.2f else .1f
                assertEquals("$part $t", before[part.ordinal], pose[part.ordinal], limit)
            }
            before = pose.copyOf()
        }
        assertEquals(1f, acting.looks[0][Eye.HAPPY.ordinal], 1e-3f)
        assertEquals(1f, acting.looks[0].sum(), 1e-3f)
    }
    @Test fun anIdleConversationWaitsForTheReader() {
        assertEquals(45_000L, chatRest(0))
        assertEquals(45_000L, chatRest(200))
        assertEquals(120_000L, chatRest(2000))
    }
    @Test fun wordsBecomeEmotions() {
        assertEquals(Mood.LAUGH, expression("Kkkk, essa foi boa."))
        assertEquals(Mood.CHEER, expression("Parabéns pela conquista!"))
        assertEquals(Mood.CONFUSED, expression("Não entendi."))
        assertEquals(Mood.ANGRY, Mood.fromWord("bravo"))
        assertEquals(Mood.CHEER, Mood.fromWord("comemore"))
        assertEquals(Mood.SHY, Mood.fromWord("envergonhado"))
        for (word in listOf("fique bravo", "fique confuso", "comemore", "fique com vergonha", "gargalhe")) assertEquals(word, Target.EMOTION, route(word).target)
    }
}
