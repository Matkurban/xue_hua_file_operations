#include "camera/camera_capture.h"

#include <glib/gstdio.h>

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstring>
#include <string>
#include <vector>

#include "camera/camera_candidate.h"
#include "camera/camera_response.h"
#include "camera/camera_ui.h"
#include "camera/capture_session.h"

#ifdef XUE_HUA_HAVE_GSTREAMER
#include <gst/gst.h>
#endif

void xue_hua_camera_target_size(int width, int height, double max_width,
                                double max_height, int* out_width,
                                int* out_height) {
  double factor = 1.0;
  if (std::isfinite(max_width) && max_width > 0 && width > 0) {
    factor = std::max(factor, width / max_width);
  }
  if (std::isfinite(max_height) && max_height > 0 && height > 0) {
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

#ifndef XUE_HUA_HAVE_GSTREAMER

bool xue_hua_camera_is_built_in(void) { return false; }

XueHuaCameraResult xue_hua_camera_capture(GtkWindow*,
                                          const XueHuaCameraOptions&) {
  XueHuaCameraResult result;
  result.status = XueHuaCameraStatus::kUnsupported;
  result.message =
      "Camera capture is unavailable: the plugin was built without GStreamer "
      "(install the GStreamer development packages and rebuild)";
  return result;
}

#else  // XUE_HUA_HAVE_GSTREAMER

namespace {

using xue_hua_file_operations::CameraCandidate;
using xue_hua_file_operations::CameraDialogResponse;
using xue_hua_file_operations::CameraUi;
using xue_hua_file_operations::CaptureSession;

const char kTestSourceEnv[] = "XUE_HUA_CAMERA_TEST_SOURCE";
const char kTestAutoEnv[] = "XUE_HUA_CAMERA_TEST_AUTO";

bool FactoryExists(const char* name) {
  GstElementFactory* factory = gst_element_factory_find(name);
  if (factory == nullptr) return false;
  gst_object_unref(factory);
  return true;
}

std::vector<CameraCandidate> FindSources(bool prefer_front) {
  std::vector<CameraCandidate> sources;
  const char* test_source = g_getenv(kTestSourceEnv);
  if (test_source != nullptr && test_source[0] != '\0') {
    CameraCandidate candidate;
    candidate.is_test_source = true;
    candidate.test_source_element = test_source;
    candidate.name = "test source";
    sources.push_back(candidate);
    return sources;
  }
  if (!FactoryExists("v4l2src")) return sources;

  GstDeviceMonitor* monitor = gst_device_monitor_new();
  gst_device_monitor_add_filter(monitor, "Video/Source", nullptr);
  GList* devices = gst_device_monitor_get_devices(monitor);
  std::vector<CameraCandidate> front;
  std::vector<CameraCandidate> other;
  for (GList* it = devices; it != nullptr; it = it->next) {
    GstDevice* device = GST_DEVICE(it->data);
    g_autofree gchar* name = gst_device_get_display_name(device);
    GstStructure* props = gst_device_get_properties(device);
    const gchar* path =
        props != nullptr ? gst_structure_get_string(props, "device.path")
                         : nullptr;
    if (path == nullptr) {
      if (props != nullptr) gst_structure_free(props);
      continue;
    }
    CameraCandidate candidate;
    candidate.is_test_source = false;
    candidate.device_path = path;
    candidate.name = name != nullptr ? name : path;
    std::string lower = candidate.name;
    std::transform(lower.begin(), lower.end(), lower.begin(),
                   [](unsigned char c) {
                     return static_cast<char>(std::tolower(c));
                   });
    const bool is_front = lower.find("front") != std::string::npos ||
                          lower.find("user") != std::string::npos ||
                          lower.find("integrated") != std::string::npos ||
                          lower.find("built-in") != std::string::npos;
    (is_front ? front : other).push_back(candidate);
    gst_structure_free(props);
  }
  g_list_free_full(devices, g_object_unref);
  g_object_unref(monitor);

  const std::vector<CameraCandidate>& first = prefer_front ? front : other;
  const std::vector<CameraCandidate>& second = prefer_front ? other : front;
  sources.insert(sources.end(), first.begin(), first.end());
  sources.insert(sources.end(), second.begin(), second.end());
  return sources;
}

gboolean UpdatePreview(gpointer user_data) {
  CameraUi* ui = static_cast<CameraUi*>(user_data);
  if (ui->dialog == nullptr) return G_SOURCE_REMOVE;
  GdkPixbuf* frame = ui->session->PullFrame();
  if (frame == nullptr) return G_SOURCE_CONTINUE;
  if (ui->last_frame != nullptr) g_object_unref(ui->last_frame);
  ui->last_frame = frame;

  int width = gdk_pixbuf_get_width(frame);
  int height = gdk_pixbuf_get_height(frame);
  int view_width = 0;
  int view_height = 0;
  xue_hua_camera_target_size(width, height, 640, 480, &view_width,
                             &view_height);
  GdkPixbuf* scaled =
      view_width == width
          ? static_cast<GdkPixbuf*>(g_object_ref(frame))
          : gdk_pixbuf_scale_simple(frame, view_width, view_height,
                                    GDK_INTERP_NEAREST);
  gtk_image_set_from_pixbuf(GTK_IMAGE(ui->image), scaled);
  g_object_unref(scaled);
  return G_SOURCE_CONTINUE;
}

gboolean AutoRespond(gpointer user_data) {
  CameraUi* ui = static_cast<CameraUi*>(user_data);
  ui->auto_timer_id = 0;
  if (ui->dialog != nullptr) {
    gtk_dialog_response(
        GTK_DIALOG(ui->dialog),
        GPOINTER_TO_INT(
            g_object_get_data(G_OBJECT(ui->dialog), "auto-response")));
  }
  return G_SOURCE_REMOVE;
}

gboolean TimedStop(gpointer user_data) {
  CameraUi* ui = static_cast<CameraUi*>(user_data);
  ui->max_duration_timer_id = 0;
  if (ui->dialog != nullptr) {
    gtk_dialog_response(GTK_DIALOG(ui->dialog),
                        static_cast<gint>(CameraDialogResponse::kStop));
  }
  return G_SOURCE_REMOVE;
}

XueHuaCameraResult SavePhoto(const XueHuaCameraOptions& options,
                             GdkPixbuf* frame) {
  XueHuaCameraResult result;
  int width = gdk_pixbuf_get_width(frame);
  int height = gdk_pixbuf_get_height(frame);
  int target_width = width;
  int target_height = height;
  xue_hua_camera_target_size(width, height, options.max_width,
                             options.max_height, &target_width,
                             &target_height);
  GdkPixbuf* output =
      (target_width == width && target_height == height)
          ? static_cast<GdkPixbuf*>(g_object_ref(frame))
          : gdk_pixbuf_scale_simple(frame, target_width, target_height,
                                    GDK_INTERP_BILINEAR);

  g_autofree gchar* tmp_dir =
      g_build_filename(g_get_tmp_dir(), "xue_hua_file_operations", nullptr);
  g_mkdir_with_parents(tmp_dir, 0755);
  g_autofree gchar* uuid = g_uuid_string_random();
  g_autofree gchar* path =
      g_strdup_printf("%s/capture_%s.jpg", tmp_dir, uuid);
  const int quality =
      (options.image_quality >= 0 && options.image_quality <= 100)
          ? options.image_quality
          : 95;
  g_autofree gchar* quality_text = g_strdup_printf("%d", quality);
  GError* error = nullptr;
  if (!gdk_pixbuf_save(output, path, "jpeg", &error, "quality", quality_text,
                       nullptr)) {
    result.status = XueHuaCameraStatus::kIoError;
    result.message = error != nullptr ? error->message : "Unable to save photo";
    if (error != nullptr) g_error_free(error);
  } else {
    result.status = XueHuaCameraStatus::kOk;
    result.path = path;
  }
  g_object_unref(output);
  return result;
}

}  // namespace

bool xue_hua_camera_is_built_in(void) { return true; }

XueHuaCameraResult xue_hua_camera_capture(GtkWindow* parent,
                                          const XueHuaCameraOptions& options) {
  XueHuaCameraResult result;
  static bool gst_ready = false;
  if (!gst_ready) {
    gst_init(nullptr, nullptr);
    gst_ready = true;
  }

  std::vector<CameraCandidate> sources = FindSources(options.prefer_front);
  if (sources.empty()) {
    result.status = XueHuaCameraStatus::kUnsupported;
    result.message = "No camera was found on this device";
    return result;
  }

  CaptureSession session(options);
  XueHuaCameraResult start_error;
  bool started = false;
  for (const CameraCandidate& source : sources) {
    XueHuaCameraResult attempt;
    if (session.Start(source, &attempt)) {
      started = true;
      break;
    }
    start_error = attempt;
    if (attempt.status == XueHuaCameraStatus::kUnsupported) break;
  }
  if (!started) return start_error;

  CameraUi ui;
  ui.session = &session;
  ui.dialog = gtk_dialog_new_with_buttons(
      options.is_video ? "Record video" : "Take photo", parent,
      static_cast<GtkDialogFlags>(GTK_DIALOG_MODAL |
                                  GTK_DIALOG_DESTROY_WITH_PARENT),
      "_Cancel", GTK_RESPONSE_CANCEL, nullptr);
  // Zero out ui.dialog if the parent window destroys it during gtk_dialog_run.
  g_signal_connect(ui.dialog, "destroy", G_CALLBACK(gtk_widget_destroyed),
                   &ui.dialog);

  GtkWidget* content = gtk_dialog_get_content_area(GTK_DIALOG(ui.dialog));
  ui.image = gtk_image_new();
  gtk_widget_set_size_request(ui.image, 320, 240);
  gtk_box_pack_start(GTK_BOX(content), ui.image, TRUE, TRUE, 0);
  if (options.is_video) {
    ui.record = gtk_dialog_add_button(
        GTK_DIALOG(ui.dialog), "_Record",
        static_cast<gint>(CameraDialogResponse::kRecord));
    ui.stop = gtk_dialog_add_button(
        GTK_DIALOG(ui.dialog), "_Stop",
        static_cast<gint>(CameraDialogResponse::kStop));
  } else {
    ui.shutter = gtk_dialog_add_button(
        GTK_DIALOG(ui.dialog), "_Take photo",
        static_cast<gint>(CameraDialogResponse::kShutter));
  }
  gtk_widget_show_all(content);
  if (ui.stop != nullptr) gtk_widget_hide(ui.stop);

  guint preview_id = g_timeout_add(33, UpdatePreview, &ui);
  const char* auto_env = g_getenv(kTestAutoEnv);
  const bool auto_mode = auto_env != nullptr && strcmp(auto_env, "1") == 0;
  if (auto_mode) {
    g_object_set_data(
        G_OBJECT(ui.dialog), "auto-response",
        GINT_TO_POINTER(static_cast<gint>(
            options.is_video ? CameraDialogResponse::kRecord
                             : CameraDialogResponse::kShutter)));
    ui.auto_timer_id = g_timeout_add(1500, AutoRespond, &ui);
  }
  gtk_widget_show(ui.dialog);

  bool recording = false;
  bool done = false;
  while (!done && ui.dialog != nullptr) {
    gint response = gtk_dialog_run(GTK_DIALOG(ui.dialog));
    if (response == static_cast<gint>(CameraDialogResponse::kShutter)) {
      if (ui.last_frame == nullptr) continue;
      result = SavePhoto(options, ui.last_frame);
      done = true;
    } else if (response == static_cast<gint>(CameraDialogResponse::kRecord)) {
      session.StartRecording();
      recording = true;
      if (ui.record != nullptr) gtk_widget_hide(ui.record);
      if (ui.stop != nullptr) gtk_widget_show(ui.stop);
      if (options.max_duration_seconds > 0) {
        if (ui.max_duration_timer_id != 0) {
          g_source_remove(ui.max_duration_timer_id);
        }
        ui.max_duration_timer_id = g_timeout_add_seconds(
            static_cast<guint>(options.max_duration_seconds), TimedStop, &ui);
      }
      if (auto_mode && ui.dialog != nullptr) {
        if (ui.auto_timer_id != 0) {
          g_source_remove(ui.auto_timer_id);
        }
        g_object_set_data(
            G_OBJECT(ui.dialog), "auto-response",
            GINT_TO_POINTER(static_cast<gint>(CameraDialogResponse::kStop)));
        ui.auto_timer_id = g_timeout_add(2000, AutoRespond, &ui);
      }
    } else if (response == static_cast<gint>(CameraDialogResponse::kStop)) {
      if (!recording) continue;
      if (session.StopRecording()) {
        result.status = XueHuaCameraStatus::kOk;
        result.path = session.output_path();
      } else {
        result.status = XueHuaCameraStatus::kIoError;
        result.message = "Unable to finalize the recorded video";
      }
      done = true;
    } else {
      result.status = XueHuaCameraStatus::kCancelled;
      if (recording) {
        session.StopRecording();
      }
      done = true;
    }
  }

  g_source_remove(preview_id);
  if (ui.auto_timer_id != 0) {
    g_source_remove(ui.auto_timer_id);
    ui.auto_timer_id = 0;
  }
  if (ui.max_duration_timer_id != 0) {
    g_source_remove(ui.max_duration_timer_id);
    ui.max_duration_timer_id = 0;
  }
  if (ui.dialog != nullptr) {
    gtk_widget_destroy(ui.dialog);
  }
  if (ui.last_frame != nullptr) g_object_unref(ui.last_frame);

  const std::string recorded_path = session.output_path();
  session.Teardown();
  if (result.status != XueHuaCameraStatus::kOk && !recorded_path.empty()) {
    g_remove(recorded_path.c_str());
  }
  return result;
}

#endif  // XUE_HUA_HAVE_GSTREAMER
