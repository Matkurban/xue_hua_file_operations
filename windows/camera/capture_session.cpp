#ifndef NOMINMAX
#define NOMINMAX
#endif

#include "camera/capture_session.h"

#include <mfapi.h>
#include <mferror.h>
#include <wincodec.h>

#include <algorithm>
#include <cstdio>
#include <cwctype>
#include <filesystem>
#include <vector>

#include "camera/jpeg_reencoder.h"

namespace xue_hua_file_operations {

using Microsoft::WRL::ComPtr;

namespace {

constexpr UINT_PTR kMaxDurationTimer = 1;
constexpr UINT_PTR kAutoPressTimer = 2;
constexpr UINT_PTR kAutoStopTimer = 3;
constexpr int kIdCancel = 2;
constexpr int kIdPrimary = 3;
constexpr int kIdStop = 4;
constexpr wchar_t kWindowClass[] = L"XueHuaFileOperationsCameraWindow";

bool IsAccessDenied(HRESULT hr) {
  return hr == E_ACCESSDENIED ||
         hr == HRESULT_FROM_WIN32(ERROR_ACCESS_DENIED) ||
         hr == MF_E_HW_MFT_FAILED_START_STREAMING;
}

bool AutoTestEnabled() {
  wchar_t value[8] = {};
  DWORD n = GetEnvironmentVariableW(L"XUE_HUA_CAMERA_TEST_AUTO", value, 8);
  return n == 1 && value[0] == L'1';
}

std::string HrMessage(const char *what, HRESULT hr) {
  char buffer[160];
  std::snprintf(buffer, sizeof(buffer), "%s (HRESULT 0x%08lX)", what,
                static_cast<unsigned long>(hr));
  return buffer;
}

std::wstring Lower(std::wstring text) {
  std::transform(text.begin(), text.end(), text.begin(), [](wchar_t c) {
    return static_cast<wchar_t>(std::towlower(c));
  });
  return text;
}

bool Contains(const std::wstring &text, const wchar_t *needle) {
  return text.find(needle) != std::wstring::npos;
}

bool LooksBuiltIn(const std::wstring &name) {
  const std::wstring lower = Lower(name);
  return Contains(lower, L"integrated") || Contains(lower, L"built-in") ||
         Contains(lower, L"builtin") || Contains(lower, L"internal") ||
         Contains(lower, L"front");
}

bool LooksRear(const std::wstring &name) {
  const std::wstring lower = Lower(name);
  return Contains(lower, L"rear") || Contains(lower, L"back");
}

std::wstring FriendlyName(IMFActivate *activate) {
  WCHAR *name = nullptr;
  UINT32 length = 0;
  std::wstring result;
  if (SUCCEEDED(activate->GetAllocatedString(MF_DEVSOURCE_ATTRIBUTE_FRIENDLY_NAME,
                                             &name, &length)) &&
      name) {
    result.assign(name, length);
    CoTaskMemFree(name);
  }
  return result;
}

std::vector<ComPtr<IMFActivate>> EnumerateDevices(GUID source_type) {
  std::vector<ComPtr<IMFActivate>> devices;
  ComPtr<IMFAttributes> attributes;
  if (FAILED(MFCreateAttributes(&attributes, 1))) return devices;
  if (FAILED(attributes->SetGUID(MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE,
                                 source_type))) {
    return devices;
  }
  IMFActivate **raw = nullptr;
  UINT32 count = 0;
  if (FAILED(MFEnumDeviceSources(attributes.Get(), &raw, &count)) || !raw) {
    return devices;
  }
  devices.reserve(count);
  for (UINT32 i = 0; i < count; ++i) {
    ComPtr<IMFActivate> ptr;
    ptr.Attach(raw[i]);  // Adopt refcount=1 returned by MFEnumDeviceSources.
    devices.push_back(std::move(ptr));
  }
  CoTaskMemFree(raw);
  return devices;
}

ComPtr<IMFActivate> PickCamera(
    const std::vector<ComPtr<IMFActivate>> &devices, bool prefer_front) {
  if (devices.empty()) return nullptr;
  for (const auto &device : devices) {
    const std::wstring name = FriendlyName(device.Get());
    if (prefer_front ? LooksBuiltIn(name)
                     : (LooksRear(name) || !LooksBuiltIn(name))) {
      return device;
    }
  }
  return devices.front();
}

std::wstring NewCapturePath(bool is_video) {
  DWORD needed = GetTempPathW(0, nullptr);
  if (needed == 0) return L"";
  std::wstring temp(needed, L'\0');
  DWORD written = GetTempPathW(needed, temp.data());
  if (written == 0 || written >= needed) return L"";
  temp.resize(written);

  std::filesystem::path dir =
      std::filesystem::path(temp) / L"xue_hua_file_operations";
  std::error_code ec;
  std::filesystem::create_directories(dir, ec);
  if (ec) return L"";

  GUID guid;
  CoCreateGuid(&guid);
  wchar_t id[40];
  StringFromGUID2(guid, id, 40);
  std::wstring name = L"capture_";
  for (const wchar_t *c = id; *c; ++c) {
    if (*c != L'{' && *c != L'}') name += *c;
  }
  name += is_video ? L".mp4" : L".jpg";
  return (dir / name).wstring();
}

HRESULT SetFrameInfo(IMFMediaType *from, IMFMediaType *to) {
  UINT32 w = 0, h = 0;
  if (SUCCEEDED(MFGetAttributeSize(from, MF_MT_FRAME_SIZE, &w, &h))) {
    MFSetAttributeSize(to, MF_MT_FRAME_SIZE, w, h);
  }
  UINT32 num = 30, den = 1;
  if (SUCCEEDED(MFGetAttributeRatio(from, MF_MT_FRAME_RATE, &num, &den)) &&
      den != 0) {
    MFSetAttributeRatio(to, MF_MT_FRAME_RATE, num, den);
  } else {
    MFSetAttributeRatio(to, MF_MT_FRAME_RATE, 30, 1);
  }
  MFSetAttributeRatio(to, MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
  to->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive);
  return S_OK;
}

}  // namespace

CaptureSession::CaptureSession(HWND owner, const CameraOptions &options)
    : owner_(owner), options_(options) {}

void CaptureSession::ReleaseComResources() {
  engine_.Reset();
  video_device_.Reset();
  audio_device_.Reset();
  callback_.Reset();
}

CameraResult CaptureSession::Run() {
  HRESULT hr = MFStartup(MF_VERSION);
  if (FAILED(hr)) {
    result_.status = CameraStatus::kIoError;
    result_.message = HrMessage("Unable to start Media Foundation", hr);
    return result_;
  }

  {
    auto cameras =
        EnumerateDevices(MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE_VIDCAP_GUID);
    video_device_ = PickCamera(cameras, options_.prefer_front);
    // `cameras` releases all non-selected IMFActivate refs here, before MFShutdown().
  }

  if (!video_device_) {
    ReleaseComResources();
    MFShutdown();
    result_.status = CameraStatus::kUnsupported;
    result_.message = "No camera was found on this computer";
    return result_;
  }

  if (options_.is_video) {
    auto microphones =
        EnumerateDevices(MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE_AUDCAP_GUID);
    if (!microphones.empty()) {
      audio_device_ = microphones.front();
      has_audio_ = true;
    }
  }

  if (!CreateUi()) {
    ReleaseComResources();
    MFShutdown();
    result_.status = CameraStatus::kIoError;
    result_.message = "Unable to create the camera window";
    return result_;
  }

  if (owner_) EnableWindow(owner_, FALSE);
  ShowWindow(window_, SW_SHOW);
  UpdateWindow(window_);

  if (!InitializeEngine()) {
    done_ = true;
  }

  MSG msg;
  while (!done_) {
    BOOL got = GetMessageW(&msg, nullptr, 0, 0);
    if (got <= 0) {
      if (got == 0) PostQuitMessage(static_cast<int>(msg.wParam));
      break;
    }
    if (!window_ || !IsDialogMessageW(window_, &msg)) {
      TranslateMessage(&msg);
      DispatchMessageW(&msg);
    }
  }

  ShutdownEngine();
  if (callback_) callback_->SetWindow(nullptr);
  if (owner_) EnableWindow(owner_, TRUE);
  if (window_) {
    DestroyWindow(window_);
    window_ = nullptr;
  }
  if (owner_) SetForegroundWindow(owner_);

  ReleaseComResources();
  MFShutdown();

  if (result_.status != CameraStatus::kOk && !output_path_.empty()) {
    DeleteFileW(output_path_.c_str());
  }
  return result_;
}

bool CaptureSession::CreateUi() {
  HINSTANCE instance = GetModuleHandleW(nullptr);
  WNDCLASSW wc = {};
  wc.lpfnWndProc = &CaptureSession::WindowProc;
  wc.hInstance = instance;
  wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
  wc.hbrBackground = reinterpret_cast<HBRUSH>(COLOR_BTNFACE + 1);
  wc.lpszClassName = kWindowClass;
  RegisterClassW(&wc);

  const int client_w = 640, client_h = 520;
  RECT rect = {0, 0, client_w, client_h};
  const DWORD style = WS_POPUP | WS_CAPTION | WS_SYSMENU;
  AdjustWindowRect(&rect, style, FALSE);
  const wchar_t *title = options_.is_video ? L"Record Video" : L"Take Photo";
  window_ = CreateWindowExW(
      WS_EX_DLGMODALFRAME, kWindowClass, title, style, CW_USEDEFAULT,
      CW_USEDEFAULT, rect.right - rect.left, rect.bottom - rect.top, owner_,
      nullptr, instance, this);
  if (!window_) return false;

  RECT window_rect, bounds;
  GetWindowRect(window_, &window_rect);
  if (owner_) {
    GetWindowRect(owner_, &bounds);
  } else {
    SystemParametersInfoW(SPI_GETWORKAREA, 0, &bounds, 0);
  }
  const int w = window_rect.right - window_rect.left;
  const int h = window_rect.bottom - window_rect.top;
  SetWindowPos(window_, nullptr,
               bounds.left + ((bounds.right - bounds.left) - w) / 2,
               bounds.top + ((bounds.bottom - bounds.top) - h) / 2, 0, 0,
               SWP_NOSIZE | SWP_NOZORDER);

  preview_ = CreateWindowExW(0, L"STATIC", nullptr,
                             WS_CHILD | WS_VISIBLE | SS_BLACKRECT, 0, 0,
                             client_w, client_h - 48, window_, nullptr,
                             instance, nullptr);
  CreateWindowExW(0, L"BUTTON", L"Cancel", WS_CHILD | WS_VISIBLE | WS_TABSTOP,
                  16, client_h - 40, 100, 30, window_,
                  reinterpret_cast<HMENU>(static_cast<INT_PTR>(kIdCancel)),
                  instance, nullptr);
  primary_button_ = CreateWindowExW(
      0, L"BUTTON", options_.is_video ? L"Record" : L"Take Photo",
      WS_CHILD | WS_VISIBLE | WS_TABSTOP | WS_DISABLED | BS_DEFPUSHBUTTON,
      client_w - 136, client_h - 40, 120, 30, window_,
      reinterpret_cast<HMENU>(static_cast<INT_PTR>(kIdPrimary)), instance,
      nullptr);
  if (options_.is_video) {
    stop_button_ = CreateWindowExW(
        0, L"BUTTON", L"Stop", WS_CHILD | WS_TABSTOP, client_w - 136,
        client_h - 40, 120, 30, window_,
        reinterpret_cast<HMENU>(static_cast<INT_PTR>(kIdStop)), instance,
        nullptr);
  }
  HFONT font = static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  for (HWND child = GetWindow(window_, GW_CHILD); child;
       child = GetWindow(child, GW_HWNDNEXT)) {
    SendMessageW(child, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  }
  return true;
}

bool CaptureSession::InitializeEngine() {
  ComPtr<IMFCaptureEngineClassFactory> factory;
  HRESULT hr = CoCreateInstance(CLSID_MFCaptureEngineClassFactory, nullptr,
                                CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&factory));
  if (SUCCEEDED(hr)) {
    hr = factory->CreateInstance(CLSID_MFCaptureEngine, IID_PPV_ARGS(&engine_));
  }
  if (FAILED(hr)) {
    FinishWithHr("Unable to create the capture engine", hr);
    return false;
  }

  callback_.Attach(new EngineCallback());
  callback_->SetWindow(window_);

  ComPtr<IMFAttributes> attributes;
  hr = MFCreateAttributes(&attributes, 1);
  if (SUCCEEDED(hr) && !has_audio_) {
    attributes->SetUINT32(MF_CAPTURE_ENGINE_USE_VIDEO_DEVICE_ONLY, TRUE);
  }
  if (SUCCEEDED(hr)) {
    hr = engine_->Initialize(callback_.Get(), attributes.Get(),
                             has_audio_ ? audio_device_.Get() : nullptr,
                             video_device_.Get());
  }
  if (FAILED(hr)) {
    FinishWithHr("Unable to open the camera", hr);
    return false;
  }
  return true;
}

bool CaptureSession::ConfigurePreview() {
  ComPtr<IMFCaptureSource> source;
  ComPtr<IMFCaptureSink> sink;
  HRESULT hr = engine_->GetSource(&source);
  if (SUCCEEDED(hr)) {
    hr = engine_->GetSink(MF_CAPTURE_ENGINE_SINK_TYPE_PREVIEW, &sink);
  }
  ComPtr<IMFCapturePreviewSink> preview;
  if (SUCCEEDED(hr)) hr = sink.As(&preview);
  ComPtr<IMFMediaType> source_type;
  if (SUCCEEDED(hr)) {
    hr = source->GetCurrentDeviceMediaType(
        static_cast<DWORD>(
            MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_VIDEO_PREVIEW),
        &source_type);
  }
  if (SUCCEEDED(hr)) {
    preview->RemoveAllStreams();
    hr = preview->SetRenderHandle(preview_);
  }
  ComPtr<IMFMediaType> type;
  if (SUCCEEDED(hr)) hr = MFCreateMediaType(&type);
  if (SUCCEEDED(hr)) hr = source_type->CopyAllItems(type.Get());
  if (SUCCEEDED(hr)) hr = type->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_RGB32);
  if (SUCCEEDED(hr)) {
    DWORD index = 0;
    hr = preview->AddStream(
        static_cast<DWORD>(
            MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_VIDEO_PREVIEW),
        type.Get(), nullptr, &index);
  }
  if (SUCCEEDED(hr)) hr = engine_->StartPreview();
  if (FAILED(hr)) {
    FinishWithHr("Unable to show the camera preview", hr);
    return false;
  }
  return true;
}

