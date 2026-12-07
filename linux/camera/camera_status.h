#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_STATUS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_STATUS_H_

enum class XueHuaCameraStatus {
  kOk,
  kCancelled,
  kUnsupported,
  kPermissionDenied,
  kIoError,
};

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_STATUS_H_
