#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_DIALOGS_FILE_DIALOG_HANDLER_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_DIALOGS_FILE_DIALOG_HANDLER_H_

#include <flutter_linux/flutter_linux.h>
#include <gtk/gtk.h>

namespace xue_hua_file_operations {

FlMethodResponse* PickFiles(GtkWindow* parent, FlValue* args, bool multiple);
FlMethodResponse* PickDirectory(GtkWindow* parent, FlValue* args);
FlMethodResponse* SaveFile(GtkWindow* parent, FlValue* args);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_DIALOGS_FILE_DIALOG_HANDLER_H_
