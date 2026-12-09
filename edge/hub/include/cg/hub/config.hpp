#pragma once

#include <functional>
#include <string>

#include "cg/hub/hub.hpp"

namespace cg::hub {

using Lookup = std::function<std::string(const std::string&)>;

HubSettings settingsFrom(const Lookup& lookup);

}
