#include "utils/method_args.h"

namespace xue_hua_file_operations {

using flutter::EncodableList;
using flutter::EncodableMap;
using flutter::EncodableValue;

const EncodableMap *GetArgsMap(const EncodableValue *arguments) {
  if (!arguments || !std::holds_alternative<EncodableMap>(*arguments)) {
    return nullptr;
  }
  return &std::get<EncodableMap>(*arguments);
}

std::string GetStringArg(const EncodableMap *args, const std::string &key) {
  if (!args) return "";
  auto it = args->find(EncodableValue(key));
  if (it == args->end() || !std::holds_alternative<std::string>(it->second)) {
    return "";
  }
  return std::get<std::string>(it->second);
}

bool GetBoolArg(const EncodableMap *args, const std::string &key,
                bool default_value) {
  if (!args) return default_value;
  auto it = args->find(EncodableValue(key));
  if (it == args->end() || !std::holds_alternative<bool>(it->second)) {
    return default_value;
  }
  return std::get<bool>(it->second);
}

std::optional<int64_t> GetIntArg(const EncodableMap *args,
                                 const std::string &key) {
  if (!args) return std::nullopt;
  auto it = args->find(EncodableValue(key));
  if (it == args->end()) return std::nullopt;
  if (std::holds_alternative<int32_t>(it->second)) {
    return static_cast<int64_t>(std::get<int32_t>(it->second));
  }
  if (std::holds_alternative<int64_t>(it->second)) {
    return std::get<int64_t>(it->second);
  }
  return std::nullopt;
}

std::optional<double> GetDoubleArg(const EncodableMap *args,
                                   const std::string &key) {
  if (!args) return std::nullopt;
  auto it = args->find(EncodableValue(key));
  if (it == args->end()) return std::nullopt;
  if (std::holds_alternative<double>(it->second)) {
    return std::get<double>(it->second);
  }
  if (auto integer = GetIntArg(args, key)) {
    return static_cast<double>(*integer);
  }
  return std::nullopt;
}

std::vector<std::string> GetStringListArg(const EncodableMap *args,
                                          const std::string &key) {
  std::vector<std::string> out;
  if (!args) return out;
  auto it = args->find(EncodableValue(key));
  if (it == args->end() || !std::holds_alternative<EncodableList>(it->second)) {
    return out;
  }
  for (const auto &item : std::get<EncodableList>(it->second)) {
    if (std::holds_alternative<std::string>(item)) {
      out.push_back(std::get<std::string>(item));
    }
  }
  return out;
}

const std::vector<uint8_t> *GetBytesArg(const EncodableMap *args,
                                        const std::string &key) {
  if (!args) return nullptr;
  auto it = args->find(EncodableValue(key));
  if (it == args->end() ||
      !std::holds_alternative<std::vector<uint8_t>>(it->second)) {
    return nullptr;
  }
  return &std::get<std::vector<uint8_t>>(it->second);
}

}  // namespace xue_hua_file_operations
