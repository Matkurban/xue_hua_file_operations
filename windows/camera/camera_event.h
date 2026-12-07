#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_EVENT_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_EVENT_H_

#include <windows.h>

namespace xue_hua_file_operations {

struct CameraEvent {
  GUID type;
  HRESULT status;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAMERA_EVENT_H_
