#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FILE_UTILS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FILE_UTILS_H_

#include <flutter_linux/flutter_linux.h>

#include <optional>
#include <string>

namespace xue_hua_file_operations {

std::string FileUriFromPath(const char* path);
FlValue* FileMapFromPath(const char* path, bool with_data);
std::optional<std::string> SanitizeFileName(const std::string& raw);
std::optional<std::string> SanitizeAlbumName(const std::string& raw);
bool IsSameFilePath(const char* path_a, const char* path_b);
bool CopyFileBuffered(const char* source_path, const char* dest_path);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FILE_UTILS_H_