void CaptureSession::OnEngineEvents() {
  CameraEvent event;
  while (!done_ && callback_ && callback_->Pop(&event)) {
    OnEngineEvent(event);
  }
}

void CaptureSession::OnEngineEvent(const CameraEvent &event) {
  if (event.type == MF_CAPTURE_ENGINE_INITIALIZED) {
    if (FAILED(event.status)) {
      FinishWithHr("Unable to open the camera", event.status);
      return;
    }
    ConfigurePreview();
  } else if (event.type == MF_CAPTURE_ENGINE_PREVIEW_STARTED) {
    if (FAILED(event.status)) {
      FinishWithHr("Unable to start the camera preview", event.status);
      return;
    }
    preview_running_ = true;
    if (primary_button_ && !cancelling_) EnableWindow(primary_button_, TRUE);
    if (AutoTestEnabled() && window_) {
      SetTimer(window_, kAutoPressTimer, 1500, nullptr);
    }
  } else if (event.type == MF_CAPTURE_ENGINE_PREVIEW_STOPPED) {
    preview_running_ = false;
  } else if (event.type == MF_CAPTURE_ENGINE_PHOTO_TAKEN) {
    photo_pending_ = false;
    if (cancelling_) {
      Finish(CameraStatus::kCancelled, "");
    } else if (FAILED(event.status)) {
      FinishWithHr("Unable to take the photo", event.status);
    } else {
      ReencodeJpeg(output_path_, options_);
      result_.path = output_path_;
      Finish(CameraStatus::kOk, "");
    }
  } else if (event.type == MF_CAPTURE_ENGINE_RECORD_STARTED) {
    record_starting_ = false;
    if (FAILED(event.status)) {
      FinishWithHr("Unable to start recording", event.status);
      return;
    }
    recording_ = true;
    if (cancelling_) {
      StopRecording();
      return;
    }
    if (AutoTestEnabled() && window_) {
      SetTimer(window_, kAutoStopTimer, 2000, nullptr);
    }
    if (primary_button_) ShowWindow(primary_button_, SW_HIDE);
    if (stop_button_) ShowWindow(stop_button_, SW_SHOW);
    if (options_.max_duration_seconds > 0 && window_) {
      const int max_sec = static_cast<int>(USER_TIMER_MAXIMUM / 1000);
      const int clamped_sec = std::min(options_.max_duration_seconds, max_sec);
      SetTimer(window_, kMaxDurationTimer,
               static_cast<UINT>(clamped_sec) * 1000U, nullptr);
    }
  } else if (event.type == MF_CAPTURE_ENGINE_RECORD_STOPPED) {
    record_starting_ = false;
    recording_ = false;
    stopping_record_ = false;
    if (window_) KillTimer(window_, kMaxDurationTimer);
    if (cancelling_) {
      Finish(CameraStatus::kCancelled, "");
    } else if (FAILED(event.status)) {
      FinishWithHr("Unable to record the video", event.status);
    } else {
      result_.path = output_path_;
      Finish(CameraStatus::kOk, "");
    }
  } else if (event.type == MF_CAPTURE_ENGINE_ERROR) {
    FinishWithHr("The camera reported an error", event.status);
  }
}

