#include "system/system_actions.h"

#include <cstring>
#include <string>

#include "utils/fl_value_args.h"

namespace xue_hua_file_operations {

namespace {

const char kTestOpenFileEnv[] = "XUE_HUA_TEST_OPEN_FILE";

std::string ResolveLocalPath(const std::string& raw) {
  if (raw.rfind("file://", 0) == 0) {
    g_autofree gchar* decoded =
        g_filename_from_uri(raw.c_str(), nullptr, nullptr);
    if (decoded != nullptr) {
      return std::string(decoded);
    }
    return raw.substr(7);
  }
  return raw;
}

}  // namespace

FlMethodResponse* OpenFile(GtkWindow* parent, FlValue* args) {
  std::string path = GetStringArg(args, "path");
  std::string identifier = GetStringArg(args, "identifier");
  if (!path.empty()) {
    path = ResolveLocalPath(path);
  } else if (!identifier.empty()) {
    path = ResolveLocalPath(identifier);
  }
  if (path.empty()) {
    return FL_METHOD_RESPONSE(fl_method_error_response_new(
        "invalid_args", "Either path or identifier must be provided", nullptr));
  }

  if (!g_file_test(path.c_str(), G_FILE_TEST_EXISTS)) {
    return FL_METHOD_RESPONSE(
        fl_method_error_response_new("not_found", "File not found", nullptr));
  }

  const char* open_hook = g_getenv(kTestOpenFileEnv);
  if (open_hook != nullptr && strcmp(open_hook, "skip") == 0) {
    g_autoptr(FlValue) ok_val = fl_value_new_bool(TRUE);
    return FL_METHOD_RESPONSE(fl_method_success_response_new(ok_val));
  }

  g_autofree gchar* uri = g_filename_to_uri(path.c_str(), nullptr, nullptr);
  if (uri == nullptr) {
    return FL_METHOD_RESPONSE(
        fl_method_error_response_new("not_found", "Invalid path", nullptr));
  }

  GError* error = nullptr;
  gboolean ok =
      gtk_show_uri_on_window(parent, uri, GDK_CURRENT_TIME, &error);
  if (!ok) {
    g_autofree gchar* message =
        g_strdup(error != nullptr ? error->message : "Unable to open file");
    if (error != nullptr) g_error_free(error);
    return FL_METHOD_RESPONSE(
        fl_method_error_response_new("io_error", message, nullptr));
  }
  g_autoptr(FlValue) ok_val = fl_value_new_bool(TRUE);
  return FL_METHOD_RESPONSE(fl_method_success_response_new(ok_val));
}

FlMethodResponse* OpenAppSettings() {
  g_autoptr(FlValue) ok_val = fl_value_new_bool(TRUE);
  return FL_METHOD_RESPONSE(fl_method_success_response_new(ok_val));
}

}  // namespace xue_hua_file_operations
