#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAPTURE_SESSION_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAPTURE_SESSION_H_

#include <gtk/gtk.h>

#include <string>

#include "camera/camera_candidate.h"
#include "camera/camera_options.h"
#include "camera/camera_result.h"
#include "camera/video_encoder.h"

#ifdef XUE_HUA_HAVE_GSTREAMER
#include <gst/gst.h>
#endif

namespace xue_hua_file_operations {

class CaptureSession {
 public:
  explicit CaptureSession(const XueHuaCameraOptions& options);
  ~CaptureSession();

  bool Start(const CameraCandidate& source, XueHuaCameraResult* result);
  GdkPixbuf* PullFrame();
  void StartRecording();
  bool StopRecording();
  void Teardown();
  const std::string& output_path() const { return output_path_; }

 private:
#ifdef XUE_HUA_HAVE_GSTREAMER
  void FillErrorFromBus(XueHuaCameraResult* result);
  GstElement* pipeline_ = nullptr;
  GstElement* preview_sink_ = nullptr;
  GstElement* valve_ = nullptr;
#endif
  XueHuaCameraOptions options_;
  VideoEncoder encoder_;
  std::string output_path_;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_CAMERA_CAPTURE_SESSION_H_
