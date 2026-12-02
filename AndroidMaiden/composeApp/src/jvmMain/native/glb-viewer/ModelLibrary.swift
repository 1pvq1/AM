import Foundation

struct ModelEntry: Encodable {
    let id: Int
    let key: String
    let name: String
    let fileName: String
    let rigged: Bool
    let clipCount: Int
}

struct ModelCatalog: Encodable {
    let folder: String?
    let models: [ModelEntry]
    let skipped: Int
}

struct ModelLibrary {
    private struct Candidate {
        let key: String
        let name: String
        let file: URL
        let rigged: Bool
        let clipCount: Int
        let namedRigged: Bool
    }

    private(set) var folder: URL?
    private(set) var catalog = ModelCatalog(folder: nil, models: [], skipped: 0)
    private var files: [URL] = []

    mutating func scan(_ root: URL?) {
        folder = root
        files.removeAll()
        var candidates: [String: Candidate] = [:]
        var skipped = 0
        if let root, let iterator = FileManager.default.enumerator(
            at: root,
            includingPropertiesForKeys: [.isRegularFileKey, .isSymbolicLinkKey],
            options: [.skipsHiddenFiles, .skipsPackageDescendants]
        ) {
            for case let file as URL in iterator where file.pathExtension.lowercased() == "glb" {
                guard let facts = try? Self.inspect(file) else {
                    skipped += 1
                    continue
                }
                let stem = file.deletingPathExtension().lastPathComponent
                let suffix = [".rigged", "-rigged", "_rigged", ".base", "-base", "_base"]
                    .first { stem.lowercased().hasSuffix($0) }
                let base = suffix.map { String(stem.dropLast($0.count)) } ?? stem
                let parent = file.deletingLastPathComponent()
                let key = parent.appendingPathComponent(base).path
                let candidate = Candidate(
                    key: String(key.dropFirst(root.path.count)).trimmingCharacters(in: CharacterSet(charactersIn: "/")),
                    name: parent.path == root.path ? base : parent.lastPathComponent,
                    file: file, rigged: facts.rigged, clipCount: facts.rigged ? facts.clips : 0,
                    namedRigged: suffix?.hasSuffix("rigged") == true
                )
                if let old = candidates[key] {
                    let rank = (candidate.rigged ? 1 : 0, candidate.clipCount, candidate.namedRigged ? 1 : 0)
                    let oldRank = (old.rigged ? 1 : 0, old.clipCount, old.namedRigged ? 1 : 0)
                    if rank < oldRank || (rank == oldRank && file.path >= old.file.path) { continue }
                }
                candidates[key] = candidate
            }
        }
        let sorted = candidates.values.sorted {
            let order = $0.name.localizedStandardCompare($1.name)
            return order == .orderedSame ? $0.key < $1.key : order == .orderedAscending
        }
        files = sorted.map(\.file)
        catalog = ModelCatalog(folder: root?.lastPathComponent, models: sorted.enumerated().map { index, model in
            ModelEntry(id: index, key: model.key, name: model.name, fileName: model.file.lastPathComponent,
                       rigged: model.rigged, clipCount: model.clipCount)
        }, skipped: skipped)
    }

    func file(id: Int) -> URL? {
        guard files.indices.contains(id) else { return nil }
        return files[id]
    }

    private static func inspect(_ file: URL) throws -> (rigged: Bool, clips: Int) {
        let meta = try file.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey])
        guard meta.isRegularFile == true, meta.isSymbolicLink != true,
              let size = meta.fileSize, size >= 20, size <= 256 * 1024 * 1024 else { throw InvalidGlb() }
        let stream = try FileHandle(forReadingFrom: file)
        defer { try? stream.close() }
        guard let header = try stream.read(upToCount: 20), header.count == 20 else { throw InvalidGlb() }
        func word(_ offset: Int) -> Int {
            (0..<4).reduce(0) { $0 | Int(header[offset + $1]) << ($1 * 8) }
        }
        let jsonSize = word(12)
        guard word(0) == 0x46546c67, word(4) == 2, word(8) == size, word(16) == 0x4e4f534a,
              jsonSize > 0, jsonSize <= min(size - 20, 8 * 1024 * 1024),
              let bytes = try stream.read(upToCount: jsonSize), bytes.count == jsonSize,
              let json = try JSONSerialization.jsonObject(with: bytes) as? [String: Any]
        else { throw InvalidGlb() }
        for section in ["buffers", "images"] {
            let items = json[section] as? [[String: Any]] ?? []
            guard !items.contains(where: { ($0["uri"] as? String).map { !$0.hasPrefix("data:") } ?? false })
            else { throw InvalidGlb() }
        }
        let skins = json["skins"] as? [[String: Any]] ?? []
        let nodes = json["nodes"] as? [[String: Any]] ?? []
        let rigged = nodes.contains { node in
            guard node["mesh"] is Int, let skin = node["skin"] as? Int, skins.indices.contains(skin),
                  let joints = skins[skin]["joints"] as? [Int] else { return false }
            return !joints.isEmpty
        }
        let clips = (json["animations"] as? [[String: Any]] ?? []).filter {
            !($0["channels"] as? [[String: Any]] ?? []).isEmpty
        }.count
        return (rigged, clips)
    }
}

private struct InvalidGlb: Error {}
