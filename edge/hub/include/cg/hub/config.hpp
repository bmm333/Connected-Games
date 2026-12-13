#pragma once

#include <functional>
#include <string>

#include "cg/hub/hub.hpp"

namespace cg::hub {

using Lookup = std::function<std::string(const std::string&)>;

HubSettings settingsFrom(const Lookup& lookup);
//host port and login of venue broker, for every prog that talks to it.
MqttSettings localBrokerFrom(const Lookup& lookup);

}
