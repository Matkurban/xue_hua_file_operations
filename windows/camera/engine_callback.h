#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_ENGINE_CALLBACK_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_ENGINE_CALLBACK_H_

#include <windows.h>
#include <mfcaptureengine.h>

#include <atomic>
#include <deque>
#include <mutex>

#include "camera/camera_event.h"

namespace xue_hua_file_operations {

inline constexpr UINT kCameraEventMessage = WM_APP + 1;

// Receives Media Foundation capture engine asynchronous events and forwards
// them to the preview window's thread.
class EngineCallback final : public IMFCaptureEngineOnEventCallback {
 public:
  EngineCallback() = default;

  STDMETHODIMP QueryInterface(REFIID riid, void **object) override;
  STDMETHODIMP_(ULONG) AddRef() override;
  STDMETHODIMP_(ULONG) Release() override;
  STDMETHODIMP OnEvent(IMFMediaEvent *event) override;

  void SetWindow(HWND window);
  bool Pop(CameraEvent *event);

 private:
  ~EngineCallback() = default;

  std::atomic<ULONG> refs_{1};
  std::mutex mutex_;
  HWND window_ = nullptr;
  std::deque<CameraEvent> queue_;
};

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_CAMERA_ENGINE_CALLBACK_H_
