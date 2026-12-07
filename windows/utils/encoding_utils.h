#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_ENCODING_UTILS_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_ENCODING_UTILS_H_

#include <windows.h>

#include <optional>
#include <string>
#include <vector>

namespace xue_hua_file_operations {

std::wstring Utf8ToWide(const std::string &utf8);
std::string WideToUtf8(const std::wstring &wide);
std::string AcpToUtf8(const std::string &acp);
std::string DecodePercentEncoded(const std::string &input);
std::optional<std::wstring> ReadEnvW(const wchar_t *name);
bool TestHookIsCancel(const std::wstring &value);
std::vector<std::wstring> SplitHookPaths(const std::wstring &value);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_ENCODING_UTILS_H_
