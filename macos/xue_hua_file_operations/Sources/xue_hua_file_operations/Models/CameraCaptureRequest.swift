import Foundation

internal struct CameraCaptureRequest {
    let isVideo: Bool
    let preferFront: Bool
    let maxDurationSeconds: Int?
    let maxWidth: Double?
    let maxHeight: Double?
    let imageQuality: Int?
    let withData: Bool
}
