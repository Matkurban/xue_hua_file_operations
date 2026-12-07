#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_DIALOG_FILTER_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_DIALOG_FILTER_H_

#include <flutter/encodable_value.h>
#include <shobjidl.h>

#include <string>
#include <vector>

namespace xue_hua_file_operations {

// Backing storage for Win32 file dialog filter strings. Does NOT cache raw
// `COMDLG_FILTERSPEC` pointers (avoids SSO dangling pointers on return by value).
struct DialogFilter {
  std::wstring name;
  std::wstring spec;
  bool valid = false;
};

std::vector<std::string> FilterExtensionsFromArgs(
    const flutter::EncodableMap *args);
DialogFilter BuildDialogFilter(const std::vector<std::string> &extensions);
void ApplyDialogFilter(IFileDialog *dialog, const DialogFilter &filter);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_DIALOGS_DIALOG_FILTER_H_
