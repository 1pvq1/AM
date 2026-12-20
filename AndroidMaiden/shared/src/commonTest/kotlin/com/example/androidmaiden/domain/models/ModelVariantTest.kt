package com.example.androidmaiden.domain.models

import kotlin.test.*

class ModelVariantTest {
    private val device = DeviceFit(16L shl 30, 16L shl 30, true, "Unmetered")
    private fun build(name: String, mib: Long = 2560, repo: String = "example/model") =
        ModelManifest(repo, "a".repeat(40), "$name.litertlm", listOf(Artifact("$name.litertlm", "", mib shl 20, "")))

    @Test
    fun chipRankingFiltersAndRepositoryBoundaries() {
        val name = "gemma-4-E2B-it"
        val standard = build(name)
        val gpu = build("$name-gpu", 2559)
        val tensor = build("${name}_Google_Tensor_G5")
        val builds = listOf(gpu, standard, tensor)
        assertEquals(standard, builds.map { it.variant() }.selectVariants(VariantSelection(), device).families.values.single().first().bundle)
        assertEquals(tensor, builds.map { it.variant() }.selectVariants(VariantSelection(), device.copy(chip = ModelTarget.TensorG5)).families.values.single().first().bundle)
        assertEquals(listOf(standard), builds.filter { it.variant().matches(VariantFilter.Universal, device) })
        assertEquals(listOf(standard), builds.filter { it.variant().matches(VariantFilter.Recommended, device) })
        assertEquals(VariantFit.TightMemory, standard.variant().fit(device.copy(ram = 1024)))
        val mixed = builds + standard.copy(revision = "b".repeat(40)) + standard.copy(repo = "another/model")
        assertEquals(3, mixed.map { it.variant() }.selectVariants(VariantSelection(), device).families.size)
        assertNull(standard.filePage())
    }

    @Test
    fun filtersParametersIndependentlyOfBytesAndRevealsOnlyKnownMismatches() {
        val name = "gemma-4-E2B-it"
        val suffixes = listOf("", "-gpu", "_Google_Tensor_G5", "_Google_Tensor_G6", "_NPU_Uncompiled",
            "_Qualcomm_QCS8275", "_intel_LNL", "_intel_PTL", "_CoreAI")
        val variants = suffixes.map { build(name + it, 4100).variant() } +
            listOf(build("gemma-4-E4B-it", 1200).variant(), build("other-12B", 1600).variant())
        val host = device.copy(host = ModelHost.AppleSilicon)
        val selection = VariantSelection(tier = 2.0)
        val visible = variants.selectVariants(selection, host)
        assertEquals(6, visible.hidden)
        assertEquals(listOf(ModelTarget.Standard, ModelTarget.GPU, ModelTarget.CoreAI),
            visible.families.values.single().map { it.target })
        assertEquals(9, variants.selectVariants(selection.copy(reveal = true), host).families.values.single().size)
        assertEquals(1, variants.selectVariants(selection, device).hidden)
        assertEquals(3, variants.selectVariants(VariantSelection(), host).families.size)
        assertEquals(4.0, variants.selectVariants(VariantSelection(tier = 4.0), host).families.values.single().single().tier)
        assertEquals(2.0, build("tiny-1.5B-it").variant().tier)
        assertEquals(12.0, variants.last().tier)
    }

    @Test
    fun compareAcrossFamiliesWithThreePinLimit() {
        val a = build("gemma-4-E2B-it")
        val b = build("gemma-4-E2B-it-gpu")
        val c = build("gemma-4-E4B-it", repo = "other/repo")
        val pins = Comparison().toggle(a).toggle(b).toggle(c)
        assertEquals(listOf(a, b, c), pins.toggle(build("fourth")).pins)
        assertEquals(listOf(a, c), pins.toggle(b).pins)
    }
}
