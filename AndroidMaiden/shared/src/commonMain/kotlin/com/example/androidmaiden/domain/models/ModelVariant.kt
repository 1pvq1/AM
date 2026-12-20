package com.example.androidmaiden.domain.models

enum class ModelHost { AppleSilicon, AppleIntel, Android, OtherDesktop, Unknown }
enum class ModelTarget {
    Standard, GPU, TensorG5, TensorG6, NPU, Uncompiled, Qualcomm, Intel, CoreAI, Unknown;

    val specialized get() = this !in listOf(Standard, GPU, Unknown)
}

enum class VariantFit { Recommended, ChipMatch, OtherHardware, Uncompiled, Unconfirmed, TightMemory }
enum class VariantFilter { All, Recommended, GPU, NPU, Universal }

data class ModelVariant(
    val bundle: ModelManifest, val family: String, val target: ModelTarget, val hardware: String
) {
    val familyId = "${bundle.repo}/${bundle.revision}/${family.lowercase()}"
    val tier = parameter.find(family)?.groupValues?.get(1)?.toDoubleOrNull()?.let { if (it <= 2) 2.0 else it }
    val ramBudget get() = bundle.total * 2 + (1L shl 30)

    fun fit(device: DeviceFit?): VariantFit {
        if (target == ModelTarget.Uncompiled) return VariantFit.Uncompiled
        if (device == null) return VariantFit.Unconfirmed
        val incompatible = when (target) {
            ModelTarget.TensorG5, ModelTarget.TensorG6 ->
                device.host !in setOf(ModelHost.Android, ModelHost.Unknown) ||
                    (device.chip != null && device.chip != target)
            ModelTarget.Intel -> device.host == ModelHost.AppleSilicon
            ModelTarget.Qualcomm -> device.host in setOf(ModelHost.AppleSilicon, ModelHost.AppleIntel) ||
                device.chip in tensorTargets
            ModelTarget.CoreAI -> device.host !in setOf(ModelHost.AppleSilicon, ModelHost.Unknown)
            else -> false
        }
        return when {
            incompatible -> VariantFit.OtherHardware
            device.ram in 1 until ramBudget -> VariantFit.TightMemory
            target == ModelTarget.Standard && device.ram > 0 -> VariantFit.Recommended
            target in tensorTargets && device.chip == target -> VariantFit.ChipMatch
            else -> VariantFit.Unconfirmed
        }
    }

    fun hidden(device: DeviceFit?) = fit(device) in setOf(VariantFit.OtherHardware, VariantFit.Uncompiled)

    fun matches(filter: VariantFilter, device: DeviceFit?) = when (filter) {
        VariantFilter.All -> true
        VariantFilter.Recommended -> fit(device) in setOf(VariantFit.Recommended, VariantFit.ChipMatch)
        VariantFilter.GPU -> target == ModelTarget.GPU
        VariantFilter.NPU -> target.specialized
        VariantFilter.Universal -> target == ModelTarget.Standard
    }
}

private val tensorTargets = setOf(ModelTarget.TensorG5, ModelTarget.TensorG6)
private val parameter = Regex("""(?:^|[-_ ])e?(\d+(?:\.\d+)?)b(?=$|[-_ ])""", RegexOption.IGNORE_CASE)
private val variantSuffix = Regex(
    """[-_](?:npu[-_])?((?:google[-_])?tensor[-_]g[56]|qualcomm[-_][a-z0-9]+|intel[-_][a-z0-9]+|(?:apple[-_])?coreai|uncompiled|gpu|npu|cpu|standard|universal)$""",
    RegexOption.IGNORE_CASE
)

/** Remove only known hardware suffixes. Keep quantization, parameter tiers and revisions distinct. */
fun ModelManifest.variant(): ModelVariant {
    val stem = entry.removeSuffix(".litertlm")
    val suffix = variantSuffix.find(stem)
    val family = suffix?.let { stem.take(it.range.first) } ?: stem
    val hardware = suffix?.groupValues?.get(1).orEmpty().replace('_', ' ').replace('-', ' ')
    val name = hardware.lowercase()
    val target = when {
        name.endsWith("tensor g5") -> ModelTarget.TensorG5
        name.endsWith("tensor g6") -> ModelTarget.TensorG6
        name.startsWith("qualcomm ") -> ModelTarget.Qualcomm
        name.startsWith("intel ") -> ModelTarget.Intel
        name.endsWith("coreai") -> ModelTarget.CoreAI
        name == "uncompiled" -> ModelTarget.Uncompiled
        name == "gpu" -> ModelTarget.GPU
        name == "npu" -> ModelTarget.NPU
        name in listOf("cpu", "standard", "universal") || parameter.containsMatchIn(family) -> ModelTarget.Standard
        else -> ModelTarget.Unknown
    }
    return ModelVariant(this, family, target, hardware)
}

data class VariantSelection(
    val hardware: VariantFilter = VariantFilter.All,
    val tier: Double? = null,
    val reveal: Boolean = false
)

data class VariantResults(val families: Map<String, List<ModelVariant>>, val hidden: Int)

fun List<ModelVariant>.selectVariants(selection: VariantSelection, device: DeviceFit?): VariantResults {
    val matching = filter { (selection.tier == null || selection.tier == it.tier) && it.matches(selection.hardware, device) }
    val visible = matching.filter { selection.reveal || !it.hidden(device) }
    val groups = visible.groupBy { it.familyId }.mapValues { (_, builds) ->
        builds.sortedBy { when (it.fit(device)) {
            VariantFit.ChipMatch -> 0
            VariantFit.Recommended -> 1
            VariantFit.OtherHardware, VariantFit.Uncompiled -> 4
            else -> if (it.target == ModelTarget.Standard) 2 else 3
        } }
    }
    return VariantResults(groups, matching.count { it.hidden(device) })
}

data class Comparison(val pins: List<ModelManifest> = emptyList()) {
    fun contains(model: ModelManifest) = pins.any { it.id == model.id }
    fun toggle(model: ModelManifest) = when {
        contains(model) -> Comparison(pins.filterNot { it.id == model.id })
        pins.size < 3 -> Comparison(pins + model)
        else -> this
    }
}

fun repositoryPage(repo: String): String? =
    if (repo.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*/[A-Za-z0-9_-][A-Za-z0-9_.-]*")))
        "https://huggingface.co/$repo" else null

/** Preserve the escaped path including any subdirectories, without using signed download redirects. */
fun ModelManifest.filePage(): String? {
    val base = repositoryPage(repo) ?: return null
    val url = files.singleOrNull { it.name == entry }?.url ?: return null
    val prefix = "$base/resolve/$revision/"
    if (!revision.matches(Regex("[0-9a-f]{40,64}")) || !url.startsWith(prefix)) return null
    val path = url.removePrefix(prefix)
    if (path.any { it in "?#" } || path.split('/').any { it in listOf("", ".", "..") }) return null
    return "$base/blob/$revision/$path"
}
