package com.connectedgames.tournament.adapters.in.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.yaml.snakeyaml.Yaml;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class OpenApiContract {

    private static final Pattern UUID = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<String, Object> root;

    private OpenApiContract(Map<String, Object> root) {
        this.root = root;
    }

    static OpenApiContract load() {
        try (InputStream in = Files.newInputStream(Path.of("../../contracts/openapi/tournament.yaml"))) {
            return new OpenApiContract(new Yaml().load(in));
        } catch (IOException e) {
            throw new IllegalStateException("The contract is not readable from " + Path.of("").toAbsolutePath(), e);
        }
    }

    boolean declares(String method, String path, int status) {
        return map(map(map(map(root.get("paths")).get(path)).get(method)).get("responses"))
                .containsKey(String.valueOf(status));
    }

    Optional<Boolean> headerRequired(String method, String path, String name) {
        Object parameters = map(map(map(root.get("paths")).get(path)).get(method)).get("parameters");
        if (!(parameters instanceof List<?> list)) {
            return Optional.empty();
        }
        return list.stream()
                .map(parameter -> resolve(map(parameter)))
                .filter(parameter -> "header".equals(parameter.get("in")) && name.equals(parameter.get("name")))
                .findFirst()
                .map(parameter -> Boolean.TRUE.equals(parameter.get("required")));
    }

    boolean declaresResponseHeader(String method, String path, int status, String name) {
        Object response = map(map(map(map(root.get("paths")).get(path)).get(method)).get("responses"))
                .get(String.valueOf(status));
        Object headers = map(response).get("headers");
        return headers != null && map(headers).containsKey(name);
    }

    List<String> validateResponse(String method, String path, int status, String body) {
        Object response = map(map(map(map(root.get("paths")).get(path)).get(method)).get("responses"))
                .get(String.valueOf(status));
        if (response == null) {
            return List.of("The contract has no " + status + " response for " + method + " " + path);
        }
        Object schema = map(resolve(map(response)).get("content")).values().stream().findFirst()
                .map(media -> map(media).get("schema")).orElse(null);
        if (schema == null) {
            return List.of("No schema in the contract");
        }
        List<String> errors = new ArrayList<>();
        validate(schema, JSON.readTree(body), "$", errors);
        return errors;
    }

    private void validate(Object schemaOrRef, JsonNode value, String at, List<String> errors) {
        Map<String, Object> schema = resolve(map(schemaOrRef));
        if (value.isNull()) {
            errors.add(at + " is null");
            return;
        }
        if (schema.get("oneOf") != null) {
            Map<String, Object> mapping = map(map(schema.get("discriminator")).get("mapping"));
            Object target = value.get("type") == null ? null : mapping.get(value.get("type").asString());
            if (target == null) {
                errors.add(at + ".type does not select a member of the oneOf");
                return;
            }
            validate(Map.of("$ref", target), value, at, errors);
            return;
        }
        Object type = schema.get("type");
        if (schema.containsKey("const") && !schema.get("const").equals(value.asString())) {
            errors.add(at + " must be " + schema.get("const"));
        }
        if ("object".equals(type)) {
            validateObject(schema, value, at, errors);
        } else if ("array".equals(type)) {
            if (!value.isArray()) {
                errors.add(at + " must be an array");
                return;
            }
            if (schema.get("minItems") instanceof Number min && value.size() < min.intValue()) {
                errors.add(at + " has fewer than " + min + " items");
            }
            if (schema.get("maxItems") instanceof Number max && value.size() > max.intValue()) {
                errors.add(at + " has more than " + max + " items");
            }
            for (int i = 0; i < value.size(); i++) {
                validate(schema.get("items"), value.get(i), at + "[" + i + "]", errors);
            }
        } else if ("string".equals(type)) {
            validateString(schema, value, at, errors);
        } else if ("integer".equals(type) || "number".equals(type)) {
            if (!value.isNumber() || ("integer".equals(type) && !value.isIntegralNumber())) {
                errors.add(at + " must be " + type);
            } else {
                if (schema.get("minimum") instanceof Number min && value.asDouble() < min.doubleValue()) {
                    errors.add(at + " is below the minimum " + min);
                }
                if (schema.get("maximum") instanceof Number max && value.asDouble() > max.doubleValue()) {
                    errors.add(at + " is above the maximum " + max);
                }
            }
        } else if ("boolean".equals(type)) {
            if (!value.isBoolean()) {
                errors.add(at + " must be a boolean");
            }
        } else {
            errors.add(at + " has a type the checker does not know: " + type);
        }
    }

    private void validateObject(Map<String, Object> schema, JsonNode value, String at, List<String> errors) {
        if (!value.isObject()) {
            errors.add(at + " must be an object");
            return;
        }
        Map<String, Object> properties = map(schema.get("properties"));
        Set<String> present = new LinkedHashSet<>();
        value.propertyNames().forEach(present::add);
        for (Object required : list(schema.get("required"))) {
            if (!present.contains(required)) {
                errors.add(at + "." + required + " is required and missing");
            }
        }
        for (String name : present) {
            if (!properties.containsKey(name)) {
                errors.add(at + "." + name + " is not in the contract");
            } else {
                validate(properties.get(name), value.get(name), at + "." + name, errors);
            }
        }
    }

    private void validateString(Map<String, Object> schema, JsonNode value, String at, List<String> errors) {
        if (!value.isString()) {
            errors.add(at + " must be a string");
            return;
        }
        String text = value.asString();
        if (schema.get("enum") instanceof List<?> allowed && !allowed.contains(text)) {
            errors.add(at + " is " + text + ", not one of " + allowed);
        }
        if ("uuid".equals(schema.get("format")) && !UUID.matcher(text).matches()) {
            errors.add(at + " is not a uuid: " + text);
        }
        if ("date-time".equals(schema.get("format"))) {
            try {
                OffsetDateTime.parse(text);
            } catch (RuntimeException e) {
                errors.add(at + " is not a date-time: " + text);
            }
        }
    }

    private Map<String, Object> resolve(Map<String, Object> node) {
        Object ref = node.get("$ref");
        if (ref == null) {
            return node;
        }
        Object target = root;
        for (String part : ((String) ref).substring(2).split("/")) {
            target = map(target).get(part);
        }
        return resolve(map(target));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<Object> list(Object value) {
        return value instanceof List<?> l ? new ArrayList<>(l) : List.of();
    }
}
