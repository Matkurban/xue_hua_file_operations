#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_UI_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_UI_H_

#include <gtk/gtk.h>

namespace xue_hua_file_operations {

class CaptureSession;

struct CameraUi {
  GtkWidget* dialog = nullptr;
  GtkWidget* image = nullptr;
  GtkWidget* shutter = nullptr;
  GtkWidget* record = nullptr;
  GtkWidget* stop = nullptr;
  GdkPixbuf* last_frame = nullptr;
  CaptureSession* session = nullptr;
  guint auto_timer_id = 0;
  guint max_duration_timer_id = 0;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_UI_H_