void CaptureSession::StartCapture() {
  if (!preview_running_ || cancelling_ || photo_pending_ || record_starting_ ||
      recording_) {
    return;
  }
  EnableWindow(primary_button_, FALSE);
  const bool started = options_.is_video ? StartRecording() : StartPhoto();
  if (!started && !done_) {
    EnableWindow(primary_button_, TRUE);
  }
}

bool CaptureSession::StartPhoto() {
  ComPtr<IMFCaptureSource> source;
  ComPtr<IMFCaptureSink> sink;
  HRESULT hr = engine_->GetSource(&source);
  if (SUCCEEDED(hr)) {
    hr = engine_->GetSink(MF_CAPTURE_ENGINE_SINK_TYPE_PHOTO, &sink);
  }
  ComPtr<IMFCapturePhotoSink> photo;
  if (SUCCEEDED(hr)) hr = sink.As(&photo);

  DWORD stream =
      static_cast<DWORD>(MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_PHOTO);
  ComPtr<IMFMediaType> source_type;
  if (SUCCEEDED(hr)) {
    hr = source->GetCurrentDeviceMediaType(stream, &source_type);
    if (FAILED(hr)) {
      stream = static_cast<DWORD>(
          MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_VIDEO_PREVIEW);
      hr = source->GetCurrentDeviceMediaType(stream, &source_type);
    }
  }
  ComPtr<IMFMediaType> type;
  if (SUCCEEDED(hr)) hr = MFCreateMediaType(&type);
  if (SUCCEEDED(hr)) hr = source_type->CopyAllItems(type.Get());
  if (SUCCEEDED(hr)) hr = type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Image);
  if (SUCCEEDED(hr)) {
    hr = type->SetGUID(MF_MT_SUBTYPE, GUID_ContainerFormatJpeg);
  }
  if (SUCCEEDED(hr)) {
    photo->RemoveAllStreams();
    DWORD index = 0;
    hr = photo->AddStream(stream, type.Get(), nullptr, &index);
  }
  if (SUCCEEDED(hr)) {
    output_path_ = NewCapturePath(false);
    if (output_path_.empty()) {
      hr = E_FAIL;
    } else {
      hr = photo->SetOutputFileName(output_path_.c_str());
    }
  }
  if (SUCCEEDED(hr)) {
    photo_pending_ = true;
    hr = engine_->TakePhoto();
    if (FAILED(hr)) photo_pending_ = false;
  }
  if (FAILED(hr)) {
    FinishWithHr("Unable to take the photo", hr);
    return false;
  }
  return true;
}

