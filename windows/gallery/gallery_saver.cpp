#include "gallery/gallery_saver.h"

#include <windows.h>
#include <knownfolders.h>
#include <shlobj.h>

#include <filesystem>
#include <fstream>
#include <string>

#include "utils/encoding_utils.h"
#include "utils/file_utils.h"
#include "utils/method_args.h"

namespace xue_hua_file_operations {

namespace {

using flutter::EncodableMap;
using flutter::EncodableValue;

std::filesystem::path UniqueDestPath(const std::filesystem::path &dir,
                                     const std::wstring &file_name) {
  std::error_code ec;
  std::filesystem::path dest = dir / file_name;
  bool exists = std::filesystem::exists(dest, ec);
  if (ec) {
    throw std::filesystem::filesystem_error("Failed to check destination path",
                                            dest, ec);
  }
  if (!exists) {
    return dest;
  }
  const auto stem = dest.stem().wstring();
  const auto ext = dest.extension().wstring();
  for (int i = 1;; ++i) {
    auto candidate = dir / (stem + L"_" + std::to_wstring(i) + ext);
    ec.clear();
    exists = std::filesystem::exists(candidate, ec);
    if (ec) {
      throw std::filesystem::filesystem_error(
          "Failed to check destination path", candidate, ec);
    }
    if (!exists) {
      return candidate;
    }
  }
}

}  // namespace

void SaveToGallery(
    const EncodableMap *args,
    std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  auto clean_name = SanitizeFileName(GetStringArg(args, "fileName"));
  if (!clean_name) {
    result->Error("invalid_args",
                  "fileName must be a non-empty file name without path separators");
    return;
  }
  std::string source_path = GetStringArg(args, "sourcePath");
  const auto *bytes = GetBytesArg(args, "bytes");
  std::string type = GetStringArg(args, "type");
  std::string album_name = GetStringArg(args, "albumName");

  if (!bytes && source_path.empty()) {
    result->Error("invalid_args", "Either bytes or sourcePath must be provided");
    return;
  }
  if (type != "image" && type != "video") {
    result->Error("invalid_args", "type must be image or video");
    return;
  }

  PWSTR folder = nullptr;
  HRESULT hr = SHGetKnownFolderPath(
      type == "video" ? FOLDERID_Videos : FOLDERID_Pictures, 0, nullptr,
      &folder);
  if (FAILED(hr) || !folder) {
    result->Error("io_error", "Unable to resolve Pictures/Videos folder");
    return;
  }

  std::filesystem::path dest_dir(folder);
  CoTaskMemFree(folder);

  if (auto clean_album = SanitizeAlbumName(album_name)) {
    dest_dir /= *clean_album;
  }

  std::error_code ec;
  std::filesystem::create_directories(dest_dir, ec);
  if (ec) {
    result->Error("io_error", "Unable to create gallery directory");
    return;
  }

  std::filesystem::path dest;
  try {
    dest = UniqueDestPath(dest_dir, *clean_name);
    if (bytes) {
      std::ofstream out(dest, std::ios::binary);
      if (!out) {
        result->Error("io_error", "Unable to open destination file");
        return;
      }
      if (!bytes->empty()) {
        out.write(reinterpret_cast<const char *>(bytes->data()),
                  static_cast<std::streamsize>(bytes->size()));
      }
      out.close();
      if (out.fail()) {
        std::error_code rm_ec;
        std::filesystem::remove(dest, rm_ec);
        result->Error("io_error", "Failed to write destination file");
        return;
      }
    } else {
      std::filesystem::path source(Utf8ToWide(source_path));
      std::error_code src_ec;
      if (!std::filesystem::exists(source, src_ec) || src_ec) {
        result->Error("not_found", "File not found");
        return;
      }
      std::filesystem::copy_file(
          source, dest, std::filesystem::copy_options::overwrite_existing);
    }
  } catch (const std::exception &e) {
    std::error_code rm_ec;
    if (!dest.empty()) std::filesystem::remove(dest, rm_ec);
    result->Error("io_error", AcpToUtf8(e.what()));
    return;
  }

  const std::wstring dest_wide = dest.wstring();
  SHChangeNotify(SHCNE_CREATE, SHCNF_PATHW, dest_wide.c_str(), nullptr);
  SHChangeNotify(SHCNE_UPDATEDIR, SHCNF_PATHW, dest_dir.wstring().c_str(),
                 nullptr);

  EncodableMap map;
  map[EncodableValue("name")] =
      EncodableValue(WideToUtf8(dest.filename().wstring()));
  map[EncodableValue("path")] = EncodableValue(WideToUtf8(dest_wide));
  map[EncodableValue("identifier")] =
      EncodableValue(FileUriFromWidePath(dest_wide));
  result->Success(EncodableValue(map));
}

}  // namespace xue_hua_file_operations
