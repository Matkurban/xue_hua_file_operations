#include "utils/fl_value_args.h"

#include <cstring>

namespace xue_hua_file_operations {

std::string GetStringArg(FlValue* args, const char* key) {
  if (args == nullptr || fl_value_get_type(args) != FL_VALUE_TYPE_MAP) {
    return "";
  }
  FlValue* value = fl_value_lookup_string(args, key);
  if (value == nullptr || fl_value_get_type(value) != FL_VALUE_TYPE_STRING) {
    return "";
  }
  return fl_value_get_string(value);
}

bool GetBoolArg(FlValue* args, const char* key, bool default_value) {
  if (args == nullptr || fl_value_get_type(args) != FL_VALUE_TYPE_MAP) {
    return default_value;
  }
  FlValue* value = fl_value_lookup_string(args, key);
  if (value == nullptr || fl_value_get_type(value) != FL_VALUE_TYPE_BOOL) {
    return default_value;
  }
  return fl_value_get_bool(value);
}

bool GetIntArg(FlValue* args, const char* key, int64_t* out) {
  if (args == nullptr || fl_value_get_type(args) != FL_VALUE_TYPE_MAP) {
    return false;
  }
  FlValue* value = fl_value_lookup_string(args, key);
  if (value == nullptr) return false;
  if (fl_value_get_type(value) == FL_VALUE_TYPE_INT) {
    *out = fl_value_get_int(value);
    return true;
  }
  return false;
}

bool GetDoubleArg(FlValue* args, const char* key, double* out) {
  if (args == nullptr || fl_value_get_type(args) != FL_VALUE_TYPE_MAP) {
    return false;
  }
  FlValue* value = fl_value_lookup_string(args, key);
  if (value == nullptr) return false;
  if (fl_value_get_type(value) == FL_VALUE_TYPE_FLOAT) {
    *out = fl_value_get_float(value);
    return true;
  }
  if (fl_value_get_type(value) == FL_VALUE_TYPE_INT) {
    *out = static_cast<double>(fl_value_get_int(value));
    return true;
  }
  return false;
}

std::vector<std::string> GetStringListArg(FlValue* args, const char* key) {
  std::vector<std::string> out;
  if (args == nullptr || fl_value_get_type(args) != FL_VALUE_TYPE_MAP) {
    return out;
  }
  FlValue* value = fl_value_lookup_string(args, key);
  if (value == nullptr || fl_value_get_type(value) != FL_VALUE_TYPE_LIST) {
    return out;
  }
  size_t length = fl_value_get_length(value);
  for (size_t i = 0; i < length; ++i) {
    FlValue* item = fl_value_get_list_value(value, i);
    if (fl_value_get_type(item) == FL_VALUE_TYPE_STRING) {
      out.emplace_back(fl_value_get_string(item));
    }
  }
  return out;
}

bool TestHookIsCancel(const char* value) {
  return value != nullptr && strcmp(value, "CANCEL") == 0;
}

std::vector<std::string> SplitColonPaths(const char* value) {
  std::vector<std::string> out;
  if (value == nullptr || value[0] == '\0') return out;
  std::string remaining(value);
  size_t start = 0;
  while (start <= remaining.size()) {
    size_t pos = remaining.find(':', start);
    if (pos == std::string::npos) {
      if (start < remaining.size()) out.push_back(remaining.substr(start));
      break;
    }
    if (pos > start) out.push_back(remaining.substr(start, pos - start));
    start = pos + 1;
  }
  return out;
}

}  // namespace xue_hua_file_operations
