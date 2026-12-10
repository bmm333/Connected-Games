#pragma once

#include <fstream>
#include <regex>
#include <stdexcept>
#include <string>

#include <nlohmann/json-schema.hpp>
#include <nlohmann/json.hpp>

namespace cg::test {

inline nlohmann::json load(const std::string& name) {
    std::ifstream file(std::string(CG_SCHEMAS) + "/" + name);
    return nlohmann::json::parse(file);
}

inline void validate(const std::string& schema, const std::string& document) {
    nlohmann::json_schema::json_validator validator(
        [](const nlohmann::json_uri& uri, nlohmann::json& out) {
            const std::string path = uri.path();
            out = load(path.substr(path.rfind('/') + 1));
        },
        [](const std::string& format, const std::string& value) {
            static const std::regex UUID("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
            static const std::regex TIME("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
            const std::regex* rule = format == "uuid" ? &UUID : format == "date-time" ? &TIME : nullptr;
            if (rule == nullptr || !std::regex_match(value, *rule)) {
                throw std::invalid_argument("bad " + format + ": " + value);
            }
        });
    validator.set_root_schema(load(schema));
    validator.validate(nlohmann::json::parse(document));
}

}
