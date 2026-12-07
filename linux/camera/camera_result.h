#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_RESULT_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_RESULT_H_

#include <string>

#include "camera/camera_status.h"

struct XueHuaCameraResult {
  XueHuaCameraStatus status = XueHuaCameraStatus::kCancelled;
  std::string path;
  std::string message;
};

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_RESULT_H_
