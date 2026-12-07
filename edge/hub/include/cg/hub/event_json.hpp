#pragma once

#include <string>

#include "cg/core/event.hpp"

namespace cg::hub {

std::string toJson(const Event& event);
Event fromJson(const std::string& document);

std::string typeOf(const Event& event);
std::string topicOf(const Event& event);

}
