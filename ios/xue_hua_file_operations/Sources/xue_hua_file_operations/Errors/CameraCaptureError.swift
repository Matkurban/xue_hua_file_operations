import Foundation

internal enum CameraCaptureError: LocalizedError {
    case noMedia
    case encodeFailed

    var errorDescription: String? {
        switch self {
        case .noMedia:
            return "The camera did not return any media"
        case .encodeFailed:
            return "Unable to encode the captured photo"
        }
    }
}
