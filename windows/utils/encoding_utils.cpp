#include "utils/encoding_utils.h"

#include <cctype>
#include <cstdlib>

namespace xue_hua_file_operations {

std::wstring Utf8ToWide(const std::string &utf8) {
  if (utf8.empty()) return std::wstring();
  int len = MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, nullptr, 0);
  std::wstring wide(len > 1 ? static_cast<size_t>(len - 1) : 0, L'\0');
  if (len > 1) {
    MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, wide.data(), len);
  }
  return wide;
}

std::string WideToUtf8(const std::wstring &wide) {
  if (wide.empty()) return std::string();
  int len = WideCharToMultiByte(CP_UTF8, 0, wide.c_str(), -1, nullptr, 0,
                                nullptr, nullptr);
  std::string utf8(len > 1 ? static_cast<size_t>(len - 1) : 0, '\0');
  if (len > 1) {
    WideCharToMultiByte(CP_UTF8, 0, wide.c_str(), -1, utf8.data(), len,
                        nullptr, nullptr);
  }
  return utf8;
}

std::string AcpToUtf8(const std::string &acp) {
  if (acp.empty()) return std::string();
  int wide_len = MultiByteToWideChar(CP_ACP, 0, acp.c_str(), -1, nullptr, 0);
  if (wide_len <= 1) return std::string();
  std::wstring wide(static_cast<size_t>(wide_len - 1), L'\0');
  MultiByteToWideChar(CP_ACP, 0, acp.c_str(), -1, wide.data(), wide_len);
  return WideToUtf8(wide);
}

std::string DecodePercentEncoded(const std::string &input) {
  std::string out;
  out.reserve(input.size());
  for (size_t i = 0; i < input.size(); ++i) {
    if (input[i] == '%' && i + 2 < input.size() &&
        std::isxdigit(static_cast<unsigned char>(input[i + 1])) &&
        std::isxdigit(static_cast<unsigned char>(input[i + 2]))) {
      char hex[3] = {input[i + 1], input[i + 2], '\0'};
      out.push_back(static_cast<char>(std::strtol(hex, nullptr, 16)));
      i += 2;
    } else {
      out.push_back(input[i]);
    }
  }
  return out;
}

std::optional<std::wstring> ReadEnvW(const wchar_t *name) {
  DWORD needed = GetEnvironmentVariableW(name, nullptr, 0);
  if (needed == 0) return std::nullopt;
  std::wstring value(needed, L'\0');
  DWORD written = GetEnvironmentVariableW(name, value.data(), needed);
  if (written == 0 || written >= needed) return std::nullopt;
  value.resize(written);
  return value;
}

bool TestHookIsCancel(const std::wstring &value) {
  return value == L"CANCEL";
}

std::vector<std::wstring> SplitHookPaths(const std::wstring &value) {
  std::vector<std::wstring> out;
  if (value.empty()) return out;
  size_t start = 0;
  while (start <= value.size()) {
    size_t pos = value.find(L';', start);
    if (pos == std::wstring::npos) {
      if (start < value.size()) out.push_back(value.substr(start));
      break;
    }
    if (pos > start) out.push_back(value.substr(start, pos - start));
    start = pos + 1;
  }
  return out;
}

}  // namespace xue_hua_file_operations
