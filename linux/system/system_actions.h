#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_SYSTEM_SYSTEM_ACTIONS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_SYSTEM_SYSTEM_ACTIONS_H_

#include <flutter_linux/flutter_linux.h>
#include <gtk/gtk.h>

namespace xue_hua_file_operations {

FlMethodResponse* OpenFile(GtkWindow* parent, FlValue* args);
FlMethodResponse* OpenAppSettings();

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_SYSTEM_SYSTEM_ACTIONS_H_
