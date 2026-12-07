#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_CAPTURE_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_CAPTURE_H_

#include <windows.h>

#include "camera/camera_options.h"
#include "camera/camera_result.h"
#include "camera/jpeg_reencoder.h"

namespace xue_hua_file_operations {

// Shows a modal preview window on top of `owner` (may be null) and captures a
// photo (JPEG) or a video (H.264/AAC MP4) with Media Foundation's capture
// engine. Rejects concurrent re-entrant sessions.
CameraResult CaptureWithCamera(HWND owner, const CameraOptions &options);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_CAPTURE_H_
