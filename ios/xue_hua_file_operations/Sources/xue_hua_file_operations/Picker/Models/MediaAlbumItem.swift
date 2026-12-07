import Photos

/// Represents a virtual or PhotoKit album entry in the album dropdown.
internal struct MediaAlbumItem {
    let id: String
    let title: String
    let fetchResult: PHFetchResult<PHAsset>
    let isAllMedia: Bool
    let isAllVideos: Bool

    var count: Int {
        fetchResult.count
    }

    var coverAsset: PHAsset? {
        fetchResult.firstObject
    }

    static let allMediaId = "__all_media__"
    static let allVideosId = "__all_videos__"
}
