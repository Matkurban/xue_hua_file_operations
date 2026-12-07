import AVFoundation
import Flutter
import Photos
import UIKit
import UniformTypeIdentifiers

/// Manages PhotoKit album queries, thumbnail caching, and fully off-main-thread
/// asset export (including iCloud downloads and edited media support).
internal final class PhotoLibraryRepository {
    let imageManager = PHCachingImageManager()

    func loadAlbums(mediaType: String, strings: CustomMediaPickerStrings) -> [MediaAlbumItem] {
        var albums: [MediaAlbumItem] = []

        let allOptions = makeFetchOptions(mediaType: mediaType)
        let allAssets = PHAsset.fetchAssets(with: allOptions)
        albums.append(
            MediaAlbumItem(
                id: MediaAlbumItem.allMediaId,
                title: strings.allMedia,
                fetchResult: allAssets,
                isAllMedia: true,
                isAllVideos: false
            )
        )

        if mediaType == "media" {
            let videoAssets = PHAsset.fetchAssets(with: makeFetchOptions(mediaType: "video"))
            if videoAssets.count > 0 {
                albums.append(
                    MediaAlbumItem(
                        id: MediaAlbumItem.allVideosId,
                        title: strings.allVideos,
                        fetchResult: videoAssets,
                        isAllMedia: false,
                        isAllVideos: true
                    )
                )
            }
        }

        var seenIds = Set<String>()
        let smartSubtypes: [PHAssetCollectionSubtype] = [
            .smartAlbumFavorites,
            .smartAlbumScreenshots,
            .smartAlbumSelfPortraits,
            .smartAlbumLivePhotos,
            .smartAlbumRecentlyAdded,
        ]
        for subtype in smartSubtypes {
            let collections = PHAssetCollection.fetchAssetCollections(
                with: .smartAlbum,
                subtype: subtype,
                options: nil
            )
            collections.enumerateObjects { collection, _, _ in
                guard !seenIds.contains(collection.localIdentifier) else { return }
                let assets = PHAsset.fetchAssets(in: collection, options: self.makeFetchOptions(mediaType: mediaType))
                guard assets.count > 0 else { return }
                seenIds.insert(collection.localIdentifier)
                albums.append(
                    MediaAlbumItem(
                        id: collection.localIdentifier,
                        title: collection.localizedTitle ?? "Album",
                        fetchResult: assets,
                        isAllMedia: false,
                        isAllVideos: false
                    )
                )
            }
        }

        let userCollections = PHAssetCollection.fetchAssetCollections(
            with: .album,
            subtype: .any,
            options: nil
        )
        userCollections.enumerateObjects { collection, _, _ in
            guard !seenIds.contains(collection.localIdentifier) else { return }
            let assets = PHAsset.fetchAssets(in: collection, options: self.makeFetchOptions(mediaType: mediaType))
            guard assets.count > 0 else { return }
            seenIds.insert(collection.localIdentifier)
            albums.append(
                MediaAlbumItem(
                    id: collection.localIdentifier,
                    title: collection.localizedTitle ?? "Album",
                    fetchResult: assets,
                    isAllMedia: false,
                    isAllVideos: false
                )
            )
        }

        return albums
    }

    private func makeFetchOptions(mediaType: String) -> PHFetchOptions {
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        switch mediaType {
        case "image":
            options.predicate = NSPredicate(format: "mediaType == %d", PHAssetMediaType.image.rawValue)
        case "video":
            options.predicate = NSPredicate(format: "mediaType == %d", PHAssetMediaType.video.rawValue)
        default:
            options.predicate = NSPredicate(
                format: "mediaType == %d OR mediaType == %d",
                PHAssetMediaType.image.rawValue,
                PHAssetMediaType.video.rawValue
            )
        }
        return options
    }

    @discardableResult
    func requestThumbnail(
        for asset: PHAsset,
        targetSize: CGSize,
        completion: @escaping (UIImage?) -> Void
    ) -> PHImageRequestID {
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.resizeMode = .fast
        options.isNetworkAccessAllowed = true
        return imageManager.requestImage(
            for: asset,
            targetSize: targetSize,
            contentMode: .aspectFill,
            options: options
        ) { image, _ in
            completion(image)
        }
    }

    func exportAssets(
        _ assets: [PHAsset],
        withData: Bool,
        completion: @escaping ([[String: Any?]], Error?) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async {
            let group = DispatchGroup()
            var maps = [[String: Any?]?](repeating: nil, count: assets.count)
            var firstError: Error?
            let lock = NSLock()

            for (index, asset) in assets.enumerated() {
                group.enter()
                self.exportSingleAsset(asset, withData: withData) { map, error in
                    lock.lock()
                    if let map = map {
                        maps[index] = map
                    } else if firstError == nil {
                        firstError = error ?? NSError(
                            domain: "xue_hua_file_operations",
                            code: -1,
                            userInfo: [NSLocalizedDescriptionKey: "Unable to export selected media"]
                        )
                    }
                    lock.unlock()
                    group.leave()
                }
            }

            group.notify(queue: .main) {
                if let error = firstError {
                    completion([], error)
                } else {
                    completion(maps.compactMap { $0 }, nil)
                }
            }
        }
    }

    private func exportSingleAsset(
        _ asset: PHAsset,
        withData: Bool,
        completion: @escaping ([String: Any?]?, Error?) -> Void
    ) {
        let cacheDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("xue_hua_file_operations", isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: cacheDir, withIntermediateDirectories: true)
        } catch {
            completion(nil, error)
            return
        }

