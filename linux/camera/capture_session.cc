#include "camera/capture_session.h"

#include <glib/gstdio.h>

#include <cstring>

#ifdef XUE_HUA_HAVE_GSTREAMER
#include <gst/app/gstappsink.h>
#include <gst/video/video.h>
#endif

namespace xue_hua_file_operations {

#ifndef XUE_HUA_HAVE_GSTREAMER

CaptureSession::CaptureSession(const XueHuaCameraOptions& options)
    : options_(options) {}

CaptureSession::~CaptureSession() = default;

bool CaptureSession::Start(const CameraCandidate&, XueHuaCameraResult* result) {
  result->status = XueHuaCameraStatus::kUnsupported;
  result->message = "GStreamer is not available in this build";
  return false;
}

GdkPixbuf* CaptureSession::PullFrame() { return nullptr; }

void CaptureSession::StartRecording() {}

bool CaptureSession::StopRecording() { return false; }

void CaptureSession::Teardown() {}

#else  // XUE_HUA_HAVE_GSTREAMER

namespace {

bool FactoryExists(const char* name) {
  GstElementFactory* factory = gst_element_factory_find(name);
  if (factory == nullptr) return false;
  gst_object_unref(factory);
  return true;
}

bool PickVideoEncoder(VideoEncoder* out) {
  if (FactoryExists("x264enc") && FactoryExists("h264parse") &&
      FactoryExists("mp4mux")) {
    *out = {"x264enc tune=zerolatency speed-preset=veryfast ! h264parse ! "
            "mp4mux name=mux",
            ".mp4"};
    return true;
  }
  if (FactoryExists("openh264enc") && FactoryExists("h264parse") &&
      FactoryExists("mp4mux")) {
    *out = {"openh264enc ! h264parse ! mp4mux name=mux", ".mp4"};
    return true;
  }
  if (FactoryExists("vp8enc") && FactoryExists("webmmux")) {
    *out = {"vp8enc deadline=1 cpu-used=8 ! webmmux name=mux", ".webm"};
    return true;
  }
  return false;
}

}  // namespace

CaptureSession::CaptureSession(const XueHuaCameraOptions& options)
    : options_(options) {}

CaptureSession::~CaptureSession() { Teardown(); }

bool CaptureSession::Start(const CameraCandidate& source,
                           XueHuaCameraResult* result) {
  output_path_.clear();

  std::string source_desc =
      source.is_test_source
          ? (source.test_source_element + " name=src is-live=true")
          : "v4l2src name=src";

  std::string description =
      source_desc +
      " ! videoconvert ! tee name=t "
      "t. ! queue leaky=downstream max-size-buffers=2 ! videoconvert ! "
      "video/x-raw,format=RGB ! appsink name=preview max-buffers=1 "
      "drop=true sync=false";

  if (options_.is_video) {
    if (!PickVideoEncoder(&encoder_)) {
      result->status = XueHuaCameraStatus::kUnsupported;
      result->message =
          "No video encoder found; install the GStreamer 'good' plugins "
          "(vp8enc / webmmux) or 'ugly' plugins (x264enc)";
      return false;
    }
    g_autofree gchar* tmp_dir = g_build_filename(
        g_get_tmp_dir(), "xue_hua_file_operations", nullptr);
    g_mkdir_with_parents(tmp_dir, 0755);
    g_autofree gchar* uuid = g_uuid_string_random();
    g_autofree gchar* file = g_strdup_printf("%s/capture_%s%s", tmp_dir, uuid,
                                             encoder_.extension.c_str());
    output_path_ = file;
    description +=
        " t. ! queue ! valve name=rv drop=true ! videoconvert ! " +
        encoder_.chain + " ! filesink name=out";
  }

  GError* error = nullptr;
  pipeline_ = gst_parse_launch(description.c_str(), &error);
  if (pipeline_ == nullptr || error != nullptr) {
    result->status = XueHuaCameraStatus::kIoError;
    result->message = error != nullptr ? error->message : "Invalid pipeline";
    if (error != nullptr) g_error_free(error);
    Teardown();
    if (!output_path_.empty()) {
      g_remove(output_path_.c_str());
      output_path_.clear();
    }
    return false;
  }

  if (!source.is_test_source && !source.device_path.empty()) {
    GstElement* src = gst_bin_get_by_name(GST_BIN(pipeline_), "src");
    if (src != nullptr) {
      g_object_set(src, "device", source.device_path.c_str(), nullptr);
      gst_object_unref(src);
    }
  }

  if (options_.is_video && !output_path_.empty()) {
    GstElement* sink = gst_bin_get_by_name(GST_BIN(pipeline_), "out");
    if (sink != nullptr) {
      // async=FALSE prevents valve(drop=true) from stalling preroll for 5s.
      g_object_set(sink, "location", output_path_.c_str(), "async", FALSE,
                   nullptr);
      gst_object_unref(sink);
    }
  }

  preview_sink_ = gst_bin_get_by_name(GST_BIN(pipeline_), "preview");
  valve_ = options_.is_video ? gst_bin_get_by_name(GST_BIN(pipeline_), "rv")
                             : nullptr;

  if (gst_element_set_state(pipeline_, GST_STATE_PLAYING) ==
      GST_STATE_CHANGE_FAILURE) {
    FillErrorFromBus(result);
    Teardown();
    if (!output_path_.empty()) {
      g_remove(output_path_.c_str());
      output_path_.clear();
    }
    return false;
  }

  GstState state;
  GstStateChangeReturn change =
      gst_element_get_state(pipeline_, &state, nullptr, 5 * GST_SECOND);
  if (change == GST_STATE_CHANGE_FAILURE || change == GST_STATE_CHANGE_ASYNC) {
    FillErrorFromBus(result);
    Teardown();
    if (!output_path_.empty()) {
      g_remove(output_path_.c_str());
      output_path_.clear();
    }
    return false;
  }
  return true;
}

GdkPixbuf* CaptureSession::PullFrame() {
  if (preview_sink_ == nullptr) return nullptr;
  GstSample* sample =
      gst_app_sink_try_pull_sample(GST_APP_SINK(preview_sink_), 0);
  if (sample == nullptr) return nullptr;
  GdkPixbuf* pixbuf = nullptr;
  GstCaps* caps = gst_sample_get_caps(sample);
  GstBuffer* buffer = gst_sample_get_buffer(sample);
  GstVideoInfo info;
  GstMapInfo map;
  if (caps != nullptr && buffer != nullptr &&
      gst_video_info_from_caps(&info, caps) &&
      gst_buffer_map(buffer, &map, GST_MAP_READ)) {
    const int width = GST_VIDEO_INFO_WIDTH(&info);
    const int height = GST_VIDEO_INFO_HEIGHT(&info);
    const int src_stride = GST_VIDEO_INFO_PLANE_STRIDE(&info, 0);
    pixbuf = gdk_pixbuf_new(GDK_COLORSPACE_RGB, FALSE, 8, width, height);
    if (pixbuf != nullptr) {
      guchar* dst = gdk_pixbuf_get_pixels(pixbuf);
      const int dst_stride = gdk_pixbuf_get_rowstride(pixbuf);
      for (int y = 0; y < height; ++y) {
        if (static_cast<gsize>(y) * src_stride + width * 3 > map.size) {
          break;
        }
        memcpy(dst + y * dst_stride, map.data + y * src_stride, width * 3);
      }
    }
    gst_buffer_unmap(buffer, &map);
  }
  gst_sample_unref(sample);
  return pixbuf;
}

void CaptureSession::StartRecording() {
  if (valve_ != nullptr) g_object_set(valve_, "drop", FALSE, nullptr);
}

bool CaptureSession::StopRecording() {
  if (pipeline_ == nullptr) return false;
  gst_element_send_event(pipeline_, gst_event_new_eos());
  GstBus* bus = gst_element_get_bus(pipeline_);
  bool ok = false;
  const gint64 deadline = g_get_monotonic_time() + 30 * G_USEC_PER_SEC;
  while (g_get_monotonic_time() < deadline) {
    if (preview_sink_ != nullptr) {
      while (GstSample* sample = gst_app_sink_try_pull_sample(
                 GST_APP_SINK(preview_sink_), 0)) {
        gst_sample_unref(sample);
      }
    }
    GstMessage* message = gst_bus_timed_pop_filtered(
        bus, 20 * GST_MSECOND,
        static_cast<GstMessageType>(GST_MESSAGE_EOS | GST_MESSAGE_ERROR));
    if (message == nullptr) continue;
    if (GST_MESSAGE_TYPE(message) == GST_MESSAGE_EOS) {
      ok = true;
      gst_message_unref(message);
      break;
    } else {
      GError* error = nullptr;
      gchar* debug = nullptr;
      gst_message_parse_error(message, &error, &debug);
      g_printerr(
          "xue_hua_file_operations: GStreamer error while finalizing: %s (%s)\n",
          error != nullptr ? error->message : "?",
          debug != nullptr ? debug : "");
      if (error != nullptr) g_error_free(error);
      g_free(debug);
      gst_message_unref(message);
      break;
    }
  }
  if (!ok) {
    g_printerr("xue_hua_file_operations: recording finalization did not complete\n");
  }
  gst_object_unref(bus);
  return ok;
}

void CaptureSession::FillErrorFromBus(XueHuaCameraResult* result) {
  result->status = XueHuaCameraStatus::kIoError;
  result->message = "Unable to start the camera";
  GstBus* bus = gst_element_get_bus(pipeline_);
  GstMessage* message =
      gst_bus_timed_pop_filtered(bus, 2 * GST_SECOND, GST_MESSAGE_ERROR);
  if (message != nullptr) {
    GError* error = nullptr;
    gchar* debug = nullptr;
    gst_message_parse_error(message, &error, &debug);
    if (error != nullptr) {
      result->message = error->message;
      const bool denied =
          g_error_matches(error, GST_RESOURCE_ERROR,
                          GST_RESOURCE_ERROR_NOT_AUTHORIZED) ||
          (debug != nullptr &&
           (strstr(debug, "Permission denied") != nullptr ||
            strstr(debug, "permission denied") != nullptr));
      if (denied) result->status = XueHuaCameraStatus::kPermissionDenied;
      g_error_free(error);
    }
    g_free(debug);
    gst_message_unref(message);
  }
  gst_object_unref(bus);
}

void CaptureSession::Teardown() {
  if (pipeline_ != nullptr) {
    gst_element_set_state(pipeline_, GST_STATE_NULL);
  }
  if (preview_sink_ != nullptr) {
    gst_object_unref(preview_sink_);
    preview_sink_ = nullptr;
  }
  if (valve_ != nullptr) {
    gst_object_unref(valve_);
    valve_ = nullptr;
  }
  if (pipeline_ != nullptr) {
    gst_object_unref(pipeline_);
    pipeline_ = nullptr;
  }
}

#endif  // XUE_HUA_HAVE_GSTREAMER

}  // namespace xue_hua_file_operations
