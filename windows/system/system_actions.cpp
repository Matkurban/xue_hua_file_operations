#include "system/system_actions.h"

#include <windows.h>
#include <shellapi.h>

#include <filesystem>
#include <string>

#include "utils/encoding_utils.h"
#include "utils/method_args.h"

namespace xue_hua_file_operations {

namespace {

using flutter::EncodableMap;
using flutter::EncodableValue;

constexpr wchar_t kTestOpenFileEnv[] = L"XUE_HUA_TEST_OPEN_FILE";

std::string ParseFileUriToPath(const std::string &uri) {
  if (uri.rfind("file:///", 0) == 0) {
    std::string decoded = DecodePercentEncoded(uri.substr(8));
    for (auto &ch : decoded) {
      if (ch == '/') ch = '\\';
    }
    return decoded;
  }
  if (uri.rfind("file://", 0) == 0) {
    // UNC path: file://server/share/path -> \\server\share\path
    std::string decoded = DecodePercentEncoded(uri.substr(7));
    for (auto &ch : decoded) {
      if (ch == '/') ch = '\\';
    }
    return "\\\\" + decoded;
  }
  return uri;
}

bool HasNonFileScheme(const std::string &value) {
  size_t pos = value.find("://");
  if (pos == std::string::npos || pos == 0) return false;
  return value.rfind("file://", 0) != 0;
}

}  // namespace

void OpenFile(const EncodableMap *args,
              std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  std::string path = GetStringArg(args, "path");
  std::string identifier = GetStringArg(args, "identifier");
  std::string target;
  bool is_local_file = true;

  if (!path.empty()) {
    if (path.rfind("file://", 0) == 0) {
      target = ParseFileUriToPath(path);
    } else if (HasNonFileScheme(path)) {
      target = path;
      is_local_file = false;
    } else {
      target = path;
    }
  } else if (!identifier.empty()) {
    if (identifier.rfind("file://", 0) == 0) {
      target = ParseFileUriToPath(identifier);
    } else if (HasNonFileScheme(identifier)) {
      target = identifier;
      is_local_file = false;
    } else {
      target = identifier;
    }
  }

  if (target.empty()) {
    result->Error("invalid_args", "Either path or identifier must be provided");
    return;
  }

  std::wstring wide = Utf8ToWide(target);
  if (is_local_file) {
    std::error_code ec;
    if (!std::filesystem::exists(wide, ec) || ec) {
      result->Error("not_found", "File not found");
      return;
    }
  }

  if (auto open_hook = ReadEnvW(kTestOpenFileEnv)) {
    if (*open_hook == L"skip") {
      result->Success(EncodableValue(true));
      return;
    }
  }

  HINSTANCE hi = ShellExecuteW(nullptr, L"open", wide.c_str(), nullptr, nullptr,
                               SW_SHOWNORMAL);
  intptr_t code = reinterpret_cast<intptr_t>(hi);
  if (code <= 32) {
    if (code == ERROR_FILE_NOT_FOUND || code == ERROR_PATH_NOT_FOUND) {
      result->Error("not_found", "File not found");
      return;
    }
    result->Error("io_error", "Unable to open file");
    return;
  }
  result->Success(EncodableValue(true));
}

void OpenAppSettings(
    std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  HINSTANCE hi = ShellExecuteW(nullptr, L"open", L"ms-settings:privacy-pictures",
                               nullptr, nullptr, SW_SHOWNORMAL);
  if (reinterpret_cast<intptr_t>(hi) <= 32) {
    hi = ShellExecuteW(nullptr, L"open", L"ms-settings:appsfeatures", nullptr,
                       nullptr, SW_SHOWNORMAL);
  }
  if (reinterpret_cast<intptr_t>(hi) <= 32) {
    result->Error("unsupported", "Unable to open Windows Settings");
    return;
  }
  result->Success(EncodableValue(true));
}

}  // namespace xue_hua_file_operations
