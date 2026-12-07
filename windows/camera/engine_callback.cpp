#include "camera/engine_callback.h"

namespace xue_hua_file_operations {

STDMETHODIMP EngineCallback::QueryInterface(REFIID riid, void **object) {
  if (riid == IID_IUnknown || riid == IID_IMFCaptureEngineOnEventCallback) {
    *object = static_cast<IMFCaptureEngineOnEventCallback *>(this);
    AddRef();
    return S_OK;
  }
  *object = nullptr;
  return E_NOINTERFACE;
}

STDMETHODIMP_(ULONG) EngineCallback::AddRef() { return ++refs_; }

STDMETHODIMP_(ULONG) EngineCallback::Release() {
  ULONG count = --refs_;
  if (count == 0) delete this;
  return count;
}

STDMETHODIMP EngineCallback::OnEvent(IMFMediaEvent *event) {
  CameraEvent e = {};
  if (!event || FAILED(event->GetExtendedType(&e.type))) return S_OK;
  if (FAILED(event->GetStatus(&e.status))) e.status = E_FAIL;
  std::lock_guard<std::mutex> lock(mutex_);
  queue_.push_back(e);
  if (window_) PostMessageW(window_, kCameraEventMessage, 0, 0);
  return S_OK;
}

void EngineCallback::SetWindow(HWND window) {
  std::lock_guard<std::mutex> lock(mutex_);
  window_ = window;
}

bool EngineCallback::Pop(CameraEvent *event) {
  std::lock_guard<std::mutex> lock(mutex_);
  if (queue_.empty()) return false;
  *event = queue_.front();
  queue_.pop_front();
  return true;
}

}  // namespace xue_hua_file_operations
