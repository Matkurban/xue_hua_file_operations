#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_GTK_WINDOW_UTILS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_GTK_WINDOW_UTILS_H_

#include <flutter_linux/flutter_linux.h>
#include <gtk/gtk.h>

namespace xue_hua_file_operations {

GtkWindow* GetParentWindow(FlPluginRegistrar* registrar);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_GTK_WINDOW_UTILS_H_
