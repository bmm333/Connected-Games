#pragma once

#include <optional>
#include <string>
#include <variant>

#include "cg/core/ports.hpp"
#include "cg/core/table_controller.hpp"
#include "cg/hub/config.hpp"

namespace cg::sim{

    struct Settings{
        VenueId venue;
        TableId table;
        Game    game;
        hub::MqttSettings broker;
};
//from env.
Settings settingsFrom(const hub::Lookup& lookup);

class Keyboard{
public:
    Keyboard(TableId table,Game game,IdGenerator& ids);
    //empty for a key with no meaning
    std::optional<Command> press(char key);
private:
    Command make(std::variant<StartMatch,ScoreGoal,EndMatch> action);

    TableId table_;
    Game game_;
    IdGenerator& ids_;
    std::optional<Command> last_;
};

std::string scoreLine(const std::string& status);
}
