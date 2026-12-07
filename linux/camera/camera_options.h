#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_OPTIONS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_OPTIONS_H_

struct XueHuaCameraOptions {
  bool is_video = false;
  bool prefer_front = false;
  // 0 means "no limit".
  double max_width = 0;
  double max_height = 0;
  // 0-100, -1 means "not provided".
  int image_quality = -1;
  // 0 means "no limit".
  int max_duration_seconds = 0;
};

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_OPTIONS_H_