        if asset.mediaType == .image {
            exportImageAsset(asset, cacheDir: cacheDir, withData: withData, completion: completion)
        } else {
            exportVideoAsset(asset, cacheDir: cacheDir, withData: withData, completion: completion)
        }
    }

    private func exportImageAsset(
        _ asset: PHAsset,
        cacheDir: URL,
        withData: Bool,
        completion: @escaping ([String: Any?]?, Error?) -> Void
    ) {
        let options = PHImageRequestOptions()
        options.version = .current
        options.deliveryMode = .highQualityFormat
        options.isNetworkAccessAllowed = true
        options.isSynchronous = false

        PHImageManager.default().requestImageDataAndOrientation(for: asset, options: options) { data, dataUTI, _, info in
            DispatchQueue.global(qos: .userInitiated).async {
                if let data = data {
                    let ext: String
                    if let uti = dataUTI, let type = UTType(uti), let preferred = type.preferredFilenameExtension {
                        ext = preferred
                    } else {
                        ext = "jpg"
                    }
                    let fileName = "IMG_\(UUID().uuidString.prefix(8)).\(ext)"
                    let destURL = cacheDir.appendingPathComponent("\(UUID().uuidString)_\(fileName)")
                    do {
                        try data.write(to: destURL, options: .atomic)
                        let bytes = withData ? FlutterStandardTypedData(bytes: data) : nil
                        completion([
                            "name": fileName,
                            "size": data.count,
                            "path": destURL.path,
                            "bytes": bytes,
                            "identifier": asset.localIdentifier,
                        ], nil)
                    } catch {
                        completion(nil, error)
                    }
                    return
                }
                let err = (info?[PHImageErrorKey] as? Error) ?? NSError(
                    domain: "xue_hua_file_operations",
                    code: -2,
                    userInfo: [NSLocalizedDescriptionKey: "Unable to read image data"]
                )
                completion(nil, err)
            }
        }
    }

    private func exportVideoAsset(
        _ asset: PHAsset,
        cacheDir: URL,
        withData: Bool,
        completion: @escaping ([String: Any?]?, Error?) -> Void
    ) {
        let options = PHVideoRequestOptions()
        options.version = .current
        options.deliveryMode = .highQualityFormat
        options.isNetworkAccessAllowed = true

        PHImageManager.default().requestAVAsset(forVideo: asset, options: options) { avAsset, _, info in
            DispatchQueue.global(qos: .userInitiated).async {
                if let urlAsset = avAsset as? AVURLAsset {
                    let fileName = urlAsset.url.lastPathComponent.isEmpty
                        ? "VID_\(UUID().uuidString.prefix(8)).mov"
                        : urlAsset.url.lastPathComponent
                    let destURL = cacheDir.appendingPathComponent("\(UUID().uuidString)_\(fileName)")
                    do {
                        if FileManager.default.fileExists(atPath: destURL.path) {
                            try FileManager.default.removeItem(at: destURL)
                        }
                        try FileManager.default.copyItem(at: urlAsset.url, to: destURL)
                        var size = (try? destURL.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
                        var bytes: FlutterStandardTypedData?
                        if withData {
                            let data = try Data(contentsOf: destURL)
                            bytes = FlutterStandardTypedData(bytes: data)
                            size = data.count
                        }
                        completion([
                            "name": fileName,
                            "size": size,
                            "path": destURL.path,
                            "bytes": bytes,
                            "identifier": asset.localIdentifier,
                        ], nil)
                        return
                    } catch {
                        // Fall through to resource manager fallback
                    }
                }

                let resources = PHAssetResource.assetResources(for: asset)
                guard let resource = resources.first(where: { $0.type == .video || $0.type == .fullSizeVideo })
                    ?? resources.first
                else {
                    let err = (info?[PHImageErrorKey] as? Error) ?? NSError(
                        domain: "xue_hua_file_operations",
                        code: -3,
                        userInfo: [NSLocalizedDescriptionKey: "No video resource available"]
                    )
                    completion(nil, err)
                    return
                }
                let fileName = resource.originalFilename.isEmpty ? "video.mov" : resource.originalFilename
                let destURL = cacheDir.appendingPathComponent("\(UUID().uuidString)_\(fileName)")
                let writeOptions = PHAssetResourceRequestOptions()
                writeOptions.isNetworkAccessAllowed = true
                PHAssetResourceManager.default().writeData(for: resource, toFile: destURL, options: writeOptions) { error in
                    DispatchQueue.global(qos: .userInitiated).async {
                        if let error = error {
                            completion(nil, error)
                            return
                        }
                        do {
                            var size = (try? destURL.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
                            var bytes: FlutterStandardTypedData?
                            if withData {
                                let data = try Data(contentsOf: destURL)
                                bytes = FlutterStandardTypedData(bytes: data)
                                size = data.count
                            }
                            completion([
                                "name": fileName,
                                "size": size,
                                "path": destURL.path,
                                "bytes": bytes,
                                "identifier": asset.localIdentifier,
                            ], nil)
                        } catch {
                            completion(nil, error)
                        }
                    }
                }
            }
        }
    }

    static func formatDuration(_ duration: TimeInterval) -> String {
        let total = max(0, Int(duration.rounded()))
        let hours = total / 3600
        let minutes = (total % 3600) / 60
        let seconds = total % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func formatMonthYear(_ date: Date?) -> String {
        guard let date = date else { return "" }
        let formatter = DateFormatter()
        formatter.locale = Locale.current
        formatter.dateFormat = "MMMM yyyy"
        return formatter.string(from: date)
    }
}
