#include "dialogs/file_dialog_handler.h"

#include <windows.h>
#include <shobjidl.h>

#include <filesystem>
#include <fstream>
#include <string>

#include "dialogs/dialog_filter.h"
#include "utils/encoding_utils.h"
#include "utils/file_utils.h"
#include "utils/method_args.h"

namespace xue_hua_file_operations {

namespace {

using flutter::EncodableList;
using flutter::EncodableMap;
using flutter::EncodableValue;

constexpr wchar_t kTestPickFileEnv[] = L"XUE_HUA_TEST_PICK_FILE";
constexpr wchar_t kTestPickFilesEnv[] = L"XUE_HUA_TEST_PICK_FILES";
constexpr wchar_t kTestPickDirEnv[] = L"XUE_HUA_TEST_PICK_DIR";
constexpr wchar_t kTestSaveFileEnv[] = L"XUE_HUA_TEST_SAVE_FILE";

}  // namespace

void PickFiles(
    flutter::PluginRegistrarWindows *registrar, const EncodableMap *args,
    bool multiple,
    std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  bool with_data = GetBoolArg(args, "withData", false);
  auto max_files = GetIntArg(args, "maxFiles");
  std::string title = GetStringArg(args, "dialogTitle");

  auto hook = multiple ? ReadEnvW(kTestPickFilesEnv) : ReadEnvW(kTestPickFileEnv);
  if (multiple && !hook.has_value()) hook = ReadEnvW(kTestPickFileEnv);
  if (hook.has_value()) {
    if (TestHookIsCancel(*hook)) {
      result->Success(EncodableValue());
      return;
    }
    auto paths = SplitHookPaths(*hook);
    if (paths.empty()) {
      result->Success(EncodableValue());
      return;
    }
    if (!multiple) {
      std::string err;
      auto map = FileMapFromPath(paths[0], with_data, &err);
      if (!map) {
        result->Error("io_error", err);
        return;
      }
      EncodableMap wrapper;
      wrapper[EncodableValue("file")] = EncodableValue(*map);
      result->Success(EncodableValue(wrapper));
      return;
    }
    if (max_files.has_value() &&
        static_cast<int64_t>(paths.size()) > max_files.value()) {
      EncodableMap details;
      details[EncodableValue("selected")] =
          EncodableValue(static_cast<int32_t>(paths.size()));
      details[EncodableValue("maxFiles")] =
          EncodableValue(static_cast<int32_t>(max_files.value()));
      result->Error("too_many_files",
                    "Selected more files than maxFiles allows",
                    EncodableValue(details));
      return;
    }
    EncodableList files;
    for (const auto &p : paths) {
      std::string err;
      auto map = FileMapFromPath(p, with_data, &err);
      if (!map) {
        result->Error("io_error", err);
        return;
      }
      files.push_back(EncodableValue(*map));
    }
    EncodableMap wrapper;
    wrapper[EncodableValue("files")] = EncodableValue(files);
    result->Success(EncodableValue(wrapper));
    return;
  }

  IFileOpenDialog *dialog = nullptr;
  HRESULT hr =
      CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER,
                       IID_PPV_ARGS(&dialog));
  if (FAILED(hr) || !dialog) {
    result->Error("io_error", "Unable to create file open dialog");
    return;
  }

  DWORD options = 0;
  dialog->GetOptions(&options);
  options |= FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST;
  if (multiple) options |= FOS_ALLOWMULTISELECT;
  dialog->SetOptions(options);
  if (!title.empty()) {
    dialog->SetTitle(Utf8ToWide(title).c_str());
  }
  DialogFilter filter = BuildDialogFilter(FilterExtensionsFromArgs(args));
  ApplyDialogFilter(dialog, filter);

  hr = dialog->Show(GetRootWindow(registrar));
  if (hr == HRESULT_FROM_WIN32(ERROR_CANCELLED)) {
    dialog->Release();
    result->Success(EncodableValue());
    return;
  }
  if (FAILED(hr)) {
    dialog->Release();
    result->Error("io_error", "File open dialog failed");
    return;
  }

