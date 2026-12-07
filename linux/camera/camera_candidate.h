#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CANDIDATE_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CANDIDATE_H_

#include <string>

namespace xue_hua_file_operations {

struct CameraCandidate {
  bool is_test_source = false;
  std::string test_source_element;
  std::string device_path;
  std::string name;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAMERA_CANDIDATE_H_
