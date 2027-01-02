#pragma once

#include <string>

#include "cg/core/lobby.hpp"
#include "cg/core/ports.hpp"
#include "cg/core/status_report.hpp"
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

std::string commandsTopicOf(const VenueId& venue);
std::string ackTopicOf(const VenueId& venue);
std::string toJson(const Lobby& lobby);
std::string lobbyTopicOf(const VenueId& venue, const TableId& table);
std::string toJson(const SeatAnswer& answer);
std::string repliesTopicOf(const VenueId& venue);
std::string toJson(const HubStatus& status);
std::string hubStatusTopicOf(const VenueId& venue);
std::string sideName(Side side);
Side sideNamed(const std::string& name);
}
