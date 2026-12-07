#ifndef XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FL_VALUE_ARGS_H_
#define XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FL_VALUE_ARGS_H_

#include <flutter_linux/flutter_linux.h>

#include <cstdint>
#include <string>
#include <vector>

namespace xue_hua_file_operations {

std::string GetStringArg(FlValue* args, const char* key);
bool GetBoolArg(FlValue* args, const char* key, bool default_value);
bool GetIntArg(FlValue* args, const char* key, int64_t* out);
bool GetDoubleArg(FlValue* args, const char* key, double* out);
std::vector<std::string> GetStringListArg(FlValue* args, const char* key);
bool TestHookIsCancel(const char* value);
std::vector<std::string> SplitColonPaths(const char* value);

}  // namespace xue_hua_file_operations

#endif  // XUE_HUA_FILE_OPERATIONS_LINUX_UTILS_FL_VALUE_ARGS_H_