bool CaptureSession::StartRecording() {
  ComPtr<IMFCaptureSource> source;
  ComPtr<IMFCaptureSink> sink;
  HRESULT hr = engine_->GetSource(&source);
  if (SUCCEEDED(hr)) {
    hr = engine_->GetSink(MF_CAPTURE_ENGINE_SINK_TYPE_RECORD, &sink);
  }
  ComPtr<IMFCaptureRecordSink> record;
  if (SUCCEEDED(hr)) hr = sink.As(&record);

  const DWORD video_stream = static_cast<DWORD>(
      MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_VIDEO_RECORD);
  ComPtr<IMFMediaType> source_type;
  if (SUCCEEDED(hr)) {
    hr = source->GetCurrentDeviceMediaType(video_stream, &source_type);
  }
  ComPtr<IMFMediaType> video_type;
  if (SUCCEEDED(hr)) hr = MFCreateMediaType(&video_type);
  if (SUCCEEDED(hr)) {
    video_type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video);
    video_type->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_H264);
    video_type->SetUINT32(MF_MT_AVG_BITRATE, 8000000);
    SetFrameInfo(source_type.Get(), video_type.Get());
    record->RemoveAllStreams();
    DWORD index = 0;
    hr = record->AddStream(video_stream, video_type.Get(), nullptr, &index);
  }
  if (SUCCEEDED(hr) && has_audio_) {
    ComPtr<IMFMediaType> audio_type;
    if (SUCCEEDED(MFCreateMediaType(&audio_type))) {
      audio_type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Audio);
      audio_type->SetGUID(MF_MT_SUBTYPE, MFAudioFormat_AAC);
      audio_type->SetUINT32(MF_MT_AUDIO_BITS_PER_SAMPLE, 16);
      audio_type->SetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, 44100);
      audio_type->SetUINT32(MF_MT_AUDIO_NUM_CHANNELS, 2);
      audio_type->SetUINT32(MF_MT_AUDIO_AVG_BYTES_PER_SECOND, 16000);
      audio_type->SetUINT32(MF_MT_AUDIO_BLOCK_ALIGNMENT, 1);
      DWORD index = 0;
      record->AddStream(
          static_cast<DWORD>(
              MF_CAPTURE_ENGINE_PREFERRED_SOURCE_STREAM_FOR_AUDIO),
          audio_type.Get(), nullptr, &index);
    }
  }
  if (SUCCEEDED(hr)) {
    output_path_ = NewCapturePath(true);
    if (output_path_.empty()) {
      hr = E_FAIL;
    } else {
      hr = record->SetOutputFileName(output_path_.c_str());
    }
  }
  if (SUCCEEDED(hr)) {
    record_starting_ = true;
    hr = engine_->StartRecord();
    if (FAILED(hr)) record_starting_ = false;
  }
  if (FAILED(hr)) {
    FinishWithHr("Unable to record the video", hr);
    return false;
  }
  return true;
}

