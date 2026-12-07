#ifndef NOMINMAX
#define NOMINMAX
#endif

#include "xue_hua_file_operations_plugin.h"

#include <windows.h>
#include <flutter/method_channel.h>
#include <flutter/plugin_registrar_windows.h>
#include <flutter/standard_method_codec.h>

#include <algorithm>
#include <memory>
#include <string>

#include "camera/camera_capture.h"
#include "dialogs/file_dialog_handler.h"
#include "gallery/gallery_saver.h"
#include "system/system_actions.h"
#include "utils/file_utils.h"
#include "utils/method_args.h"

namespace xue_hua_file_operations {

namespace {

using flutter::EncodableMap;
using flutter::EncodableValue;

void CaptureMedia(flutter::PluginRegistrarWindows *registrar,
                  const EncodableMap *args, bool is_video,
                  std::unique_ptr<flutter::MethodResult<EncodableValue>> result) {
  CameraOptions options;
  options.is_video = is_video;
  options.prefer_front = GetStringArg(args, "preferredCamera") == "front";
  if (auto v = GetDoubleArg(args, "maxWidth")) options.max_width = *v;
  if (auto v = GetDoubleArg(args, "maxHeight")) options.max_height = *v;
  if (auto v = GetIntArg(args, "imageQuality")) {
    options.image_quality = static_cast<int>(*v);
  }
  if (auto v = GetIntArg(args, "maxDurationSeconds")) {
    const int64_t max_sec = static_cast<int64_t>(USER_TIMER_MAXIMUM / 1000);
    options.max_duration_seconds =
        static_cast<int>(std::clamp<int64_t>(*v, 0, max_sec));
  }
  const bool with_data = GetBoolArg(args, "withData", false);

  CameraResult capture = CaptureWithCamera(GetRootWindow(registrar), options);
  switch (capture.status) {
    case CameraStatus::kOk: {
      std::string err;
      auto file_map = FileMapFromPath(capture.path, with_data, &err);
      if (!file_map) {
        result->Error("io_error", err);
        return;
      }
      EncodableMap map;
      map[EncodableValue("file")] = EncodableValue(*file_map);
      result->Success(EncodableValue(map));
      break;
    }
    case CameraStatus::kCancelled:
      result->Success();
      break;
    case CameraStatus::kUnsupported:
      result->Error("unsupported", capture.message);
      break;
    case CameraStatus::kPermissionDenied:
      result->Error("permission_denied", capture.message);
      break;
    case CameraStatus::kIoError:
      result->Error("io_error", capture.message);
      break;
  }
}

}  // namespace

void XueHuaFileOperationsPlugin::RegisterWithRegistrar(
    flutter::PluginRegistrarWindows *registrar) {
  auto channel =
      std::make_unique<flutter::MethodChannel<flutter::EncodableValue>>(
          registrar->messenger(), "xue_hua_file_operations",
          &flutter::StandardMethodCodec::GetInstance());

  auto plugin = std::make_unique<XueHuaFileOperationsPlugin>(registrar);

  channel->SetMethodCallHandler(
      [plugin_pointer = plugin.get()](const auto &call, auto result) {
        plugin_pointer->HandleMethodCall(call, std::move(result));
      });

  registrar->AddPlugin(std::move(plugin));
}

XueHuaFileOperationsPlugin::XueHuaFileOperationsPlugin(
    flutter::PluginRegistrarWindows *registrar)
    : registrar_(registrar) {
  HRESULT hr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
  com_initialized_ = SUCCEEDED(hr);
}

XueHuaFileOperationsPlugin::~XueHuaFileOperationsPlugin() {
  if (com_initialized_) {
    CoUninitialize();
  }
}

void XueHuaFileOperationsPlugin::HandleMethodCall(
    const flutter::MethodCall<flutter::EncodableValue> &method_call,
    std::unique_ptr<flutter::MethodResult<flutter::EncodableValue>> result) {
  const auto *args = GetArgsMap(method_call.arguments());
  const auto &method = method_call.method_name();

  if (method == "pickFile") {
    PickFiles(registrar_, args, false, std::move(result));
  } else if (method == "pickFiles") {
    PickFiles(registrar_, args, true, std::move(result));
  } else if (method == "pickDirectory") {
    PickDirectory(registrar_, args, std::move(result));
  } else if (method == "saveFile") {
    SaveFile(registrar_, args, std::move(result));
  } else if (method == "saveToGallery") {
    SaveToGallery(args, std::move(result));
  } else if (method == "galleryPermissionStatus" ||
             method == "requestGalleryPermission") {
    result->Success(flutter::EncodableValue(std::string("granted")));
  } else if (method == "openFile") {
    OpenFile(args, std::move(result));
  } else if (method == "openAppSettings") {
    OpenAppSettings(std::move(result));
  } else if (method == "capturePhoto") {
    CaptureMedia(registrar_, args, false, std::move(result));
  } else if (method == "captureVideo") {
    CaptureMedia(registrar_, args, true, std::move(result));
  } else if (method == "retrieveLostCapture") {
    result->Success();
  } else {
    result->NotImplemented();
  }
}

}  // namespace xue_hua_file_operations
