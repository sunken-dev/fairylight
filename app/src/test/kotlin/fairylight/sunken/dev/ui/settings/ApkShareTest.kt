package fairylight.sunken.dev.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ApkShareTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun an_app_installed_in_one_file_can_be_shared_but_split_parts_cannot() {
        assertEquals(File("/data/app/base.apk"), shareableApk("/data/app/base.apk", null))
        assertEquals(File("/data/app/base.apk"), shareableApk("/data/app/base.apk", emptyArray()))
        assertNull(shareableApk("/data/app/base.apk", arrayOf("/data/app/split_config.arm64.apk")))
        assertNull(shareableApk(null, null))
    }

    @Test
    fun the_copy_is_named_after_the_app_and_its_version() {
        val source = tmp.newFile("base.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val copy = apkCopy(source, tmp.newFolder("cache"), "0.1.0")
        assertEquals("Fairylight-0.1.0.apk", copy.name)
        assertEquals(listOf<Byte>(1, 2, 3), copy.readBytes().toList())
    }
}
