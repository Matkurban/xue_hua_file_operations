#ifndef NOMINMAX
#define NOMINMAX
#endif

#include "camera/jpeg_reencoder.h"

#include <windows.h>
#include <ocidl.h>
#include <propidl.h>
#include <wincodec.h>
#include <wrl/client.h>

#include <algorithm>
#include <cmath>

namespace xue_hua_file_operations {

using Microsoft::WRL::ComPtr;

void CameraTargetSize(int width, int height, double max_width,
                      double max_height, int *out_width, int *out_height) {
  double factor = 1.0;
  if (std::isfinite(max_width) && max_width > 0) {
    factor = std::max(factor, width / max_width);
  }
  if (std::isfinite(max_height) && max_height > 0) {
    factor = std::max(factor, height / max_height);
  }
  if (factor <= 1.0) {
    *out_width = width;
    *out_height = height;
    return;
  }
  *out_width = std::max(1, static_cast<int>(std::floor(width / factor)));
  *out_height = std::max(1, static_cast<int>(std::floor(height / factor)));
}

bool ReencodeJpeg(const std::wstring &path, const CameraOptions &options) {
  const bool resize =
      (std::isfinite(options.max_width) && options.max_width > 0) ||
      (std::isfinite(options.max_height) && options.max_height > 0);
  const bool quality =
      options.image_quality >= 0 && options.image_quality <= 100;
  if (!resize && !quality) return true;

  const std::wstring temp_path = path + L".tmp";
  bool encoded_ok = false;

  // Release all WIC decoder/encoder/stream handles before MoveFileExW so
  // Windows never fails with ERROR_SHARING_VIOLATION.
  {
    ComPtr<IWICImagingFactory> factory;
    if (SUCCEEDED(CoCreateInstance(CLSID_WICImagingFactory, nullptr,
                                   CLSCTX_INPROC_SERVER,
                                   IID_PPV_ARGS(&factory)))) {
      ComPtr<IWICBitmapDecoder> decoder;
      ComPtr<IWICBitmapFrameDecode> frame;
      UINT width = 0, height = 0;
      if (SUCCEEDED(factory->CreateDecoderFromFilename(
              path.c_str(), nullptr, GENERIC_READ,
              WICDecodeMetadataCacheOnDemand, &decoder)) &&
          SUCCEEDED(decoder->GetFrame(0, &frame)) &&
          SUCCEEDED(frame->GetSize(&width, &height)) && width > 0 &&
          height > 0) {
        int target_w = static_cast<int>(width);
        int target_h = static_cast<int>(height);
        CameraTargetSize(target_w, target_h, options.max_width,
                         options.max_height, &target_w, &target_h);

        ComPtr<IWICBitmapSource> source = frame;
        ComPtr<IWICBitmapScaler> scaler;
        bool scale_ok = true;
        if (target_w != static_cast<int>(width) ||
            target_h != static_cast<int>(height)) {
          if (FAILED(factory->CreateBitmapScaler(&scaler)) ||
              FAILED(scaler->Initialize(frame.Get(), target_w, target_h,
                                        WICBitmapInterpolationModeFant))) {
            scale_ok = false;
          } else {
            source = scaler;
          }
        }

        if (scale_ok) {
          ComPtr<IWICStream> stream;
          ComPtr<IWICBitmapEncoder> encoder;
          ComPtr<IWICBitmapFrameEncode> out_frame;
          ComPtr<IPropertyBag2> bag;
          if (SUCCEEDED(factory->CreateStream(&stream)) &&
              SUCCEEDED(stream->InitializeFromFilename(temp_path.c_str(),
                                                       GENERIC_WRITE)) &&
              SUCCEEDED(factory->CreateEncoder(GUID_ContainerFormatJpeg,
                                               nullptr, &encoder)) &&
              SUCCEEDED(encoder->Initialize(stream.Get(),
                                            WICBitmapEncoderNoCache)) &&
              SUCCEEDED(encoder->CreateNewFrame(&out_frame, &bag))) {
            if (quality) {
              PROPBAG2 option = {};
              option.pstrName = const_cast<LPOLESTR>(L"ImageQuality");
              VARIANT value;
              VariantInit(&value);
              value.vt = VT_R4;
              value.fltVal =
                  std::clamp(options.image_quality, 0, 100) / 100.0f;
              bag->Write(1, &option, &value);
            }
            if (SUCCEEDED(out_frame->Initialize(bag.Get())) &&
                SUCCEEDED(out_frame->SetSize(target_w, target_h))) {
              WICPixelFormatGUID format = GUID_WICPixelFormat24bppBGR;
              out_frame->SetPixelFormat(&format);
              if (SUCCEEDED(out_frame->WriteSource(source.Get(), nullptr)) &&
                  SUCCEEDED(out_frame->Commit()) &&
                  SUCCEEDED(encoder->Commit())) {
                encoded_ok = true;
              }
            }
          }
        }
      }
    }
  }

  if (!encoded_ok) {
    DeleteFileW(temp_path.c_str());
    return false;
  }

  if (!MoveFileExW(temp_path.c_str(), path.c_str(),
                   MOVEFILE_REPLACE_EXISTING)) {
    DeleteFileW(temp_path.c_str());
    return false;
  }
  return true;
}

}  // namespace xue_hua_file_operations
