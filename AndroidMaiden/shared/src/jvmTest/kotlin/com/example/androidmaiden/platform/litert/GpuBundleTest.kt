package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.LlmTurnRequest
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempFile
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.single

class GpuBundleTest {
    private val artisan = "gpu_artisan\u0000backend_constraint\u0000tf_lite_artisan_text_decoder\u0000"
    private val standard = "tf_lite_prefill_decode\u0000"

    private suspend fun withBundle(
        metadata: String = artisan,
        body: String = standard,
        action: suspend (LocalAiModel) -> Unit
    ) {
        val file = createTempFile("renamed", ".litertlm").toFile()
        try {
            val prefix = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
                .put("LITERTLM".encodeToByteArray()).putInt(1).putLong(24, 32L + metadata.length)
            file.writeBytes(prefix.array() + (metadata + body).encodeToByteArray())
            action(LocalAiModel(file.path, "renamed", file.path))
        } finally {
            file.delete()
        }
    }

    @Test
    fun gpuFailureKeepsCauseAndRetryUsesOnlyGpu() = runBlocking {
        withBundle { model ->
            val attempts = mutableListOf<LocalBackend>()
            val failure = IllegalStateException("OpenCL unavailable")
            val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile()) }) {
                attempts += it.backend
                if (attempts.size == 1) throw failure
                DesktopInferenceEngineTest.FakeRuntime()
            }
            try {
                val error = assertNotNull(engine.initialize(model).exceptionOrNull())
                assertSame(failure, error.cause)
                assertContains(error.message.orEmpty(), "Standard")
                assertFalse(engine.isReady())
                assertEquals("reply", engine.generateResponseStream(model, "hi", emptyList()).single())
                assertEquals(listOf(LocalBackend.GPU, LocalBackend.GPU), attempts)
            } finally {
                engine.close()
            }
        }
    }

    @Test
    fun cpuSelectionIsCaughtBeforeDispatchAndExplicitLoad() = runBlocking {
        withBundle { model ->
            val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }) {
                fail("CPU cannot open Artisan-only weights")
            }
            val error = assertFailsWith<IllegalStateException> {
                engine.preflight(model, LlmTurnRequest("hi", emptyList()))
            }
            assertContains(error.message.orEmpty(), "Auto or GPU")
            assertTrue(engine.initialize(model).isFailure)
        }
    }

    @Test
    fun standardDecoderRetainsAutomaticCpuFallback() = runBlocking {
        withBundle(artisan + standard) { model ->
            val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile()) }) {
                if (it.backend == LocalBackend.GPU) error("OpenCL unavailable")
                DesktopInferenceEngineTest.FakeRuntime()
            }
            try {
                engine.initialize(model).getOrThrow()
                assertEquals(LocalBackend.CPU, engine.status.value.backend)
            } finally {
                engine.close()
            }
        }
    }

    @Test
    fun incompleteMetadataNeverRulesOutCpu() = runBlocking {
        withBundle { model ->
            val file = File(model.path)
            val truncated = file.readBytes()
            ByteBuffer.wrap(truncated).order(ByteOrder.LITTLE_ENDIAN).putLong(24, Long.MAX_VALUE)
            file.writeBytes(truncated)
            assertFalse(LiteRtHeader.read(file).gpuOnly)
        }
    }

    @Test
    fun distinguishesAdapterBasedE4bFromIntegrated12b() = runBlocking {
        val shared = standard + "tf_lite_mtp_drafter tf_lite_audio_encoder_hw tf_lite_vision_encoder"
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile()) }) {
            fail("Capability checks must not load an engine")
        }
        withBundle("$shared tf_lite_vision_adapter tf_lite_audio_adapter") {
            assertTrue(engine.inputs(it.copy(name = "gemma-4-E4B-it")).mixed)
        }
        withBundle(shared) {
            assertTrue(engine.inputs(it.copy(name = "gemma-4-12B-it")).mixed)
            assertFalse(engine.inputs(it.copy(name = "gemma-4-E4B-it")).mixed)
        }
    }

    @Test
    fun checkPublishedHeadersWhenAvailable() {
        val dir = System.getenv("MAIDEN_GEMMA_HEADERS")?.let(::File) ?: return
        for (size in listOf("E2B", "E4B")) {
            for (suffix in listOf("", "-gpu")) {
                val header = LiteRtHeader.read(dir.resolve("gemma-4-$size-it$suffix.head"))
                assertEquals(suffix == "-gpu", header.gpuOnly)
                assertTrue(header.audio && header.vision)
            }
        }
    }
}
