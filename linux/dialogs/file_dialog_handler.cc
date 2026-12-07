#include "dialogs/file_dialog_handler.h"

#include <glib/gstdio.h>

#include <fstream>
#include <string>
#include <vector>

#include "utils/file_utils.h"
#include "utils/fl_value_args.h"

namespace xue_hua_file_operations {

namespace {

const char kTestPickFileEnv[] = "XUE_HUA_TEST_PICK_FILE";
const char kTestPickFilesEnv[] = "XUE_HUA_TEST_PICK_FILES";
const char kTestPickDirEnv[] = "XUE_HUA_TEST_PICK_DIR";
const char kTestSaveFileEnv[] = "XUE_HUA_TEST_SAVE_FILE";

std::string Trim(const std::string& raw) {
  size_t start = 0;
  while (start < raw.size() && (raw[start] == ' ' || raw[start] == '\t')) {
    ++start;
  }
  size_t end = raw.size();
  while (end > start && (raw[end - 1] == ' ' || raw[end - 1] == '\t')) {
    --end;
  }
  return raw.substr(start, end - start);
}

void AddFilters(GtkFileChooser* chooser, FlValue* args) {
  std::vector<std::string> extensions;
  for (const auto& raw : GetStringListArg(args, "allowedExtensions")) {
    std::string ext = Trim(raw);
    while (!ext.empty() && ext.front() == '.') {
      ext.erase(ext.begin());
    }
    if (!ext.empty()) {
      extensions.push_back(ext);
    }
  }

  std::vector<std::string> mimes;
  for (const auto& raw : GetStringListArg(args, "allowedMimeTypes")) {
    std::string mime = Trim(raw);
    if (!mime.empty()) {
      mimes.push_back(mime);
    }
  }

  if (!extensions.empty() || !mimes.empty()) {
    GtkFileFilter* filter = gtk_file_filter_new();
    gtk_file_filter_set_name(filter, "Allowed files");
    for (const auto& ext : extensions) {
      std::string pattern = "*." + ext;
      gtk_file_filter_add_pattern(filter, pattern.c_str());
    }
    for (const auto& mime : mimes) {
      gtk_file_filter_add_mime_type(filter, mime.c_str());
    }
    gtk_file_chooser_add_filter(chooser, filter);
    return;
  }

  std::string type = GetStringArg(args, "type");
  if (type == "image" || type == "video" || type == "media" || type == "audio") {
    GtkFileFilter* filter = gtk_file_filter_new();
    gtk_file_filter_set_name(filter, "Allowed files");
    if (type == "image" || type == "media") {
      gtk_file_filter_add_mime_type(filter, "image/*");
    }
    if (type == "video" || type == "media") {
      gtk_file_filter_add_mime_type(filter, "video/*");
    }
    if (type == "audio") {
      gtk_file_filter_add_mime_type(filter, "audio/*");
    }
    gtk_file_chooser_add_filter(chooser, filter);
    return;
  }

  GtkFileFilter* all = gtk_file_filter_new();
  gtk_file_filter_set_name(all, "All files");
  gtk_file_filter_add_pattern(all, "*");
  gtk_file_chooser_add_filter(chooser, all);
}

}  // namespace

FlMethodResponse* PickFiles(GtkWindow* parent, FlValue* args, bool multiple) {
  bool with_data = GetBoolArg(args, "withData", false);
  int64_t max_files = 0;
  bool has_max = GetIntArg(args, "maxFiles", &max_files);
  std::string title = GetStringArg(args, "dialogTitle");

  const char* hook =
      multiple ? g_getenv(kTestPickFilesEnv) : g_getenv(kTestPickFileEnv);
  if (multiple && hook == nullptr) hook = g_getenv(kTestPickFileEnv);
  if (hook != nullptr) {
    if (TestHookIsCancel(hook)) {
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    }
    auto paths = SplitColonPaths(hook);
    if (paths.empty()) {
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    }
    if (!multiple) {
      FlValue* file_map = FileMapFromPath(paths[0].c_str(), with_data);
      if (file_map == nullptr) {
        return FL_METHOD_RESPONSE(fl_method_error_response_new(
            "io_error", "Unable to read selected file", nullptr));
      }
      g_autoptr(FlValue) wrapper = fl_value_new_map();
      fl_value_set_string_take(wrapper, "file", file_map);
      return FL_METHOD_RESPONSE(fl_method_success_response_new(wrapper));
    }
    if (has_max && static_cast<int64_t>(paths.size()) > max_files) {
      g_autoptr(FlValue) details = fl_value_new_map();
      fl_value_set_string_take(
          details, "selected",
          fl_value_new_int(static_cast<int64_t>(paths.size())));
      fl_value_set_string_take(details, "maxFiles", fl_value_new_int(max_files));
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "too_many_files", "Selected more files than maxFiles allows",
          details));
    }
    g_autoptr(FlValue) files = fl_value_new_list();
    for (const auto& path : paths) {
      FlValue* file_map = FileMapFromPath(path.c_str(), with_data);
      if (file_map == nullptr) {
        return FL_METHOD_RESPONSE(fl_method_error_response_new(
            "io_error", "Unable to read selected file", nullptr));
      }
      fl_value_append_take(files, file_map);
    }
    g_autoptr(FlValue) wrapper = fl_value_new_map();
    fl_value_set_string_take(wrapper, "files", fl_value_ref(files));
    return FL_METHOD_RESPONSE(fl_method_success_response_new(wrapper));
  }

  GtkFileChooserNative* native = gtk_file_chooser_native_new(
      title.empty() ? "Select files" : title.c_str(), parent,
      GTK_FILE_CHOOSER_ACTION_OPEN, "_Open", "_Cancel");
  GtkFileChooser* chooser = GTK_FILE_CHOOSER(native);
  gtk_file_chooser_set_select_multiple(chooser, multiple);
  AddFilters(chooser, args);

  gint response = gtk_native_dialog_run(GTK_NATIVE_DIALOG(native));
  if (response != GTK_RESPONSE_ACCEPT) {
    g_object_unref(native);
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }

  if (!multiple) {
    g_autofree gchar* filename = gtk_file_chooser_get_filename(chooser);
    g_object_unref(native);
    if (filename == nullptr) {
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    }
    FlValue* file_map = FileMapFromPath(filename, with_data);
    if (file_map == nullptr) {
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "io_error", "Unable to read selected file", nullptr));
    }
    g_autoptr(FlValue) wrapper = fl_value_new_map();
    fl_value_set_string_take(wrapper, "file", file_map);
    return FL_METHOD_RESPONSE(fl_method_success_response_new(wrapper));
  }

  GSList* filenames = gtk_file_chooser_get_filenames(chooser);
  g_object_unref(native);
  if (filenames == nullptr) {
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }

  guint selected = g_slist_length(filenames);
  if (has_max && static_cast<int64_t>(selected) > max_files) {
    g_slist_free_full(filenames, g_free);
    g_autoptr(FlValue) details = fl_value_new_map();
    fl_value_set_string_take(details, "selected",
                             fl_value_new_int(static_cast<int64_t>(selected)));
    fl_value_set_string_take(details, "maxFiles", fl_value_new_int(max_files));
    return FL_METHOD_RESPONSE(fl_method_error_response_new(
        "too_many_files", "Selected more files than maxFiles allows", details));
  }

  g_autoptr(FlValue) files = fl_value_new_list();
  for (GSList* item = filenames; item != nullptr; item = item->next) {
    const char* path = static_cast<const char*>(item->data);
    FlValue* file_map = FileMapFromPath(path, with_data);
    if (file_map == nullptr) {
      g_slist_free_full(filenames, g_free);
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "io_error", "Unable to read selected file", nullptr));
    }
    fl_value_append_take(files, file_map);
  }
  g_slist_free_full(filenames, g_free);

  g_autoptr(FlValue) wrapper = fl_value_new_map();
  fl_value_set_string_take(wrapper, "files", fl_value_ref(files));
  return FL_METHOD_RESPONSE(fl_method_success_response_new(wrapper));
}

