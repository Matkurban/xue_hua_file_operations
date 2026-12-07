import Foundation

internal enum CameraCaptureError: LocalizedError {
    case configuration(String)

    var errorDescription: String? {
        switch self {
        case let .configuration(message):
            return message
        }
    }
}