void CaptureSession::StopRecording() {
  if (!recording_ || stopping_record_ || !engine_) return;
  stopping_record_ = true;
  if (window_) KillTimer(window_, kMaxDurationTimer);
  if (stop_button_) EnableWindow(stop_button_, FALSE);
  HRESULT hr = engine_->StopRecord(TRUE, FALSE);
  if (FAILED(hr)) {
    stopping_record_ = false;
    FinishWithHr("Unable to stop the recording", hr);
  }
}

void CaptureSession::Cancel() {
  if (done_) return;
  cancelling_ = true;
  if (window_) {
    KillTimer(window_, kAutoPressTimer);
    KillTimer(window_, kAutoStopTimer);
    KillTimer(window_, kMaxDurationTimer);
  }
  if (primary_button_) EnableWindow(primary_button_, FALSE);
  if (recording_) {
    StopRecording();
    return;
  }
  if (photo_pending_ || record_starting_) {
    // Wait for the in-flight engine callback so the file handle is released cleanly.
    return;
  }
  Finish(CameraStatus::kCancelled, "");
}

void CaptureSession::Finish(CameraStatus status, const std::string &message) {
  if (done_) return;
  result_.status = status;
  result_.message = message;
  if (status != CameraStatus::kOk) result_.path.clear();
  done_ = true;
  if (window_) PostMessageW(window_, WM_NULL, 0, 0);
}