FlMethodResponse* PickDirectory(GtkWindow* parent, FlValue* args) {
  std::string title = GetStringArg(args, "dialogTitle");
  const char* hook = g_getenv(kTestPickDirEnv);
  if (hook != nullptr) {
    if (TestHookIsCancel(hook)) {
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    }
    g_autofree gchar* basename = g_path_get_basename(hook);
    std::string identifier = FileUriFromPath(hook);
    g_autoptr(FlValue) map = fl_value_new_map();
    fl_value_set_string_take(map, "path", fl_value_new_string(hook));
    fl_value_set_string_take(map, "name", fl_value_new_string(basename));
    fl_value_set_string_take(map, "identifier",
                             fl_value_new_string(identifier.c_str()));
    return FL_METHOD_RESPONSE(fl_method_success_response_new(map));
  }

  GtkFileChooserNative* native = gtk_file_chooser_native_new(
      title.empty() ? "Select folder" : title.c_str(), parent,
      GTK_FILE_CHOOSER_ACTION_SELECT_FOLDER, "_Open", "_Cancel");

  gint response = gtk_native_dialog_run(GTK_NATIVE_DIALOG(native));
  if (response != GTK_RESPONSE_ACCEPT) {
    g_object_unref(native);
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }

  g_autofree gchar* filename =
      gtk_file_chooser_get_filename(GTK_FILE_CHOOSER(native));
  g_object_unref(native);
  if (filename == nullptr) {
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }

  g_autofree gchar* basename = g_path_get_basename(filename);
  std::string identifier = FileUriFromPath(filename);
  g_autoptr(FlValue) map = fl_value_new_map();
  fl_value_set_string_take(map, "path", fl_value_new_string(filename));
  fl_value_set_string_take(map, "name", fl_value_new_string(basename));
  fl_value_set_string_take(map, "identifier",
                           fl_value_new_string(identifier.c_str()));
  return FL_METHOD_RESPONSE(fl_method_success_response_new(map));
}

