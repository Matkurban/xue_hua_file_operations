#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_FILE_UTILS_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_FILE_UTILS_H_

#include <flutter/encodable_value.h>
#include <flutter/plugin_registrar_windows.h>

#include <filesystem>
#include <optional>
#include <string>

namespace xue_hua_file_operations {

std::string FileUriFromWidePath(const std::wstring &path);
std::string DirectoryDisplayName(const std::filesystem::path &path);
std::optional<std::wstring> SanitizeFileName(const std::string &raw);
std::optional<std::wstring> SanitizeAlbumName(const std::string &raw);
std::optional<flutter::EncodableMap> FileMapFromPath(const std::wstring &path,
                                                     bool with_data,
                                                     std::string *error_out);
HWND GetRootWindow(flutter::PluginRegistrarWindows *registrar);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_FILE_UTILS_H_