void CaptureSession::FinishWithHr(const char *what, HRESULT hr) {
  Finish(IsAccessDenied(hr) ? CameraStatus::kPermissionDenied
                            : CameraStatus::kIoError,
         IsAccessDenied(hr)
             ? "Camera access is blocked. Allow desktop apps to use the camera "
               "in Windows Settings > Privacy & security > Camera."
             : HrMessage(what, hr));
}

void CaptureSession::ShutdownEngine() {
  if (!engine_) return;
  if (recording_ && !stopping_record_) {
    stopping_record_ = true;
    engine_->StopRecord(TRUE, FALSE);
  }
  if (preview_running_) {
    engine_->StopPreview();
  }
  for (int i = 0; i < 60 && (preview_running_ || recording_ || photo_pending_);
       ++i) {
    CameraEvent event;
    while (callback_ && callback_->Pop(&event)) {
      if (event.type == MF_CAPTURE_ENGINE_PREVIEW_STOPPED) {
        preview_running_ = false;
      } else if (event.type == MF_CAPTURE_ENGINE_RECORD_STOPPED) {
        recording_ = false;
        stopping_record_ = false;
      } else if (event.type == MF_CAPTURE_ENGINE_PHOTO_TAKEN) {
        photo_pending_ = false;
      }
    }
    if (preview_running_ || recording_ || photo_pending_) Sleep(25);
  }
}

