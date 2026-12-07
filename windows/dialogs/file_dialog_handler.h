#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_FILE_DIALOG_HANDLER_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_FILE_DIALOG_HANDLER_H_

#include <flutter/encodable_value.h>
#include <flutter/method_result.h>
#include <flutter/plugin_registrar_windows.h>

#include <memory>

namespace xue_hua_file_operations {

void PickFiles(
    flutter::PluginRegistrarWindows *registrar,
    const flutter::EncodableMap *args, bool multiple,
    std::unique_ptr<flutter::MethodResult<flutter::EncodableValue>> result);

void PickDirectory(
    flutter::PluginRegistrarWindows *registrar,
    const flutter::EncodableMap *args,
    std::unique_ptr<flutter::MethodResult<flutter::EncodableValue>> result);

void SaveFile(
    flutter::PluginRegistrarWindows *registrar,
    const flutter::EncodableMap *args,
    std::unique_ptr<flutter::MethodResult<flutter::EncodableValue>> result);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_FILE_DIALOG_HANDLER_H_