  if (!multiple) {
    IShellItem *item = nullptr;
    hr = dialog->GetResult(&item);
    dialog->Release();
    if (FAILED(hr) || !item) {
      result->Success(EncodableValue());
      return;
    }
    PWSTR path = nullptr;
    item->GetDisplayName(SIGDN_FILESYSPATH, &path);
    item->Release();
    if (!path) {
      result->Success(EncodableValue());
      return;
    }
    std::wstring wide_path(path);
    CoTaskMemFree(path);
    std::string err;
    auto map = FileMapFromPath(wide_path, with_data, &err);
    if (!map) {
      result->Error("io_error", err);
      return;
    }
    EncodableMap wrapper;
    wrapper[EncodableValue("file")] = EncodableValue(*map);
    result->Success(EncodableValue(wrapper));
    return;
  }

  IShellItemArray *items = nullptr;
  hr = dialog->GetResults(&items);
  dialog->Release();
  if (FAILED(hr) || !items) {
    result->Success(EncodableValue());
    return;
  }

  DWORD count = 0;
  items->GetCount(&count);
  if (max_files.has_value() &&
      static_cast<int64_t>(count) > max_files.value()) {
    items->Release();
    EncodableMap details;
    details[EncodableValue("selected")] =
        EncodableValue(static_cast<int32_t>(count));
    details[EncodableValue("maxFiles")] =
        EncodableValue(static_cast<int32_t>(max_files.value()));
    result->Error("too_many_files",
                  "Selected more files than maxFiles allows",
                  EncodableValue(details));
    return;
  }

  EncodableList files;
  for (DWORD i = 0; i < count; ++i) {
    IShellItem *item = nullptr;
    if (FAILED(items->GetItemAt(i, &item)) || !item) continue;
    PWSTR path = nullptr;
    item->GetDisplayName(SIGDN_FILESYSPATH, &path);
    item->Release();
    if (!path) continue;
    std::wstring wide_path(path);
    CoTaskMemFree(path);
    std::string err;
    auto map = FileMapFromPath(wide_path, with_data, &err);
    if (!map) {
      items->Release();
      result->Error("io_error", err);
      return;
    }
    files.push_back(EncodableValue(*map));
  }
  items->Release();

  if (files.empty()) {
    result->Success(EncodableValue());
    return;
  }
  EncodableMap wrapper;
  wrapper[EncodableValue("files")] = EncodableValue(files);
  result->Success(EncodableValue(wrapper));
}

void PickDirectory(
    flutter::PluginRegistrarWindows *registrar, const EncodableMap *args,
    std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  std::string title = GetStringArg(args, "dialogTitle");

  if (auto hook = ReadEnvW(kTestPickDirEnv)) {
    if (TestHookIsCancel(*hook)) {
      result->Success(EncodableValue());
      return;
    }
    std::filesystem::path p(*hook);
    EncodableMap map;
    map[EncodableValue("path")] = EncodableValue(WideToUtf8(*hook));
    map[EncodableValue("name")] = EncodableValue(DirectoryDisplayName(p));
    map[EncodableValue("identifier")] =
        EncodableValue(FileUriFromWidePath(*hook));
    result->Success(EncodableValue(map));
    return;
  }

  IFileOpenDialog *dialog = nullptr;
  HRESULT hr =
      CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER,
                       IID_PPV_ARGS(&dialog));
  if (FAILED(hr) || !dialog) {
    result->Error("io_error", "Unable to create directory dialog");
    return;
  }

  DWORD options = 0;
  dialog->GetOptions(&options);
  options |= FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM;
  dialog->SetOptions(options);
  if (!title.empty()) {
    dialog->SetTitle(Utf8ToWide(title).c_str());
  }

  hr = dialog->Show(GetRootWindow(registrar));
  if (hr == HRESULT_FROM_WIN32(ERROR_CANCELLED)) {
    dialog->Release();
    result->Success(EncodableValue());
    return;
  }
  if (FAILED(hr)) {
    dialog->Release();
    result->Error("io_error", "Directory dialog failed");
    return;
  }

  IShellItem *item = nullptr;
  hr = dialog->GetResult(&item);
  dialog->Release();
  if (FAILED(hr) || !item) {
    result->Success(EncodableValue());
    return;
  }

  PWSTR path = nullptr;
  item->GetDisplayName(SIGDN_FILESYSPATH, &path);
  item->Release();
  if (!path) {
    result->Success(EncodableValue());
    return;
  }

  std::wstring wide_path(path);
  CoTaskMemFree(path);
  std::filesystem::path p(wide_path);
  EncodableMap map;
  map[EncodableValue("path")] = EncodableValue(WideToUtf8(wide_path));
  map[EncodableValue("name")] = EncodableValue(DirectoryDisplayName(p));
  map[EncodableValue("identifier")] =
      EncodableValue(FileUriFromWidePath(wide_path));
  result->Success(EncodableValue(map));
}

