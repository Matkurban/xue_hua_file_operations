#include "camera/camera_capture.h"

#include <atomic>

#include "camera/capture_session.h"

namespace xue_hua_file_operations {

namespace {

std::atomic<bool> g_capture_active{false};

}  // namespace

CameraResult CaptureWithCamera(HWND owner, const CameraOptions &options) {
  bool expected = false;
  if (!g_capture_active.compare_exchange_strong(expected, true)) {
    CameraResult busy;
    busy.status = CameraStatus::kIoError;
    busy.message = "Another camera capture is already in progress";
    return busy;
  }
  CaptureSession session(owner, options);
  CameraResult result = session.Run();
  g_capture_active.store(false);
  return result;
}

}  // namespace xue_hua_file_operations
