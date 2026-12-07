#include "utils/file_utils.h"

#include <glib/gstdio.h>

#include <array>
#include <fstream>
#include <iterator>
#include <vector>

namespace xue_hua_file_operations {

std::string FileUriFromPath(const char* path) {
  if (path == nullptr || path[0] == '\0') return "";
  g_autofree gchar* uri = g_filename_to_uri(path, nullptr, nullptr);
  if (uri != nullptr) {
    return std::string(uri);
  }
  return std::string("file://") + path;
}

FlValue* FileMapFromPath(const char* path, bool with_data) {
  g_autofree gchar* basename = g_path_get_basename(path);
  goffset size = 0;
  GStatBuf st{};
  if (g_stat(path, &st) == 0) {
    size = st.st_size;
  }

  g_autoptr(FlValue) map = fl_value_new_map();
  fl_value_set_string_take(map, "name", fl_value_new_string(basename));
  fl_value_set_string_take(map, "size",
                           fl_value_new_int(static_cast<int64_t>(size)));
  fl_value_set_string_take(map, "path", fl_value_new_string(path));
  std::string identifier = FileUriFromPath(path);
  fl_value_set_string_take(map, "identifier",
                           fl_value_new_string(identifier.c_str()));

  if (with_data) {
    std::ifstream input(path, std::ios::binary);
    if (!input) {
      return nullptr;
    }
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(input)),
                               std::istreambuf_iterator<char>());
    if (input.bad()) {
      return nullptr;
    }
    fl_value_set_string_take(
        map, "size", fl_value_new_int(static_cast<int64_t>(bytes.size())));
    fl_value_set_string_take(
        map, "bytes", fl_value_new_uint8_list(bytes.data(), bytes.size()));
  } else {
    fl_value_set_string_take(map, "bytes", fl_value_new_null());
  }
  return fl_value_ref(map);
}

std::optional<std::string> SanitizeFileName(const std::string& raw) {
  size_t start = 0;
  while (start < raw.size() && (raw[start] == ' ' || raw[start] == '\t')) {
    ++start;
  }
  size_t end = raw.size();
  while (end > start && (raw[end - 1] == ' ' || raw[end - 1] == '\t')) {
    --end;
  }
  std::string trimmed = raw.substr(start, end - start);
  if (trimmed.empty() || trimmed == "." || trimmed == "..") {
    return std::nullopt;
  }
  for (char ch : trimmed) {
    if (ch == '/' || ch == '\\' || ch == '\0') {
      return std::nullopt;
    }
  }
  return trimmed;
}

std::optional<std::string> SanitizeAlbumName(const std::string& raw) {
  size_t start = 0;
  while (start < raw.size() && (raw[start] == ' ' || raw[start] == '\t')) {
    ++start;
  }
  size_t end = raw.size();
  while (end > start && (raw[end - 1] == ' ' || raw[end - 1] == '\t')) {
    --end;
  }
  std::string trimmed = raw.substr(start, end - start);
  if (trimmed.empty()) return std::nullopt;
  for (char& ch : trimmed) {
    if (ch == '/' || ch == '\\' || ch == '\0') {
      ch = '_';
    }
  }
  if (trimmed == "." || trimmed == "..") {
    return std::nullopt;
  }
  return trimmed;
}

bool IsSameFilePath(const char* path_a, const char* path_b) {
  GStatBuf st_a{};
  GStatBuf st_b{};
  if (g_stat(path_a, &st_a) != 0 || g_stat(path_b, &st_b) != 0) {
    return false;
  }
  return st_a.st_dev == st_b.st_dev && st_a.st_ino == st_b.st_ino;
}

bool CopyFileBuffered(const char* source_path, const char* dest_path) {
  std::ifstream input(source_path, std::ios::binary);
  if (!input) return false;
  std::ofstream out(dest_path, std::ios::binary | std::ios::trunc);
  if (!out) return false;

  std::array<char, 65536> buffer{};
  while (true) {
    input.read(buffer.data(), static_cast<std::streamsize>(buffer.size()));
    std::streamsize count = input.gcount();
    if (count > 0) {
      out.write(buffer.data(), count);
      if (!out) {
        out.close();
        g_remove(dest_path);
        return false;
      }
    }
    if (input.eof()) break;
    if (input.fail()) {
      out.close();
      g_remove(dest_path);
      return false;
    }
  }
  out.close();
  if (input.bad() || out.fail()) {
    g_remove(dest_path);
    return false;
  }
  return true;
}

}  // namespace xue_hua_file_operations
