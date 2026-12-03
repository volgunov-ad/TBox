package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.client.WmStackListParser

class WmParseTest {
    private val stackList = """
        Stack id=4 bounds=[2000,2000][2200,2200] displayId=0 userId=0
         configuration={1.0 ?mcc?mnc [ru_RU] ldltr sw720dp w1920dp h1080dp 160dpi xlrg land car finger -keyb/v/h -nav/h winConfig={ mBounds=Rect(2000, 2000 - 2200, 2200) mAppBounds=Rect(2000, 2000 - 2200, 2200) mWindowingMode=freeform mDisplayWindowingMode=fullscreen mActivityType=standard} s.5}
          taskId=406: vad.dashing.tbox/vad.dashing.tbox.MainActivity bounds=[344,37][1920,1000] userId=0 visible=false topActivity=ComponentInfo{vad.dashing.tbox/vad.dashing.tbox.MainActivity}

        Stack id=0 bounds=[0,0][1920,1080] displayId=0 userId=0
         configuration={1.0 ?mcc?mnc [ru_RU] ldltr sw720dp w1920dp h1080dp 160dpi xlrg land car finger -keyb/v/h -nav/h winConfig={ mBounds=Rect(0, 0 - 1920, 1080) mAppBounds=Rect(0, 0 - 1920, 1080) mWindowingMode=fullscreen mDisplayWindowingMode=fullscreen mActivityType=home} s.3}
          taskId=402: ras.dashing.tbox.launcher/vad.dashing.tbox.LauncherHomeActivity bounds=[0,0][1920,1080] userId=0 visible=true topActivity=ComponentInfo{ras.dashing.tbox.launcher/vad.dashing.tbox.LauncherHomeActivity}
    """.trimIndent()

    @Test
    fun parsesAndroid9StackList() {
        val tasks = WmStackListParser.parse(stackList)
        assertEquals(2, tasks.size)

        val tbox = tasks[0]
        assertEquals(406, tbox.id)
        assertEquals(4, tbox.stackId)
        assertEquals("vad.dashing.tbox", tbox.pkg)
        assertEquals("vad.dashing.tbox.MainActivity", tbox.activity)
        assertEquals("freeform", tbox.mode)
        assertTrue(tbox.taskBoundsEqual(344, 37, 1920, 1000))
        assertTrue(tbox.stackBoundsEqual(2000, 2000, 2200, 2200))
        assertFalse(tbox.visible)

        val home = tasks[1]
        assertEquals("ras.dashing.tbox.launcher", home.pkg)
        assertEquals("fullscreen", home.mode)
        assertTrue(home.visible)
        assertEquals(1920, home.stackRight)
    }

    @Test
    fun ignoresDclwmReplyFormatAndGarbage() {
        val dclwmReply =
            "task id=406 stack=4 pkg=vad.dashing.tbox activity=vad.dashing.tbox.MainActivity " +
                "mode=freeform bounds=344,37,1920,1000 visible=1"
        assertTrue(WmStackListParser.parse(dclwmReply).isEmpty())
        assertTrue(WmStackListParser.parse("").isEmpty())
        assertTrue(WmStackListParser.parse(null).isEmpty())
    }

    @Test
    fun findAndModeNames() {
        val tasks = WmStackListParser.parse(stackList)
        assertEquals(402, WmStackListParser.find(tasks, 402)!!.id)
        assertNull(WmStackListParser.find(tasks, 999))
        assertEquals("freeform", WmStackListParser.modeName(5))
        assertEquals("fullscreen", WmStackListParser.modeName(1))
        assertEquals("freeform", WmStackListParser.modeIn("x mWindowingMode=freeform y", "unknown"))
        assertEquals("unknown", WmStackListParser.modeIn("no mode here", "unknown"))
    }
}
