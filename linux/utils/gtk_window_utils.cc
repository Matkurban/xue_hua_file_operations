#include "utils/gtk_window_utils.h"

namespace xue_hua_file_operations {

GtkWindow* GetParentWindow(FlPluginRegistrar* registrar) {
  if (registrar == nullptr) {
    return nullptr;
  }
  FlView* view = fl_plugin_registrar_get_view(registrar);
  if (view == nullptr) {
    return nullptr;
  }
  GtkWidget* toplevel = gtk_widget_get_toplevel(GTK_WIDGET(view));
  return GTK_IS_WINDOW(toplevel) ? GTK_WINDOW(toplevel) : nullptr;
}

}  // namespace xue_hua_file_operations
