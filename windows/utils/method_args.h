#ifndef XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_METHOD_ARGS_H_
#define XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_METHOD_ARGS_H_

#include <flutter/encodable_value.h>

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace xue_hua_file_operations {

const flutter::EncodableMap *GetArgsMap(const flutter::EncodableValue *arguments);
std::string GetStringArg(const flutter::EncodableMap *args, const std::string &key);
bool GetBoolArg(const flutter::EncodableMap *args, const std::string &key,
                bool default_value);
std::optional<int64_t> GetIntArg(const flutter::EncodableMap *args,
                                 const std::string &key);
std::optional<double> GetDoubleArg(const flutter::EncodableMap *args,
                                   const std::string &key);
std::vector<std::string> GetStringListArg(const flutter::EncodableMap *args,
                                          const std::string &key);
const std::vector<uint8_t> *GetBytesArg(const flutter::EncodableMap *args,
                                        const std::string &key);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_WINDOWS_UTILS_METHOD_ARGS_H_
