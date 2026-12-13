#pragma once

#include <string>

#include "cg/core/ports.hpp"
#include "cg/core/table_board.hpp"
#include "cg/core/table_controller.hpp"

namespace cg::hub{
std::string toJson(const Event& event);
Event fromJson(const std::string& document);
Answer answerFromJson(const std::string& document);

std::string typeOf(const Event& event);
std::string topicOf(const Event& event);

Command commandFromJson(const std::string& topic,const std::string& document);
std::string toJson(const TableState& state);
std::string statusTopicOf(const TableState& state);
bool isUuid(const std::string& value);

std::string toJson(const Command& command);
std::string commandTopicOf(const VenueId& venue,const TableId& table);
std::string presenceTopicOf(const VenueId& venue);
std::string presenceJson(bool online);
}
