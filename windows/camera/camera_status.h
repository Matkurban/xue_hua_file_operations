#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_STATUS_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_STATUS_H_

namespace xue_hua_file_operations {

enum class CameraStatus {
  kOk,
  kCancelled,
  kUnsupported,
  kPermissionDenied,
  kIoError,
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_STATUS_H_