LRESULT CALLBACK CaptureSession::WindowProc(HWND hwnd, UINT message,
                                            WPARAM wparam, LPARAM lparam) {
  if (message == WM_NCCREATE) {
    auto *create = reinterpret_cast<CREATESTRUCTW *>(lparam);
    SetWindowLongPtrW(hwnd, GWLP_USERDATA,
                      reinterpret_cast<LONG_PTR>(create->lpCreateParams));
  }
  auto *self = reinterpret_cast<CaptureSession *>(
      GetWindowLongPtrW(hwnd, GWLP_USERDATA));
  if (message == WM_NCDESTROY) {
    SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
    if (self) {
      self->window_ = nullptr;
      self->done_ = true;
    }
    return DefWindowProcW(hwnd, message, wparam, lparam);
  }
  if (self) return self->HandleMessage(hwnd, message, wparam, lparam);
  return DefWindowProcW(hwnd, message, wparam, lparam);
}

LRESULT CaptureSession::HandleMessage(HWND hwnd, UINT message, WPARAM wparam,
                                      LPARAM lparam) {
  switch (message) {
    case kCameraEventMessage:
      OnEngineEvents();
      return 0;
    case WM_COMMAND:
      switch (LOWORD(wparam)) {
        case kIdCancel:
          Cancel();
          return 0;
        case kIdPrimary:
          StartCapture();
          return 0;
        case kIdStop:
          StopRecording();
          return 0;
      }
      break;
    case WM_TIMER:
      if (wparam == kAutoPressTimer) {
        KillTimer(hwnd, kAutoPressTimer);
        StartCapture();
        return 0;
      }
      if (wparam == kAutoStopTimer) {
        KillTimer(hwnd, kAutoStopTimer);
        StopRecording();
        return 0;
      }
      if (wparam == kMaxDurationTimer) {
        KillTimer(hwnd, kMaxDurationTimer);
        StopRecording();
        return 0;
      }
      break;
    case WM_SIZE:
      if (engine_ && preview_running_) {
        ComPtr<IMFCaptureSink> sink;
        ComPtr<IMFCapturePreviewSink> preview;
        if (SUCCEEDED(engine_->GetSink(MF_CAPTURE_ENGINE_SINK_TYPE_PREVIEW,
                                       &sink)) &&
            SUCCEEDED(sink.As(&preview))) {
          preview->UpdateVideo(nullptr, nullptr, nullptr);
        }
      }
      break;
    case WM_CLOSE:
      Cancel();
      return 0;
  }
  return DefWindowProcW(hwnd, message, wparam, lparam);
}

}  // namespace xue_hua_file_operations
