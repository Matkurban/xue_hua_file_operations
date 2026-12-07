#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CAPTURE_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CAPTURE_H_

#include <gtk/gtk.h>

#include "camera/camera_options.h"
#include "camera/camera_result.h"

void xue_hua_camera_target_size(int width, int height, double max_width,
                                double max_height, int* out_width,
                                int* out_height);

bool xue_hua_camera_is_built_in(void);

XueHuaCameraResult xue_hua_camera_capture(GtkWindow* parent,
                                          const XueHuaCameraOptions& options);

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CAPTURE_H_
