#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAPTURE_SESSION_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAPTURE_SESSION_H_

#include <windows.h>
#include <mfcaptureengine.h>
#include <mfidl.h>
#include <wrl/client.h>

#include <string>

#include "camera/camera_event.h"
#include "camera/camera_options.h"
#include "camera/camera_result.h"
#include "camera/engine_callback.h"

namespace xue_hua_file_operations {

class CaptureSession {
 public:
  CaptureSession(HWND owner, const CameraOptions &options);
  CameraResult Run();

 private:
  static LRESULT CALLBACK WindowProc(HWND hwnd, UINT message, WPARAM wparam,
                                     LPARAM lparam);
  LRESULT HandleMessage(HWND hwnd, UINT message, WPARAM wparam, LPARAM lparam);

  bool CreateUi();
  bool InitializeEngine();
  void OnEngineEvents();
  void OnEngineEvent(const CameraEvent &event);
  bool ConfigurePreview();
  void StartCapture();
  bool StartPhoto();
  bool StartRecording();
  void StopRecording();
  void Cancel();
  void Finish(CameraStatus status, const std::string &message);
  void FinishWithHr(const char *what, HRESULT hr);
  void ShutdownEngine();
  void ReleaseComResources();

  HWND owner_;
  CameraOptions options_;
  HWND window_ = nullptr;
  HWND preview_ = nullptr;
  HWND primary_button_ = nullptr;
  HWND stop_button_ = nullptr;

  Microsoft::WRL::ComPtr<IMFCaptureEngine> engine_;
  Microsoft::WRL::ComPtr<EngineCallback> callback_;
  Microsoft::WRL::ComPtr<IMFActivate> video_device_;
  Microsoft::WRL::ComPtr<IMFActivate> audio_device_;
  bool has_audio_ = false;

  bool preview_running_ = false;
  bool photo_pending_ = false;
  bool record_starting_ = false;
  bool recording_ = false;
  bool stopping_record_ = false;
  bool cancelling_ = false;
  bool done_ = false;
  std::wstring output_path_;
  CameraResult result_;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_CAPTURE_SESSION_H_
