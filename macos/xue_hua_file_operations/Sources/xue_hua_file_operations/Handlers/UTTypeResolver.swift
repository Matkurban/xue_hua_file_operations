import Foundation
import UniformTypeIdentifiers

internal enum UTTypeResolver {
    static func contentTypes(from args: [String: Any]?) -> [UTType] {
        var types: [UTType] = []

        if let mimes = args?["allowedMimeTypes"] as? [String] {
            for raw in mimes {
                let mime = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                guard !mime.isEmpty else { continue }
                if mime == "*/*" {
                    return []
                }
                if let mapped = wildcardUTType(forMime: mime) {
                    types.append(mapped)
                } else if let utType = UTType(mimeType: mime), !utType.isDynamic {
                    types.append(utType)
                }
            }
        }

        if let exts = args?["allowedExtensions"] as? [String] {
            for raw in exts {
                var clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                while clean.hasPrefix(".") {
                    clean.removeFirst()
                }
                guard !clean.isEmpty else { continue }
                if let utType = UTType(filenameExtension: clean), !utType.isDynamic {
                    types.append(utType)
                }
            }
        }

        if !types.isEmpty {
            return types
        }

        switch args?["type"] as? String {
        case "image": return [.image]
        case "video": return [.movie]
        case "media": return [.image, .movie]
        case "audio": return [.audio]
        default: return []
        }
    }

    static func typesForExtensions(_ extensions: [String]?) -> [UTType] {
        guard let extensions = extensions else { return [] }
        var types: [UTType] = []
        for raw in extensions {
            var clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            while clean.hasPrefix(".") {
                clean.removeFirst()
            }
            guard !clean.isEmpty else { continue }
            if let utType = UTType(filenameExtension: clean), !utType.isDynamic {
                types.append(utType)
            }
        }
        return types
    }

    private static func wildcardUTType(forMime mime: String) -> UTType? {
        switch mime {
        case "image/*": return .image
        case "video/*": return .movie
        case "audio/*": return .audio
        case "text/*": return .text
        default: return nil
        }
    }
}