FlMethodResponse* SaveFile(GtkWindow* parent, FlValue* args) {
  auto clean_name = SanitizeFileName(GetStringArg(args, "fileName"));
  if (!clean_name) {
    return FL_METHOD_RESPONSE(fl_method_error_response_new(
        "invalid_args",
        "fileName must be a non-empty file name without path separators",
        nullptr));
  }
  std::string source_path = GetStringArg(args, "sourcePath");
  std::string title = GetStringArg(args, "dialogTitle");

  FlValue* bytes_value = nullptr;
  if (args != nullptr && fl_value_get_type(args) == FL_VALUE_TYPE_MAP) {
    bytes_value = fl_value_lookup_string(args, "bytes");
  }
  bool has_bytes =
      bytes_value != nullptr &&
      fl_value_get_type(bytes_value) == FL_VALUE_TYPE_UINT8_LIST;
  if (!has_bytes && source_path.empty()) {
    return FL_METHOD_RESPONSE(fl_method_error_response_new(
        "invalid_args", "Either bytes or sourcePath must be provided",
        nullptr));
  }

  auto write_to_path = [&](const char* filename) -> FlMethodResponse* {
    try {
      if (has_bytes) {
        size_t length = fl_value_get_length(bytes_value);
        const uint8_t* data = fl_value_get_uint8_list(bytes_value);
        std::ofstream out(filename, std::ios::binary | std::ios::trunc);
        if (!out) {
          return FL_METHOD_RESPONSE(fl_method_error_response_new(
              "io_error", "Unable to open destination file", nullptr));
        }
        if (length > 0) {
          out.write(reinterpret_cast<const char*>(data),
                    static_cast<std::streamsize>(length));
        }
        out.close();
        if (out.fail()) {
          g_remove(filename);
          return FL_METHOD_RESPONSE(fl_method_error_response_new(
              "io_error", "Failed to write file", nullptr));
        }
      } else {
        if (!g_file_test(source_path.c_str(), G_FILE_TEST_EXISTS)) {
          return FL_METHOD_RESPONSE(fl_method_error_response_new(
              "not_found", ("File not found: " + source_path).c_str(),
              nullptr));
        }
        if (!g_file_test(source_path.c_str(), G_FILE_TEST_IS_REGULAR)) {
          return FL_METHOD_RESPONSE(fl_method_error_response_new(
              "io_error", "sourcePath is not a regular file", nullptr));
        }
        if (!IsSameFilePath(source_path.c_str(), filename)) {
          if (!CopyFileBuffered(source_path.c_str(), filename)) {
            return FL_METHOD_RESPONSE(fl_method_error_response_new(
                "io_error", "Failed to copy source file", nullptr));
          }
        }
      }
    } catch (...) {
      return FL_METHOD_RESPONSE(fl_method_error_response_new(
          "io_error", "Failed to write file", nullptr));
    }
    g_autofree gchar* basename = g_path_get_basename(filename);
    g_autoptr(FlValue) map = fl_value_new_map();
    fl_value_set_string_take(map, "path", fl_value_new_string(filename));
    fl_value_set_string_take(map, "name", fl_value_new_string(basename));
    return FL_METHOD_RESPONSE(fl_method_success_response_new(map));
  };

  const char* save_hook = g_getenv(kTestSaveFileEnv);
  if (save_hook != nullptr) {
    if (TestHookIsCancel(save_hook)) {
      return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
    }
    return write_to_path(save_hook);
  }

  GtkFileChooserNative* native = gtk_file_chooser_native_new(
      title.empty() ? "Save file" : title.c_str(), parent,
      GTK_FILE_CHOOSER_ACTION_SAVE, "_Save", "_Cancel");
  GtkFileChooser* chooser = GTK_FILE_CHOOSER(native);
  gtk_file_chooser_set_do_overwrite_confirmation(chooser, TRUE);
  gtk_file_chooser_set_current_name(chooser, clean_name->c_str());
  AddFilters(chooser, args);

  gint response = gtk_native_dialog_run(GTK_NATIVE_DIALOG(native));
  if (response != GTK_RESPONSE_ACCEPT) {
    g_object_unref(native);
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }

  g_autofree gchar* filename = gtk_file_chooser_get_filename(chooser);
  g_object_unref(native);
  if (filename == nullptr) {
    return FL_METHOD_RESPONSE(fl_method_success_response_new(nullptr));
  }
  return write_to_path(filename);
}

}  // namespace xue_hua_file_operations
