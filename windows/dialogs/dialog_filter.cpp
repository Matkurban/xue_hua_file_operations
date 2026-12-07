#include "dialogs/dialog_filter.h"

#include <utility>

#include "utils/encoding_utils.h"
#include "utils/method_args.h"

namespace xue_hua_file_operations {

namespace {

const std::vector<std::string> &ImageExtensions() {
  static const std::vector<std::string> kExts = {
      "jpg", "jpeg", "png",  "gif",  "bmp", "webp",
      "tif", "tiff", "heic", "heif", "avif", "ico"};
  return kExts;
}

const std::vector<std::string> &VideoExtensions() {
  static const std::vector<std::string> kExts = {
      "mp4", "mov", "m4v", "avi", "mkv", "webm",
      "wmv", "mpg", "mpeg", "3gp", "3g2"};
  return kExts;
}

const std::vector<std::string> &AudioExtensions() {
  static const std::vector<std::string> kExts = {
      "mp3", "wav", "aac", "m4a", "flac", "ogg", "wma", "opus"};
  return kExts;
}

void AppendExtensions(std::vector<std::string> &target,
                      const std::vector<std::string> &source) {
  target.insert(target.end(), source.begin(), source.end());
}

std::vector<std::string> ExtensionsForMime(const std::string &mime) {
  if (mime == "image/*") return ImageExtensions();
  if (mime == "video/*") return VideoExtensions();
  if (mime == "audio/*") return AudioExtensions();

  static const std::pair<const char *, const char *> kMimeToExt[] = {
      {"image/jpeg", "jpg;jpeg"},   {"image/png", "png"},
      {"image/gif", "gif"},         {"image/webp", "webp"},
      {"image/bmp", "bmp"},         {"image/tiff", "tif;tiff"},
      {"image/heic", "heic"},       {"image/heif", "heif"},
      {"image/avif", "avif"},       {"image/x-icon", "ico"},
      {"image/svg+xml", "svg"},     {"video/mp4", "mp4;m4v"},
      {"video/quicktime", "mov"},   {"video/webm", "webm"},
      {"video/x-msvideo", "avi"},   {"video/x-matroska", "mkv"},
      {"video/mpeg", "mpg;mpeg"},   {"video/3gpp", "3gp"},
      {"video/3gpp2", "3g2"},       {"audio/mpeg", "mp3"},
      {"audio/wav", "wav"},         {"audio/x-wav", "wav"},
      {"audio/aac", "aac"},         {"audio/mp4", "m4a"},
      {"audio/flac", "flac"},       {"audio/ogg", "ogg;opus"},
      {"application/pdf", "pdf"},   {"application/zip", "zip"},
      {"application/json", "json"}, {"text/plain", "txt"},
      {"text/csv", "csv"},          {"text/html", "htm;html"},
      {"text/xml", "xml"},          {"application/xml", "xml"},
  };
  std::vector<std::string> out;
  for (const auto &[key, exts] : kMimeToExt) {
    if (mime == key) {
      std::string list(exts);
      size_t start = 0;
      while (start <= list.size()) {
        size_t sep = list.find(';', start);
        if (sep == std::string::npos) {
          out.push_back(list.substr(start));
          break;
        }
        out.push_back(list.substr(start, sep - start));
        start = sep + 1;
      }
      break;
    }
  }
  return out;
}

}  // namespace

std::vector<std::string> FilterExtensionsFromArgs(
    const flutter::EncodableMap *args) {
  std::vector<std::string> extensions;
  for (auto ext : GetStringListArg(args, "allowedExtensions")) {
    while (!ext.empty() && (ext.front() == ' ' || ext.front() == '.')) {
      ext.erase(ext.begin());
    }
    while (!ext.empty() && ext.back() == ' ') {
      ext.pop_back();
    }
    if (!ext.empty()) extensions.push_back(ext);
  }
  for (const auto &mime : GetStringListArg(args, "allowedMimeTypes")) {
    AppendExtensions(extensions, ExtensionsForMime(mime));
  }
  if (!extensions.empty()) return extensions;

  std::string type = GetStringArg(args, "type");
  if (type == "image") return ImageExtensions();
  if (type == "video") return VideoExtensions();
  if (type == "audio") return AudioExtensions();
  if (type == "media") {
    AppendExtensions(extensions, ImageExtensions());
    AppendExtensions(extensions, VideoExtensions());
  }
  return extensions;
}

DialogFilter BuildDialogFilter(const std::vector<std::string> &extensions) {
  DialogFilter filter;
  if (extensions.empty()) return filter;

  std::wstring spec;
  for (size_t i = 0; i < extensions.size(); ++i) {
    if (i > 0) spec += L";";
    spec += L"*.";
    spec += Utf8ToWide(extensions[i]);
  }
  filter.name = L"Allowed files";
  filter.spec = spec;
  filter.valid = true;
  return filter;
}

void ApplyDialogFilter(IFileDialog *dialog, const DialogFilter &filter) {
  if (!filter.valid) return;
  COMDLG_FILTERSPEC spec = {};
  spec.pszName = filter.name.c_str();
  spec.pszSpec = filter.spec.c_str();
  dialog->SetFileTypes(1, &spec);
  dialog->SetFileTypeIndex(1);
}

}  // namespace xue_hua_file_operations
