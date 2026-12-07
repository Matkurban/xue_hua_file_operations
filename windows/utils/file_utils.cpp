#include "utils/file_utils.h"

#include <windows.h>

#include <fstream>
#include <iterator>
#include <vector>

#include "utils/encoding_utils.h"

namespace xue_hua_file_operations {

using flutter::EncodableMap;
using flutter::EncodableValue;

std::string FileUriFromWidePath(const std::wstring &path) {
  std::string utf8 = WideToUtf8(path);
  for (auto &ch : utf8) {
    if (ch == '\\') ch = '/';
  }
  return "file:///" + utf8;
}

std::string DirectoryDisplayName(const std::filesystem::path &path) {
  std::wstring name = path.filename().wstring();
  if (name.empty()) {
    name = path.root_name().wstring();
  }
  if (name.empty()) {
    name = path.wstring();
  }
  return WideToUtf8(name);
}

std::optional<std::wstring> SanitizeFileName(const std::string &raw) {
  std::wstring wide = Utf8ToWide(raw);
  while (!wide.empty() && (wide.front() == L' ' || wide.front() == L'\t')) {
    wide.erase(wide.begin());
  }
  while (!wide.empty() && (wide.back() == L' ' || wide.back() == L'\t')) {
    wide.pop_back();
  }
  if (wide.empty() || wide == L"." || wide == L"..") {
    return std::nullopt;
  }
  for (wchar_t ch : wide) {
    if (ch == L'\\' || ch == L'/' || ch == L':' || ch == L'*' || ch == L'?' ||
        ch == L'"' || ch == L'<' || ch == L'>' || ch == L'|' || ch == L'\0') {
      return std::nullopt;
    }
  }
  return wide;
}

std::optional<std::wstring> SanitizeAlbumName(const std::string &raw) {
  std::wstring wide = Utf8ToWide(raw);
  while (!wide.empty() && (wide.front() == L' ' || wide.front() == L'\t')) {
    wide.erase(wide.begin());
  }
  while (!wide.empty() && (wide.back() == L' ' || wide.back() == L'\t')) {
    wide.pop_back();
  }
  if (wide.empty()) return std::nullopt;
  for (auto &ch : wide) {
    if (ch == L'\\' || ch == L'/' || ch == L':' || ch == L'*' || ch == L'?' ||
        ch == L'"' || ch == L'<' || ch == L'>' || ch == L'|' || ch == L'\0') {
      ch = L'_';
    }
  }
  if (wide == L"." || wide == L"..") {
    return std::nullopt;
  }
  return wide;
}

std::optional<EncodableMap> FileMapFromPath(const std::wstring &path,
                                            bool with_data,
                                            std::string *error_out) {
  namespace fs = std::filesystem;
  fs::path p(path);
  std::string utf8_path = WideToUtf8(path);
  std::string name = WideToUtf8(p.filename().wstring());
  int64_t size = 0;
  std::error_code ec;
  if (fs::exists(p, ec) && !ec) {
    auto file_sz = fs::file_size(p, ec);
    if (!ec) {
      size = static_cast<int64_t>(file_sz);
    }
  }

  EncodableMap map;
  map[EncodableValue("name")] = EncodableValue(name);
  map[EncodableValue("size")] = EncodableValue(size);
  map[EncodableValue("path")] = EncodableValue(utf8_path);
  map[EncodableValue("identifier")] = EncodableValue(FileUriFromWidePath(path));

  if (with_data) {
    std::ifstream input(p, std::ios::binary);
    if (!input) {
      if (error_out) *error_out = "Unable to open file for reading: " + utf8_path;
      return std::nullopt;
    }
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(input)),
                               std::istreambuf_iterator<char>());
    if (input.bad()) {
      if (error_out) *error_out = "Failed to read file: " + utf8_path;
      return std::nullopt;
    }
    map[EncodableValue("size")] =
        EncodableValue(static_cast<int64_t>(bytes.size()));
    map[EncodableValue("bytes")] = EncodableValue(bytes);
  } else {
    map[EncodableValue("bytes")] = EncodableValue();
  }
  return map;
}

HWND GetRootWindow(flutter::PluginRegistrarWindows *registrar) {
  if (!registrar || !registrar->GetView()) {
    return nullptr;
  }
  return GetAncestor(registrar->GetView()->GetNativeWindow(), GA_ROOT);
}

}  // namespace xue_hua_file_operations