void SaveFile(flutter::PluginRegistrarWindows *registrar,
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
  std::string title = GetStringArg(args, "dialogTitle");

  if (!bytes && source_path.empty()) {
    result->Error("invalid_args", "Either bytes or sourcePath must be provided");
    return;
  }

  auto write_dest = [&](const std::wstring &dest_wide) -> bool {
    try {
      std::filesystem::path dest(dest_wide);
      if (bytes) {
        std::ofstream out(dest, std::ios::binary);
        if (!out) {
          result->Error("io_error", "Unable to open destination file");
          return false;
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
          return false;
        }
      } else {
        std::filesystem::path source(Utf8ToWide(source_path));
        std::error_code ec;
        if (!std::filesystem::exists(source, ec) || ec) {
          result->Error("not_found", "File not found: " + source_path);
          return false;
        }
        bool same_file = std::filesystem::equivalent(source, dest, ec);
        if (ec || !same_file) {
          std::filesystem::copy_file(
              source, dest, std::filesystem::copy_options::overwrite_existing);
        }
      }
      EncodableMap map;
      map[EncodableValue("path")] = EncodableValue(WideToUtf8(dest_wide));
      map[EncodableValue("name")] =
          EncodableValue(WideToUtf8(dest.filename().wstring()));
      result->Success(EncodableValue(map));
      return true;
    } catch (const std::exception &e) {
      result->Error("io_error", AcpToUtf8(e.what()));
      return false;
    }
  };

  if (auto hook = ReadEnvW(kTestSaveFileEnv)) {
    if (TestHookIsCancel(*hook)) {
      result->Success(EncodableValue());
      return;
    }
    write_dest(*hook);
    return;
  }

  IFileSaveDialog *dialog = nullptr;
  HRESULT hr =
      CoCreateInstance(CLSID_FileSaveDialog, nullptr, CLSCTX_INPROC_SERVER,
                       IID_PPV_ARGS(&dialog));
  if (FAILED(hr) || !dialog) {
    result->Error("io_error", "Unable to create save dialog");
    return;
  }

  dialog->SetFileName(clean_name->c_str());
  if (!title.empty()) {
    dialog->SetTitle(Utf8ToWide(title).c_str());
  }
  DialogFilter filter = BuildDialogFilter(FilterExtensionsFromArgs(args));
  ApplyDialogFilter(dialog, filter);

  hr = dialog->Show(GetRootWindow(registrar));
  if (hr == HRESULT_FROM_WIN32(ERROR_CANCELLED)) {
    dialog->Release();
    result->Success(EncodableValue());
    return;
  }
  if (FAILED(hr)) {
    dialog->Release();
    result->Error("io_error", "Save dialog failed");
    return;
  }

  IShellItem *item = nullptr;
  hr = dialog->GetResult(&item);
  dialog->Release();
  if (FAILED(hr) || !item) {
    result->Success(EncodableValue());
    return;
  }

  PWSTR path = nullptr;
  item->GetDisplayName(SIGDN_FILESYSPATH, &path);
  item->Release();
  if (!path) {
    result->Success(EncodableValue());
    return;
  }
  std::wstring dest_wide(path);
  CoTaskMemFree(path);
  write_dest(dest_wide);
}

}  // namespace xue_hua_file_operations
