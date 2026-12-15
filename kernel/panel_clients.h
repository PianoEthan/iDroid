// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <string_view>

namespace idroid::panel {
constexpr bool motion_client(std::string_view path) {
  return path.ends_with("/Compass.app/Compass") || path.ends_with("/Measure.app/Measure");
}
}  // namespace idroid::panel
