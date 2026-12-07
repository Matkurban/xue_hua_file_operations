#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_GALLERY_GALLERY_SAVER_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_GALLERY_GALLERY_SAVER_H_

#include <flutter/encodable_value.h>
#include <flutter/method_result.h>

#include <memory>

namespace xue_hua_file_operations {

void SaveToGallery(
    const flutter::EncodableMap *args,
    std::unique_ptr<flutter::MethodResult<flutter::EncodableValue>> result);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_GALLERY_GALLERY_SAVER_H_
