package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.platform.litert.ModelFolder.Kind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*

class ModelFolderTest {
    @Test
    fun onlyPublishedDirectoriesCanBeRecovered() {
        val key = "a".repeat(64)
        val revision = "b".repeat(40)
        fun classify(vararg names: String) = names.fold(Kind.Ordinary, ModelFolder::child)
        assertEquals(Kind.Ordinary, classify("subfolder"))
        assertEquals(Kind.Published, classify(ModelFolder.MANAGED, key, revision))
        assertEquals(Kind.Published, classify("AndroidMaiden-$key"))
        assertEquals(Kind.Skip, classify("AndroidMaiden-incomplete"))
        assertEquals(Kind.Skip, classify(ModelFolder.MANAGED, key, "$revision.part"))
        assertEquals(Kind.Skip, classify(ModelFolder.MANAGED, key, "$revision.old"))
        assertEquals(Kind.Skip, classify(ModelFolder.MANAGED, "other", revision))
        assertEquals(Kind.Skip, classify("backup.part", "other"))
    }

    @Test
    fun displayLabelsUseTheResolvedVolumeAndRejectTraversal() {
        val root = "/storage/emulated/10"
        assertEquals("$root/AI models/Gemma", ModelFolder.localLabel("primary:AI models/Gemma", root))
        assertNull(ModelFolder.localLabel("primary:../AI_models", root))
        assertNull(ModelFolder.localLabel("primary:/AI_models", root))
        assertNull(ModelFolder.localLabel("opaque", null))
    }

    @Test
    fun offlineRecoveryRequiresBothModelAndTokenizerWithinFileBounds() {
        // Two sections in a small v1 FlatBuffer. The second table shares the first vtable.
        val data = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        data.put("LITERTLM".encodeToByteArray()).putInt(1).putLong(24, 192L)
        data.position(32)
        data.putInt(12).putShort(8).putShort(8).putShort(0).putShort(4)
        data.putInt(8).putInt(12)
        data.putShort(6).putShort(8).putShort(4).putShort(0)
        data.putInt(8).putInt(4)
        data.putInt(2).putInt(20).putInt(52)
        data.putShort(12).putShort(24).putShort(0).putShort(8).putShort(16).putShort(4)
        data.putInt(12).putInt(3).putLong(192).putLong(208)
        data.position(128)
        data.putInt(48).putInt(4).putLong(208).putLong(256)
        fun complete(size: Long) = StandaloneBundle.isComplete(data.array().inputStream(), size)
        assertTrue(complete(256))
        assertFalse(complete(255))
        data.putInt(132, 3)
        assertFalse(complete(256))
        data.putInt(32, Int.MAX_VALUE)
        assertFalse(complete(256))
    }
}
