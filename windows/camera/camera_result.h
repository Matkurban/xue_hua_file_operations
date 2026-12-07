#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_RESULT_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_RESULT_H_

#include <string>

#include "camera/camera_status.h"

namespace xue_hua_file_operations {

struct CameraResult {
  CameraStatus status = CameraStatus::kCancelled;
  std::wstring path;
  std::string message;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_RESULT_H_
