#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_JPEG_REENCODER_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_JPEG_REENCODER_H_

#include <string>

#include "camera/camera_options.h"

namespace xue_hua_file_operations {

void CameraTargetSize(int width, int height, double max_width,
                      double max_height, int *out_width, int *out_height);

bool ReencodeJpeg(const std::wstring &path, const CameraOptions &options);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_JPEG_REENCODER_H_
