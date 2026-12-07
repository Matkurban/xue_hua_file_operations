#include "include/xue_hua_file_operations/xue_hua_file_operations_plugin.h"

#include <flutter_linux/flutter_linux.h>
#include <gtk/gtk.h>

#include <cstring>

#include "camera/camera_capture.h"
#include "dialogs/file_dialog_handler.h"
#include "gallery/gallery_saver.h"
#include "system/system_actions.h"
#include "utils/file_utils.h"
#include "utils/fl_value_args.h"
#include "utils/gtk_window_utils.h"
#include "xue_hua_file_operations_plugin_private.h"

#define XUE_HUA_FILE_OPERATIONS_PLUGIN(obj)                                     \
  (G_TYPE_CHECK_INSTANCE_CAST((obj), xue_hua_file_operations_plugin_get_type(), \
                              XueHuaFileOperationsPlugin))

struct _XueHuaFileOperationsPlugin {
  GObject parent_instance;
  FlPluginRegistrar* registrar;
};

G_DEFINE_TYPE(XueHuaFileOperationsPlugin, xue_hua_file_operations_plugin,
              g_object_get_type())

gboolean xue_hua_file_operations_plugin_is_supported(void) { return TRUE; }

namespace {

FlMethodResponse* CaptureMedia(GtkWindow* parent, FlValue* args,
                               bool is_video) {
  XueHuaCameraOptions options;
  options.is_video = is_video;
  options.prefer_front =
      xue_hua_file_operations::GetStringArg(args, "preferredCamera") == "front";
  bool with_data =
      xue_hua_file_operations::GetBoolArg(args, "withData", false);
  double number = 0;
  int64_t integer = 0;
  if (xue_hua_file_operations::GetDoubleArg(args, "maxWidth", &number)) {
    options.max_width = number;
  }
  if (xue_hua_file_operations::GetDoubleArg(args, "maxHeight", &number)) {
    options.max_height = number;
  }
  if (xue_hua_file_operations::GetIntArg(args, "imageQuality", &integer)) {
    options.image_quality = static_cast<int>(integer);
  }
  if (xue_hua_file_operations::GetIntArg(args, "maxDurationSeconds",
                                         &integer)) {
    options.max_duration_seconds = static_cast<int>(integer);
  }

  XueHuaCameraResult capture = xue_hua_camera_capture(parent, options);
  switch (capture.status) {
    case XueHuaCameraStatus::kOk: {
      FlValue* file_map = xue_hua_file_operations::FileMapFromPath(
          capture.path.c_str(), with_data);
      if (file_map == nullptr) {
        return FL_METHOD_RESPONSE(fl_method_error_response_new(
            "io_error", "Unable to read captured file", nullptr));
      }
      g_autoptr(FlValue) wrapper = fl_value_new_map();
      fl_value_set_string_take(wrapper, "file", file_map);
      return FL_METHOD_RESPONSE(fl_method_success_response_new(wrapper));
    }
    case XueHuaCameraStatus::kCancelled:
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    case XueHuaCameraStatus::kUnsupported:
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "unsupported", capture.message.c_str(), nullptr));
    case XueHuaCameraStatus::kPermissionDenied:
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "permission_denied", capture.message.c_str(), nullptr));
    case XueHuaCameraStatus::kIoError:
    default:
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "io_error", capture.message.c_str(), nullptr));
  }
}

}  // namespace

static void xue_hua_file_operations_plugin_handle_method_call(
    XueHuaFileOperationsPlugin* self, FlMethodCall* method_call) {
  g_autoptr(FlMethodResponse) response = nullptr;
  const gchar* method = fl_method_call_get_name(method_call);
  FlValue* args = fl_method_call_get_args(method_call);
  GtkWindow* parent = xue_hua_file_operations::GetParentWindow(self->registrar);

  if (strcmp(method, "pickFile") == 0) {
    response = xue_hua_file_operations::PickFiles(parent, args, false);
  } else if (strcmp(method, "pickFiles") == 0) {
    response = xue_hua_file_operations::PickFiles(parent, args, true);
  } else if (strcmp(method, "pickDirectory") == 0) {
    response = xue_hua_file_operations::PickDirectory(parent, args);
  } else if (strcmp(method, "saveFile") == 0) {
    response = xue_hua_file_operations::SaveFile(parent, args);
  } else if (strcmp(method, "saveToGallery") == 0) {
    response = xue_hua_file_operations::SaveToGallery(args);
  } else if (strcmp(method, "galleryPermissionStatus") == 0 ||
             strcmp(method, "requestGalleryPermission") == 0) {
    g_autoptr(FlValue) granted = fl_value_new_string("granted");
    response = FL_METHOD_RESPONSE(fl_method_success_response_new(granted));
  } else if (strcmp(method, "openFile") == 0) {
    response = xue_hua_file_operations::OpenFile(parent, args);
  } else if (strcmp(method, "capturePhoto") == 0) {
    response = CaptureMedia(parent, args, false);
  } else if (strcmp(method, "captureVideo") == 0) {
    response = CaptureMedia(parent, args, true);
  } else if (strcmp(method, "retrieveLostCapture") == 0) {
    response = FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  } else if (strcmp(method, "openAppSettings") == 0) {
    response = xue_hua_file_operations::OpenAppSettings();
  } else {
    response = FL_METHOD_RESPONSE(fl_method_not_implemented_response_new());
  }

  fl_method_call_respond(method_call, response, nullptr);
}

static void xue_hua_file_operations_plugin_dispose(GObject* object) {
  XueHuaFileOperationsPlugin* self = XUE_HUA_FILE_OPERATIONS_PLUGIN(object);
  g_clear_object(&self->registrar);
  G_OBJECT_CLASS(xue_hua_file_operations_plugin_parent_class)->dispose(object);
}

static void xue_hua_file_operations_plugin_class_init(
    XueHuaFileOperationsPluginClass* klass) {
  G_OBJECT_CLASS(klass)->dispose = xue_hua_file_operations_plugin_dispose;
}

static void xue_hua_file_operations_plugin_init(
    XueHuaFileOperationsPlugin* self) {}

static void method_call_cb(FlMethodChannel* channel, FlMethodCall* method_call,
                           gpointer user_data) {
  XueHuaFileOperationsPlugin* plugin =
      XUE_HUA_FILE_OPERATIONS_PLUGIN(user_data);
  xue_hua_file_operations_plugin_handle_method_call(plugin, method_call);
}

void xue_hua_file_operations_plugin_register_with_registrar(
    FlPluginRegistrar* registrar) {
  XueHuaFileOperationsPlugin* plugin = XUE_HUA_FILE_OPERATIONS_PLUGIN(
      g_object_new(xue_hua_file_operations_plugin_get_type(), nullptr));
  plugin->registrar = FL_PLUGIN_REGISTRAR(g_object_ref(registrar));

  g_autoptr(FlStandardMethodCodec) codec = fl_standard_method_codec_new();
  g_autoptr(FlMethodChannel) channel = fl_method_channel_new(
      fl_plugin_registrar_get_messenger(registrar), "xue_hua_file_operations",
      FL_METHOD_CODEC(codec));
  fl_method_channel_set_method_call_handler(
      channel, method_call_cb, g_object_ref(plugin), g_object_unref);
  g_object_unref(plugin);
}
